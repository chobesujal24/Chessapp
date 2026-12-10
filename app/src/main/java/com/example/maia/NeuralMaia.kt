package com.example.maia

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Lifecycle of the neural helper as the UI should describe it. */
enum class MaiaAvailability { IDLE, LOADING, READY, FAILED }

data class MaiaStatus(val availability: MaiaAvailability, val message: String = "")

/** One ranked legal move from Maia's policy head. */
data class MaiaPolicyMove(val uci: String, val confidence: Float)

/** Snapshot of the currently selected Neural Maia model preferences for UI display. */
data class NeuralMaiaSelection(
    val modelId: String? = null,
    val label: String = "Not selected",
    val predictsCurrent: Boolean = false,
    val selfElo: Int = 1500,
    val opponentElo: Int = 1500
) {
    val isSelected: Boolean get() = !modelId.isNullOrEmpty()
    val isLegacy: Boolean get() = modelId?.startsWith("legacy-") == true
}

/** A prediction the caller can distinguish from "no model", cancellation, and "broken model". */
sealed interface MaiaPrediction {
    data class Ready(
        val uci: String,
        val confidence: Float,
        val topMoves: List<MaiaPolicyMove> = listOf(MaiaPolicyMove(uci, confidence)),
        val winProbWhite: Float? = null,
        /** True only when the detailed inference response contained real policy entries. */
        val hasPolicy: Boolean = false
    ) : MaiaPrediction {
        /** Fusion cannot use the legacy single-move display fallback as policy. */
        fun fusionPolicy(legalMoves: Set<String>): List<MaiaPolicyMove> =
            if (!hasPolicy) emptyList() else topMoves.filter {
                it.uci in legalMoves && it.confidence.isFinite() && it.confidence > 0f
            }.distinctBy { it.uci }
    }
    data class Unavailable(val reason: String) : MaiaPrediction
    data object Cancelled : MaiaPrediction
}

/**
 * All WebView access is confined to the main thread; errors never fall back to heuristics.
 *
 * The page owns the ONNX session so predictions stay warm across positions. This class
 * starts the page once, warms the selected model when it changes, isolates per-screen
 * prediction jobs, and reports *why* Maia is not usable instead of returning null.
 */
class NeuralMaia(private val context: Context) {
    private val prefs = context.getSharedPreferences("neural_maia", Context.MODE_PRIVATE)
    private var web: WebView? = null
    private var ready = CompletableDeferred<Unit>()
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<MaiaPrediction>>()
    private val handler = Handler(Looper.getMainLooper())
    private val next = AtomicInteger()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var state = MaiaStatus(MaiaAvailability.IDLE)
    @Volatile private var warmedModel: String? = null
    @Volatile private var loadingModel: String? = null
    private val inFlightJobs = ConcurrentHashMap.newKeySet<Job>()
    /** Cancellable warm-up job; status updates arrive independently via [observer]. */
    private var loadJob: Job? = null
    /** Current listener for bridge and lifecycle state changes. */
    @Volatile private var observer: ((MaiaStatus) -> Unit)? = null

    fun selected(): Boolean = !prefs.getString("model", null).isNullOrEmpty()

    fun selectedModel(): String? = prefs.getString("model", null)?.takeIf { it.isNotEmpty() }

    fun predictsCurrentPosition(): Boolean = prefs.getString("prediction_target", "reply") == "current"

    fun selectionSnapshot(): NeuralMaiaSelection {
        val id = selectedModel()
        val selfElo = prefs.getInt("elo", 1500)
        val oppElo = prefs.getInt("opponent_elo", selfElo)
        return NeuralMaiaSelection(
            modelId = id,
            label = formatModelLabel(id),
            predictsCurrent = predictsCurrentPosition(),
            selfElo = selfElo,
            opponentElo = oppElo
        )
    }

    fun setPredictionTarget(currentPosition: Boolean) {
        prefs.edit().putString("prediction_target", if (currentPosition) "current" else "reply").apply()
    }

    fun selectBundledLegacyModel(rating: Int) {
        if (rating !in BUNDLED_LEGACY_RATINGS) return
        prefs.edit().putString("model", "legacy-base-$rating").apply()
    }

    fun clearSelectedModel() {
        prefs.edit().putString("model", "").apply()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    private fun updateState(nextState: MaiaStatus) {
        state = nextState
        observer?.invoke(nextState)
    }

    private fun resetDeadWebView() {
        val stale = web
        web = null
        warmedModel = null
        loadingModel = null
        ready = CompletableDeferred()
        runCatching { stale?.stopLoading() }
        runCatching { stale?.removeJavascriptInterface("MaiaAndroid") }
        runCatching { stale?.destroy() }
    }

    private fun start() {
        if (web != null) return
        ready = CompletableDeferred()
        web = MaiaWebView.create(context, onRendererGone = {
            web = null
            warmedModel = null
            loadingModel = null
            val failed = MaiaStatus(
                MaiaAvailability.FAILED,
                "Maia stopped, possibly due to low memory. It will restart on the next prediction."
            )
            ready.completeExceptionally(IllegalStateException(failed.message))
            val waiters = pending.values.toList()
            pending.clear()
            waiters.forEach { it.complete(MaiaPrediction.Unavailable(failed.message)) }
            updateState(failed)
        }).also { view ->
            view.addJavascriptInterface(object {
                @JavascriptInterface fun ready() { handler.post { ready.complete(Unit) } }

                /** Called by the page whenever the model state changes. */
                @JavascriptInterface fun status(phase: String, detail: String) {
                    handler.post {
                        val cleaned = detail.take(300)
                        val availability = when (phase) {
                            "loading" -> MaiaAvailability.LOADING
                            "ready" -> MaiaAvailability.READY
                            "failed" -> MaiaAvailability.FAILED
                            else -> MaiaAvailability.IDLE
                        }
                        when (availability) {
                            MaiaAvailability.READY -> {
                                if (cleaned.isNotEmpty()) warmedModel = cleaned
                                loadingModel = null
                            }
                            MaiaAvailability.LOADING -> {
                                warmedModel = null
                                if (cleaned.isNotEmpty()) loadingModel = cleaned
                            }
                            else -> {
                                warmedModel = null
                                loadingModel = null
                            }
                        }
                        updateState(MaiaStatus(availability, cleaned))
                    }
                }

                @JavascriptInterface fun result(id: Int, move: String, confidence: Double, error: String) {
                    handler.post {
                        val waiter = pending.remove(id) ?: return@post
                        when {
                            error == SUPERSEDED_ERROR -> waiter.complete(MaiaPrediction.Cancelled)
                            error.isNotEmpty() -> waiter.complete(MaiaPrediction.Unavailable(error.take(300)))
                            move.isBlank() -> waiter.complete(MaiaPrediction.Unavailable("Maia returned no move."))
                            else -> {
                                val conf = if (confidence.isFinite()) confidence.toFloat().coerceIn(0f, 1f) else 0f
                                waiter.complete(MaiaPrediction.Ready(move, conf))
                            }
                        }
                    }
                }

                @JavascriptInterface fun resultDetail(id: Int, payloadJson: String) {
                    handler.post {
                        val waiter = pending.remove(id) ?: return@post
                        if (payloadJson.length !in 2..65_536) {
                            waiter.complete(MaiaPrediction.Unavailable("Maia returned an invalid payload."))
                            return@post
                        }
                        val parsed = runCatching { JSONObject(payloadJson) }.getOrNull()
                        if (parsed == null) {
                            waiter.complete(MaiaPrediction.Unavailable("Maia returned unreadable output."))
                            return@post
                        }
                        val error = parsed.optString("error", "")
                        val move = parsed.optString("move", "")
                        val confidence = parsed.optDouble("confidence", Double.NaN)
                        when {
                            error == SUPERSEDED_ERROR -> waiter.complete(MaiaPrediction.Cancelled)
                            error.isNotEmpty() -> waiter.complete(MaiaPrediction.Unavailable(error.take(300)))
                            move.isBlank() -> waiter.complete(MaiaPrediction.Unavailable("Maia returned no move."))
                            else -> {
                                val topConf = if (confidence.isFinite()) confidence.toFloat().coerceIn(0f, 1f) else 0f
                                val rawMoves = parsed.optJSONArray("moves")
                                val topMoves = buildList {
                                    if (rawMoves != null) {
                                        for (i in 0 until minOf(rawMoves.length(), 256)) {
                                            val item = rawMoves.optJSONObject(i) ?: continue
                                            val uci = item.optString("move", "").trim()
                                            val prob = item.optDouble("confidence", Double.NaN)
                                            if (uci.length in 4..5 && prob.isFinite()) {
                                                add(MaiaPolicyMove(uci, prob.toFloat().coerceIn(0f, 1f)))
                                            }
                                        }
                                    }
                                }
                                val hasPolicy = topMoves.isNotEmpty()
                                val displayMoves = topMoves.ifEmpty { listOf(MaiaPolicyMove(move, topConf)) }
                                val winProb = if (parsed.has("value") && !parsed.isNull("value")) {
                                    parsed.optDouble("value", Double.NaN)
                                        .takeIf { it.isFinite() }
                                        ?.toFloat()
                                        ?.coerceIn(0f, 1f)
                                } else null
                                waiter.complete(MaiaPrediction.Ready(move, topConf, displayMoves, winProb, hasPolicy))
                            }
                        }
                    }
                }
            }, "MaiaAndroid")
            view.loadUrl(MaiaWebView.INFERENCE)
        }
    }

    /**
     * Loads the selected model without predicting. Safe to call on every selection
     * change; returns immediately when the same model is already warm or loading
     * unless [force] is true.
     */
    fun warmUp(force: Boolean = false, onState: ((MaiaStatus) -> Unit)? = null) {
        val model = selectedModel() ?: run {
            observer = onState
            warmedModel = null
            loadingModel = null
            updateState(MaiaStatus(MaiaAvailability.IDLE))
            return
        }
        if (!force && warmedModel == model && state.availability == MaiaAvailability.READY) {
            observer = onState
            onState?.invoke(state)
            return
        }
        if (!force && loadingModel == model && state.availability == MaiaAvailability.LOADING && loadJob?.isActive == true) {
            observer = onState
            onState?.invoke(state)
            return
        }
        loadJob?.cancel()
        observer = onState
        // Bridge transitions drive `observer` directly; `loadJob` only kicks off
        // `window.warmUp` and acts as a watchdog if the page stops answering.
        loadJob = scope.launch {
            try {
                start()
                withTimeoutOrNull(PAGE_START_TIMEOUT_MS) { ready.await() }
                    ?: run {
                        resetDeadWebView()
                        error("Maia page did not start.")
                    }
                warmedModel = null
                loadingModel = model
                updateState(MaiaStatus(MaiaAvailability.LOADING, "Loading $model"))
                val args = "${JSONObject.quote(model)},${if (force) "true" else "false"}"
                web?.evaluateJavascript("window.warmUp($args)", null)
                    ?: error("Maia WebView is not available.")
                val settled = withTimeoutOrNull(LOAD_WATCHDOG_TIMEOUT_MS) {
                    while (state.availability == MaiaAvailability.LOADING && loadingModel == model) {
                        delay(250)
                    }
                    true
                }
                if (settled == null && state.availability == MaiaAvailability.LOADING && loadingModel == model) {
                    warmedModel = null
                    loadingModel = null
                    updateState(MaiaStatus(MaiaAvailability.FAILED, "Maia model load timed out."))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                warmedModel = null
                loadingModel = null
                updateState(MaiaStatus(MaiaAvailability.FAILED, e.message ?: "Maia could not start."))
            }
        }
    }

    /** Releases the loaded model (used when the trainer needs the memory). */
    fun unload() {
        loadJob?.cancel()
        loadJob = null
        warmedModel = null
        loadingModel = null
        runOnMain {
            updateState(MaiaStatus(MaiaAvailability.IDLE))
            runCatching { web?.evaluateJavascript("window.unloadModel && window.unloadModel()", null) }
        }
    }

    /**
     * Sends one prediction. The page serializes inference and drops stale requests, and
     * each caller (Board, Live) cancels its own previous job. Explicitly cancelling
     * an inference restarts its worker so subsequent positions are not stuck behind it.
     */
    suspend fun predict(fen: String, history: List<String>, selfElo: Int? = null, enemyElo: Int? = null, fusion: Boolean = false): MaiaPrediction {
        val model = selectedModel() ?: return MaiaPrediction.Unavailable("No neural Maia model is selected.")
        val elo = selfElo?.coerceIn(600, 3200) ?: prefs.getInt("elo", 1500)
        val opponentElo = enemyElo?.coerceIn(600, 3200) ?: prefs.getInt("opponent_elo", elo)
        val id = next.incrementAndGet()
        val result = CompletableDeferred<MaiaPrediction>()
        pending[id] = result
        val job = scope.launch {
            try {
                start()
                withTimeoutOrNull(PAGE_START_TIMEOUT_MS) { ready.await() }
                    ?: run {
                        resetDeadWebView()
                        error("Maia page did not start.")
                    }
                val frames = JSONArray(history).toString()
                val args = "$id,${JSONObject.quote(model)},$elo,$opponentElo,${JSONObject.quote(fen)},$frames,$fusion"
                val view = web
                if (view == null) {
                    result.complete(MaiaPrediction.Unavailable("Maia WebView is not available."))
                } else {
                    runCatching { view.evaluateJavascript("window.predict($args)", null) }
                        .onFailure { err ->
                            result.complete(MaiaPrediction.Unavailable(err.message ?: "Maia WebView unavailable."))
                        }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val message = e.message ?: "Maia could not start."
                if (state.availability != MaiaAvailability.FAILED) {
                    updateState(MaiaStatus(MaiaAvailability.FAILED, message))
                }
                result.complete(MaiaPrediction.Unavailable(message))
            }
        }
        inFlightJobs += job
        try {
            return withTimeoutOrNull(LOAD_WATCHDOG_TIMEOUT_MS) { result.await() }
                ?: MaiaPrediction.Unavailable("Maia inference timed out.")
        } finally {
            pending.remove(id)
            if (!result.isCompleted) {
                runOnMain { runCatching { web?.evaluateJavascript("window.cancelPrediction($id)", null) } }
            }
            inFlightJobs -= job
            job.cancel()
        }
    }

    fun close() {
        val waiters = pending.values.toList()
        pending.clear()
        waiters.forEach { it.complete(MaiaPrediction.Cancelled) }
        inFlightJobs.toList().forEach { it.cancel() }
        inFlightJobs.clear()
        loadJob?.cancel()
        loadJob = null
        warmedModel = null
        loadingModel = null
        runOnMain {
            updateState(MaiaStatus(MaiaAvailability.IDLE))
            val current = web
            web = null
            // Ask the page to release the ORT session before the renderer goes away.
            runCatching { current?.evaluateJavascript("window.unloadModel && window.unloadModel()", null) }
            runCatching { current?.removeJavascriptInterface("MaiaAndroid") }
            runCatching { current?.destroy() }
        }
        // The scope stays alive: the next prediction (or warm-up) recreates the page.
    }

    companion object {
        val BUNDLED_LEGACY_RATINGS = listOf(1100, 1200, 1300, 1400, 1500, 1600, 1700, 1800, 1900, 2200)

        fun formatModelLabel(id: String?): String = when {
            id.isNullOrBlank() -> "Not selected"
            id == "base" -> "Maia 3 (Base)"
            id.startsWith("legacy-base-") -> "Original Maia ${id.removePrefix("legacy-base-")}"
            id.startsWith("legacy-") -> "Custom Original Maia (${id.removePrefix("legacy-").take(18)})"
            else -> "Custom Maia 3 (${id.take(22)})"
        }

        private const val SUPERSEDED_ERROR = "Prediction superseded."
        private const val PAGE_START_TIMEOUT_MS = 30_000L
        // Slightly above inference.js's 180 s LOAD_TIMEOUT_MS so the JS diagnostic fires first.
        private const val LOAD_WATCHDOG_TIMEOUT_MS = 185_000L
    }
}

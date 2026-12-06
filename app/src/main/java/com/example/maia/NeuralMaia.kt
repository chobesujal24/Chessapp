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

/** A prediction the caller can distinguish from "no model", cancellation, and "broken model". */
sealed interface MaiaPrediction {
    data class Ready(val uci: String, val confidence: Float) : MaiaPrediction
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
                            else -> waiter.complete(MaiaPrediction.Ready(move, confidence.toFloat().coerceIn(0f, 1f)))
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
     * each caller (Board, Live) cancels its own previous job, so a new position never
     * waits behind an old one — and the two screens cannot starve each other.
     */
    suspend fun predict(fen: String, history: List<String>): MaiaPrediction {
        val model = selectedModel() ?: return MaiaPrediction.Unavailable("No neural Maia model is selected.")
        val elo = prefs.getInt("elo", 1500)
        val opponentElo = prefs.getInt("opponent_elo", elo)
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
                val args = "$id,${JSONObject.quote(model)},$elo,$opponentElo,${JSONObject.quote(fen)},$frames"
                web?.evaluateJavascript("window.predict($args)", null)
                    ?: result.complete(MaiaPrediction.Unavailable("Maia WebView is not available."))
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
            runCatching { current?.destroy() }
        }
        // The scope stays alive: the next prediction (or warm-up) recreates the page.
    }

    private companion object {
        const val SUPERSEDED_ERROR = "Prediction superseded."
        const val PAGE_START_TIMEOUT_MS = 30_000L
        // Slightly above inference.js's 180 s LOAD_TIMEOUT_MS so the JS diagnostic fires first.
        const val LOAD_WATCHDOG_TIMEOUT_MS = 185_000L
    }
}

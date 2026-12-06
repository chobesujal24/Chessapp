package com.example.maia

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Lifecycle of the neural helper as the UI should describe it. */
enum class MaiaAvailability { IDLE, LOADING, READY, FAILED }

data class MaiaStatus(val availability: MaiaAvailability, val message: String = "")

/** A prediction the caller can distinguish from "no model" and from "broken model". */
sealed interface MaiaPrediction {
    data class Ready(val uci: String, val confidence: Float) : MaiaPrediction
    data class Unavailable(val reason: String) : MaiaPrediction
}

/**
 * All WebView access is confined to the main thread; errors never fall back to heuristics.
 *
 * The page owns the ONNX session so predictions stay warm across positions. This class
 * only: starts the page once, warms the selected model when it changes, keeps a single
 * inference in flight, and reports *why* Maia is not usable instead of returning null.
 */
class NeuralMaia(private val context: Context) {
    private val prefs = context.getSharedPreferences("neural_maia", Context.MODE_PRIVATE)
    private var web: WebView? = null
    private var ready = CompletableDeferred<Unit>()
    private val pending = mutableMapOf<Int, CompletableDeferred<MaiaPrediction>>()
    private val handler = Handler(Looper.getMainLooper())
    private val next = AtomicInteger()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var state = MaiaStatus(MaiaAvailability.IDLE)
    @Volatile private var warmedModel: String? = null
    private val inFlightJobs = java.util.concurrent.ConcurrentHashMap.newKeySet<kotlinx.coroutines.Job>()
    /** The shared, cancellable "load the selected model" work. */
    private var loadJob: kotlinx.coroutines.Job? = null
    /** Who is currently interested in state changes (replaced on each warm-up). */
    @Volatile private var observer: ((MaiaStatus) -> Unit)? = null

    fun selected(): Boolean = !prefs.getString("model", null).isNullOrEmpty()

    fun selectedModel(): String? = prefs.getString("model", null)?.takeIf { it.isNotEmpty() }

    fun predictsCurrentPosition(): Boolean = prefs.getString("prediction_target", "reply") == "current"

    private fun start() {
        if (web != null) return
        ready = CompletableDeferred()
        web = MaiaWebView.create(context, onRendererGone = {
            web = null
            warmedModel = null
            state = MaiaStatus(MaiaAvailability.FAILED, "Maia stopped, possibly due to low memory. It will restart on the next prediction.")
            val error = IllegalStateException(state.message)
            ready.completeExceptionally(error)
            pending.values.forEach { it.complete(MaiaPrediction.Unavailable(state.message)) }
            pending.clear()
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
                        state = MaiaStatus(availability, cleaned)
                        // Only a ready model counts as warm; anything else must reload.
                        if (availability != MaiaAvailability.READY) warmedModel = null
                        observer?.invoke(state)
                    }
                }

                @JavascriptInterface fun result(id: Int, move: String, confidence: Double, error: String) {
                    handler.post {
                        val waiter = pending.remove(id) ?: return@post
                        if (error.isNotEmpty()) waiter.complete(MaiaPrediction.Unavailable(error.take(300)))
                        else if (move.isBlank()) waiter.complete(MaiaPrediction.Unavailable("Maia returned no move."))
                        else waiter.complete(MaiaPrediction.Ready(move, confidence.toFloat().coerceIn(0f, 1f)))
                    }
                }
            }, "MaiaAndroid")
            view.loadUrl(MaiaWebView.INFERENCE)
        }
    }

    /**
     * Loads the selected model without predicting. Safe to call on every selection
     * change; it does nothing while the same model is already warm.
     */
    fun warmUp(force: Boolean = false, onState: ((MaiaStatus) -> Unit)? = null) {
        val model = selectedModel() ?: run {
            onState?.invoke(MaiaStatus(MaiaAvailability.IDLE))
            state = MaiaStatus(MaiaAvailability.IDLE)
            warmedModel = null
            return
        }
        if (!force && warmedModel == model && state.availability == MaiaAvailability.READY) {
            onState?.invoke(state)
            return
        }
        loadJob?.cancel()
        observer = onState
        // Two jobs on purpose: `loadJob` is cancelled whenever a new model is selected,
        // while the watcher below must keep running so its owner keeps receiving the
        // "ready"/"failed" transition even if a newer warm-up supersedes this one.
        val watcher = scope.launch {
            try {
                start()
                withTimeoutOrNull(30_000) { ready.await() }
                    ?: error("Maia page did not start.")
                warmedModel = model
                state = MaiaStatus(MaiaAvailability.LOADING, "Loading $model")
                val args = "${JSONObject.quote(model)},${if (force) "true" else "false"}"
                web?.evaluateJavascript("window.warmUp($args)", null)
                // The page reports real progress through status(); this only prevents
                // a stuck "loading" label when the page is alive but the model is not.
                withTimeoutOrNull(120_000) {
                    while (state.availability == MaiaAvailability.LOADING) kotlinx.coroutines.delay(250)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                state = MaiaStatus(MaiaAvailability.FAILED, e.message ?: "Maia could not start.")
                onState?.invoke(state)
            }
        }
        loadJob = watcher
    }

    /** Releases the loaded model (used when the trainer needs the memory). */
    fun unload() {
        loadJob?.cancel()
        loadJob = null
        warmedModel = null
        state = MaiaStatus(MaiaAvailability.IDLE)
        runCatching { web?.evaluateJavascript("window.unloadModel && window.unloadModel()", null) }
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
                withTimeoutOrNull(30_000) { ready.await() }
                    ?: error("Maia page did not start.")
                warmedModel = model
                // The list constructor is JSONArray(history); interpolating the class
                // name as if it were a function is what broke the previous build.
                val frames = JSONArray(history).toString()
                val args = "$id,${JSONObject.quote(model)},$elo,$opponentElo,${JSONObject.quote(fen)},$frames"
                web?.evaluateJavascript("window.predict($args)", null)
                    ?: result.complete(MaiaPrediction.Unavailable("Maia WebView is not available."))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // Starting the page or the model failed: remember it so the UI can offer
                // a retry instead of silently showing nothing.
                if (state.availability != MaiaAvailability.FAILED)
                    state = MaiaStatus(MaiaAvailability.FAILED, e.message ?: "Maia could not start.")
                result.complete(MaiaPrediction.Unavailable(e.message ?: "Maia could not start."))
            }
        }
        inFlightJobs += job
        try {
            return withTimeoutOrNull(120_000) { result.await() }
                ?: MaiaPrediction.Unavailable("Maia inference timed out.")
        } finally {
            pending.remove(id)
            runCatching { web?.evaluateJavascript("window.cancelPrediction($id)", null) }
            inFlightJobs -= job
            job.cancel()
        }
    }

    fun close() {
        pending.values.forEach { it.complete(MaiaPrediction.Unavailable("Maia was closed.")) }
        pending.clear()
        inFlightJobs.toList().forEach { it.cancel() }
        inFlightJobs.clear()
        loadJob?.cancel()
        loadJob = null
        warmedModel = null
        state = MaiaStatus(MaiaAvailability.IDLE)
        // Ask the page to release the ORT session before the renderer goes away.
        runCatching { web?.evaluateJavascript("window.unloadModel && window.unloadModel()", null) }
        runCatching { web?.destroy() }
        web = null
        // The scope stays alive: the next prediction (or warm-up) recreates the page.
        // Cancelling it here made every later prediction fail silently after the
        // trainer screen had borrowed the memory back.
    }
}

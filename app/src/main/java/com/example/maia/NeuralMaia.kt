package com.example.maia

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/** All WebView access is confined to the main thread; errors never fall back to heuristics. */
class NeuralMaia(private val context: Context) {
    private val prefs = context.getSharedPreferences("neural_maia", Context.MODE_PRIVATE)
    private var web: WebView? = null
    private var ready = CompletableDeferred<Unit>()
    private val pending = mutableMapOf<Int, CompletableDeferred<Pair<String, Float>>>()
    private val handler = Handler(Looper.getMainLooper())
    private val next = AtomicInteger()
    fun selected(): Boolean = !prefs.getString("model", null).isNullOrEmpty()
    fun predictsCurrentPosition(): Boolean = prefs.getString("prediction_target", "reply") == "current"

    private fun start() {
        if (web != null) return
        ready = CompletableDeferred()
        web = MaiaWebView.create(context, onRendererGone = {
            web = null
            val error = IllegalStateException("Maia WebView stopped, possibly due to low memory. Try again.")
            ready.completeExceptionally(error)
            pending.values.forEach { it.completeExceptionally(error) }
            pending.clear()
        }).also { view ->
            view.addJavascriptInterface(object {
                @JavascriptInterface fun ready() { handler.post { ready.complete(Unit) } }
                @JavascriptInterface fun result(id: Int, move: String, confidence: Double, error: String) {
                    handler.post {
                        val waiter = pending.remove(id) ?: return@post
                        if (error.isNotEmpty()) waiter.completeExceptionally(IllegalStateException(error))
                        else waiter.complete(move to confidence.toFloat())
                    }
                }
            }, "MaiaAndroid")
            view.loadUrl(MaiaWebView.INFERENCE)
        }
    }
    suspend fun predict(fen: String, history: List<String>): Pair<String, Float> = withTimeoutOrNull(120_000) {
        val model = prefs.getString("model", null) ?: error("No neural Maia model is selected.")
        val elo = prefs.getInt("elo", 1500)
        val opponentElo = prefs.getInt("opponent_elo", elo)
        start(); ready.await()
        val id = next.incrementAndGet()
        val result = CompletableDeferred<Pair<String, Float>>()
        pending[id] = result
        try {
            val args = "$id,${JSONObject.quote(model)},$elo,$opponentElo,${JSONObject.quote(fen)},${JSONArray(history)}"
            web?.evaluateJavascript("window.predict($args)", null)
            result.await()
        } finally {
            pending.remove(id)
            runCatching { web?.evaluateJavascript("window.cancelPrediction($id)", null) }
        }
    } ?: error("Maia inference timed out.")
    fun close() { pending.values.forEach { it.cancel() }; pending.clear(); web?.destroy(); web = null }
}

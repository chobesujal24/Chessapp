package com.example.chess

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.maia.MaiaWebView
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * UCI bridge to the actual Stockfish 18 Lite Single WASM used by upstream Fusion.
 * The page serializes searches and drains a stopped search's bestmove before the
 * next go command. The native Stockfish client remains untouched for all other modes.
 */
internal class FusionStockfishClient(private val context: Context?) {
    private val handler = Handler(Looper.getMainLooper())
    private val requests = ConcurrentHashMap<Int, Channel<String>>()
    private val nextId = AtomicInteger()
    private var web: WebView? = null
    private var ready = CompletableDeferred<Unit>()

    private fun fail(message: String) {
        val failure = IllegalStateException(message.take(300))
        if (!ready.isCompleted) ready.completeExceptionally(failure)
        requests.values.forEach { it.close(failure) }
        requests.clear()
    }

    /** Called only on the main thread. */
    private fun start() {
        if (web != null) return
        val app = context?.applicationContext ?: error("Fusion Stockfish requires an Android context.")
        ready = CompletableDeferred()
        val thisReady = ready
        val view = MaiaWebView.create(app, onRendererGone = {
            if (ready === thisReady) {
                web = null
                fail("Fusion Stockfish WebView stopped; it will restart on the next search.")
            }
        })
        web = view
        view.addJavascriptInterface(object {
            @JavascriptInterface fun ready() { handler.post { thisReady.complete(Unit) } }
            @JavascriptInterface fun line(id: Int, line: String) {
                if (line.length <= 8192) requests[id]?.trySend(line)
            }
            @JavascriptInterface fun failure(message: String) { handler.post { if (ready === thisReady) fail(message) } }
        }, "FusionStockfishAndroid")
        view.loadUrl(MaiaWebView.FUSION_STOCKFISH)
    }

    fun searchStream(pos: ChessPosition, profile: EngineProfile, options: FusionAlphaOptions = FusionAlphaOptions()): Flow<UciStreamSnapshot> = flow {
        require(pos.variant == ChessVariant.STANDARD) { "Fusion supports standard chess only." }
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) return@flow
        val id = nextId.incrementAndGet()
        val lines = Channel<String>(Channel.UNLIMITED)
        val count = minOf(profile.multiPv.coerceIn(1, 256), if (profile.searchMoves.isNotEmpty()) profile.searchMoves.size else legal.size)
        var requestWeb: WebView? = null
        val request = JSONObject().apply {
            put("id", id)
            put("fen", pos.toFen())
            put("multiPv", count)
            put("hashMb", options.clamped().hashMb)
            put("moveOverheadMs", options.clamped().moveOverheadMs)
            put("showWdl", options.showWdl)
            put("go", UciSearchSettings.goCommand(profile.depth, profile.moveTimeMs, profile.searchNodes, profile.searchMoves))
        }
        try {
            withContext(Dispatchers.Main.immediate) {
                start()
                requestWeb = web
                withTimeoutOrNull(30_000L) { ready.await(); true }
                    ?: error("Fusion Stockfish page did not start.")
                requests[id] = lines
                val view = web ?: error("Fusion Stockfish WebView is unavailable.")
                view.evaluateJavascript("window.fusionSearch($request)", null)
            }
            val tracker = UciPvTracker(count)
            val started = System.nanoTime()
            val timeoutMs = NativeStockfishClient.computeSearchTimeoutMs(profile.moveTimeMs, profile.depth, profile.searchNodes)
            while (true) {
                val elapsed = (System.nanoTime() - started) / 1_000_000
                val remaining = (timeoutMs - elapsed).coerceAtLeast(0)
                if (remaining == 0L) error("Fusion Stockfish search timed out.")
                val line = withTimeoutOrNull(remaining) { lines.receive() }
                    ?: error("Fusion Stockfish search timed out.")
                if (line == "cancelled") break
                if (line.startsWith("bestmove ")) {
                    val bestMove = line.split(' ').getOrNull(1).orEmpty()
                    tracker.finalSnapshot(bestMove)?.let { emit(it) }
                    break
                }
                if (line.startsWith("info ")) {
                    val parsed = PersistentUciWsClient.parseUciInfoLine(line, pos, ENGINE_NAME, legal) ?: continue
                    if (tracker.accept(line, parsed)) tracker.snapshot()?.takeIf { it.pvLines.size >= count }?.let { emit(it) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A worker that no longer answers stop/ready cannot safely be reused:
            // UCI has no request IDs, so drain failures must restart the entire host.
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                if (requestWeb != null && web === requestWeb) {
                    fail(e.message ?: "Fusion Stockfish failed.")
                    val stale = web
                    web = null
                    runCatching { stale?.evaluateJavascript("window.fusionClose()", null) }
                    runCatching { stale?.removeJavascriptInterface("FusionStockfishAndroid") }
                    runCatching { stale?.destroy() }
                }
                Unit
            }
            throw e
        } finally {
            requests.remove(id)
            lines.close()
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                if (web === requestWeb) runCatching { web?.evaluateJavascript("window.fusionCancel($id)", null) }
                Unit
            }
        }
    }.flowOn(Dispatchers.Default)

    fun close() {
        val dispose = {
            requests.values.forEach { it.close() }
            requests.clear()
            val current = web
            web = null
            runCatching { current?.evaluateJavascript("window.fusionClose()", null) }
            runCatching { current?.removeJavascriptInterface("FusionStockfishAndroid") }
            runCatching { current?.destroy() }
            Unit
        }
        if (Looper.myLooper() == Looper.getMainLooper()) dispose() else handler.post { dispose() }
    }

    companion object { const val ENGINE_NAME = "Stockfish 18 Lite WASM" }
}

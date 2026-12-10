package com.example.maia

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.FusionAlphaOptions
import com.example.chess.FusionBlender
import com.example.chess.FusionMoveFeaturesCalc
import com.example.chess.MultiEngineCoordinator
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Requires the checksum-verified test model in the instrumentation APK; no network during test. */
@RunWith(AndroidJUnit4::class)
class MaiaDeviceTest {
    @Test fun importedMaia3AndBundledOriginalReturnLegalPredictions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ready = CountDownLatch(1); val installed = CountDownLatch(1)
        val one = CountDownLatch(1); val two = CountDownLatch(1)
        val failure = AtomicReference<String?>(null)
        val moves = arrayOfNulls<String>(2)
        val policy = AtomicReference<Map<String, Float>>(emptyMap())
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = MaiaWebView.create(instrumentation.targetContext)
            val client = web.webViewClient
            web.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.toString() == "${MaiaWebView.ORIGIN}/maia/test-fixture.onnx") {
                        return WebResourceResponse("application/octet-stream", null, 200, "OK",
                            mapOf("Cross-Origin-Resource-Policy" to "same-origin"), instrumentation.context.assets.open("maia3-fixture.onnx"))
                    }
                    return client.shouldInterceptRequest(view, request)
                }
            }
            web.addJavascriptInterface(object {
                @JavascriptInterface fun ready() { ready.countDown() }
                @JavascriptInterface fun installed(error: String) { if (error.isNotEmpty()) failure.set(error); installed.countDown() }
                @JavascriptInterface fun resultDetail(id: Int, payload: String) {
                    val data = JSONObject(payload)
                    if (id == 1) {
                        val rows = data.optJSONArray("moves")
                        policy.set(buildMap {
                            if (rows != null) for (index in 0 until rows.length()) {
                                val entry = rows.getJSONObject(index)
                                put(entry.getString("move"), entry.getDouble("confidence").toFloat())
                            }
                        })
                    }
                    result(id, data.optString("move", ""), data.optDouble("confidence", 0.0), data.optString("error", ""))
                }
                @JavascriptInterface fun result(id: Int, move: String, confidence: Double, error: String) {
                    if (error.isNotEmpty()) failure.set(error)
                    else if (!confidence.isFinite() || confidence !in 0.0..1.0) failure.set("Invalid confidence")
                    else if (id in 1..2) moves[id - 1] = move
                    if (id == 1) one.countDown() else if (id == 2) two.countDown()
                }
            }, "MaiaAndroid")
            web.loadUrl(MaiaWebView.INFERENCE)
        }
        try {
            assertTrue("WebView did not start", ready.await(60, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                web.evaluateJavascript("""(async()=>{try{const m=await import('https://appassets.androidplatform.net/maia/tools/doppelmaia/base-model.js');const r=await fetch('/maia/test-fixture.onnx');if(!r.ok)throw Error('fixture missing');await m.saveBase(await r.blob());MaiaAndroid.installed('');}catch(e){MaiaAndroid.installed(String(e.message||e));}})()""", null)
            }
            assertTrue("Model import timed out", installed.await(120, TimeUnit.SECONDS))
            assertTrue(failure.get(), failure.get() == null)
            val fen = ChessBoardEngine.STANDARD_START_FEN
            instrumentation.runOnMainSync { web.evaluateJavascript("window.predict(1,'base',2600,1500,'$fen',['$fen'],true)", null) }
            assertTrue("Maia 3 inference timed out", one.await(180, TimeUnit.SECONDS))
            assertTrue(failure.get(), failure.get() == null)
            val position = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            val legalMoves = ChessBoardEngine.generateLegalMoves(position)
            assertTrue("Maia 3 must return the full legal policy", policy.get().size == legalMoves.size)
            val coordinator = MultiEngineCoordinator(instrumentation.targetContext)
            try {
                val objective = runBlocking {
                    withTimeout(180_000) {
                        coordinator.evaluatePositionStream(position, emptyList(), fusionStockfish = FusionAlphaOptions())
                            .toList().last().evaluation
                    }
                }
                assertTrue("Fusion must not expose objective-only PVs", objective.pvLines.isEmpty())
                assertTrue("Fusion WASM must return objective candidates", objective.fusionObjectiveLines.isNotEmpty())
                val result = FusionBlender.blendAlpha(FusionAlphaOptions(), legalMoves.map { it.uci }.toSet(),
                    policy.get(), FusionBlender.fusionCandidates(objective.fusionObjectiveLines, position.sideToMove, objective.depth),
                    FusionMoveFeaturesCalc.moveFeatures(fen, legalMoves), 1, fen)
                assertTrue("Fusion must blend real Maia and Stockfish", result.ranked.isNotEmpty())
                assertTrue(result.ranked.first().move in legalMoves.map { it.uci })
            } finally { coordinator.close() }
            instrumentation.runOnMainSync { web.evaluateJavascript("window.predict(2,'legacy-base-1500',1500,2100,'$fen',['$fen'])", null) }
            assertTrue("Original Maia inference timed out", two.await(180, TimeUnit.SECONDS))
            val legal = ChessBoardEngine.generateLegalMoves(ChessBoardEngine.initialPosition(ChessVariant.STANDARD)).map { it.uci }.toSet()
            assertTrue("Maia 3 returned an illegal move: ${moves[0]}", moves[0] in legal)
            val legacyError = failure.get()
            if (legacyError == null) {
                assertTrue("Original Maia returned an illegal move: ${moves[1]}", moves[1] in legal)
            } else {
                // Old WebViews do not expose the isolation API. Verify a clear,
                // intentional failure rather than misreporting a successful prediction.
                assertTrue(legacyError, legacyError.contains("cross-origin isolation and SharedArrayBuffer"))
            }
        } finally { instrumentation.runOnMainSync { web.destroy() } }
    }
}

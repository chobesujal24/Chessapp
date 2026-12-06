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
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Real local Maia 3 CPU training smoke; small data, not an accuracy benchmark. */
@RunWith(AndroidJUnit4::class)
class MaiaTrainingDeviceTest {
    @Test fun importTrainAndSelectCpuAdapter() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val done = CountDownLatch(1); val result = AtomicReference("Timed out"); val selected = AtomicReference("")
        val games = listOf("1. e4 e5 2. Nf3 Nc6", "1. d4 d5 2. c4 e6", "1. c4 e5 2. Nc3 Nf6", "1. Nf3 d5 2. g3 Nf6")
            .joinToString("\n\n") { moves -> "[Event \"Test\"]\n[White \"trainer\"]\n[Black \"opponent\"]\n[WhiteElo \"1050\"]\n[Result \"1-0\"]\n\n$moves 1-0" }
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = MaiaWebView.create(instrumentation.targetContext)
            val original = web.webViewClient
            web.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.toString() == "${MaiaWebView.ORIGIN}/maia/test-fixture.onnx")
                        return WebResourceResponse("application/octet-stream", null, 200, "OK", mapOf("Cross-Origin-Resource-Policy" to "same-origin"), instrumentation.context.assets.open("maia3-fixture.onnx"))
                    return original.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView, url: String) {
                    val quotedGames = JSONObject.quote(games)
                    view.evaluateJavascript("""(() => {
                        const finish = message => TestBridge.done(message), deadline=Date.now()+340000;
                        const el=id=>document.getElementById(id);
                        const wait=(predicate,next)=>{ const poll=()=>{
                            if(Date.now()>deadline) { finish('Timed out. Status: '+(el('status')?.textContent||'')+' / '+(el('base-status')?.textContent||'')); return; }
                            try { if(predicate()) { next(); return; } } catch(e) { finish(String(e)); return; }
                            setTimeout(poll,300);
                        };poll(); };
                        const setFile=(id,file)=>{const transfer=new DataTransfer();transfer.items.add(file);el(id).files=transfer.files;el(id).dispatchEvent(new Event('change'));};
                        wait(()=>el('games')?.onchange, async ()=>{
                            try {
                                el('source').value='games';el('network').value='maia3';el('method').value='adapter';el('provider').value='wasm';
                                el('epochs').value='1';el('batch').value='1';el('features').value='64';el('limit').value='8';
                                setFile('games',new File([$quotedGames],'games.pgn',{type:'text/plain'}));
                                wait(()=>!el('dataset-stats').hidden && !el('save-data').disabled, async ()=>{
                                    try {
                                        const response=await fetch('/maia/test-fixture.onnx'); if(!response.ok) throw Error('Fixture missing');
                                        setFile('base',new File([await response.blob()],'base.onnx',{type:'application/octet-stream'}));
                                        wait(()=>!el('start').disabled,()=>{
                                            el('start').click();
                                            wait(()=>!el('use').disabled || el('status').classList.contains('error'),()=>{
                                                if(el('use').disabled) { finish('Training error: '+el('status').textContent); return; }
                                                el('use').click();
                                                wait(()=>el('status').textContent.includes('Saved and selected') || el('status').classList.contains('error'),()=>{
                                                    finish(el('status').classList.contains('error') ? el('status').textContent : 'OK');
                                                });
                                            });
                                        });
                                    } catch(e) { finish(String(e)); }
                                });
                            } catch(e) { finish(String(e)); }
                        });
                    })()""", null)
                }
            }
            web.addJavascriptInterface(object {
                @JavascriptInterface fun selectedModel(): String = selected.get()
                @JavascriptInterface fun selfElo() = 1500
                @JavascriptInterface fun opponentElo() = 1500
                @JavascriptInterface fun predictionTarget() = "current"
                @JavascriptInterface fun useModel(id: String, elo: Int, opponent: Int, target: String) { selected.set(id) }
            }, "MaiaAndroid")
            web.addJavascriptInterface(object {
                @JavascriptInterface fun done(message: String) { result.set(message); done.countDown() }
            }, "TestBridge")
            web.loadUrl(MaiaWebView.TRAINER)
        }
        try {
            assertTrue("Training test timed out", done.await(360, TimeUnit.SECONDS))
            assertTrue(result.get(), result.get() == "OK")
            assertTrue("Trained model was not selected", selected.get().startsWith("maia3-"))
            val ready = CountDownLatch(1); val prediction = CountDownLatch(1); val predicted = AtomicReference("")
            lateinit var inference: WebView
            instrumentation.runOnMainSync {
                inference = MaiaWebView.create(instrumentation.targetContext)
                inference.addJavascriptInterface(object {
                    @JavascriptInterface fun ready() { ready.countDown() }
                    @JavascriptInterface fun result(id: Int, move: String, confidence: Double, error: String) {
                        predicted.set(if (error.isEmpty()) move else "ERROR: $error"); prediction.countDown()
                    }
                }, "MaiaAndroid")
                inference.loadUrl(MaiaWebView.INFERENCE)
            }
            try {
                assertTrue("Inference page did not start", ready.await(60, TimeUnit.SECONDS))
                val fen = ChessBoardEngine.STANDARD_START_FEN
                instrumentation.runOnMainSync { inference.evaluateJavascript("window.predict(1,'${selected.get()}',1500,1500,'$fen',['$fen'])", null) }
                assertTrue("Trained model inference timed out", prediction.await(180, TimeUnit.SECONDS))
                val legal = ChessBoardEngine.generateLegalMoves(ChessBoardEngine.initialPosition(ChessVariant.STANDARD)).map { it.uci }.toSet()
                assertTrue("Trained model returned ${predicted.get()}", predicted.get() in legal)
            } finally { instrumentation.runOnMainSync { inference.destroy() } }
        } finally { instrumentation.runOnMainSync { web.destroy() } }
    }
}

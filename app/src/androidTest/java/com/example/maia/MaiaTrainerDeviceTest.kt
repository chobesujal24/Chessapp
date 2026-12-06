package com.example.maia

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Exercise the real packaged trainer UI with a deterministic public-API fixture. */
@RunWith(AndroidJUnit4::class)
class MaiaTrainerDeviceTest {
    @Test fun fetchPrepareFilterSaveAndRestore() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val done = CountDownLatch(1)
        val result = AtomicReference("Timed out")
        val variants = listOf("1. e4 e5 2. Nf3 Nc6", "1. d4 d5 2. c4 e6", "1. c4 e5 2. Nc3 Nf6", "1. Nf3 d5 2. g3 Nf6")
        val games = JSONArray()
        variants.forEachIndexed { i, moves ->
            val pgn = "[Event \"Test\"]\n[White \"trainer\"]\n[Black \"opponent\"]\n[WhiteElo \"1050\"]\n[BlackElo \"1100\"]\n[Result \"1-0\"]\n\n$moves 1-0"
            games.put(JSONObject().put("url", "game-$i").put("pgn", pgn).put("rules", "chess").put("time_class", "rapid").put("end_time", 1738368000 + i))
        }
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = MaiaWebView.create(instrumentation.targetContext)
            val original = web.webViewClient
            web.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.path == "/maia/games.download") {
                        val json = when (request.url.getQueryParameter("path")) {
                            "archives" -> JSONObject().put("archives", JSONArray().put("https://api.chess.com/pub/player/trainer/games/2025/02"))
                            "month" -> JSONObject().put("games", games)
                            else -> JSONObject()
                        }.toString()
                        return WebResourceResponse("application/json", "UTF-8", 200, "OK", mapOf("Cross-Origin-Resource-Policy" to "same-origin"), ByteArrayInputStream(json.toByteArray()))
                    }
                    return original.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript("""(() => {
                        const finish = message => TestBridge.done(message);
                        const deadline = Date.now() + 80000;
                        const wait = (predicate, next) => { const poll = () => {
                            if (Date.now() > deadline) { finish('Timed out; status=' + (document.getElementById('status')?.textContent || '') + '; data=' + (document.getElementById('data-status')?.textContent || '')); return; }
                            try { if (predicate()) { next(); return; } } catch(e) { finish(String(e)); return; }
                            setTimeout(poll, 200);
                        }; poll(); };
                        wait(() => document.getElementById('fetch-games')?.onclick, () => {
                            document.getElementById('fetch-user').value='trainer';
                            document.getElementById('fetch-games').click();
                            wait(() => !document.getElementById('dataset-stats').hidden, () => {
                                const train = Number(document.getElementById('train-positions').textContent.replaceAll(',', ''));
                                const valid = Number(document.getElementById('validation-positions').textContent.replaceAll(',', ''));
                                if (!train || !valid || document.getElementById('filter-elo').value !== '1050') { finish('Incorrect prepared dataset'); return; }
                                document.getElementById('save-data').click();
                                wait(() => document.getElementById('status').textContent.includes('saved locally'), () => {
                                    document.getElementById('restore-data').click();
                                    wait(() => document.getElementById('data-status').textContent.includes('Checked saved positions'), () => {
                                        wait(() => !document.getElementById('dataset-stats').hidden, () => finish('OK'));
                                    });
                                });
                            });
                        });
                    })()""", null)
                }
            }
            web.addJavascriptInterface(object {
                @JavascriptInterface fun selectedModel() = ""
                @JavascriptInterface fun selfElo() = 1500
                @JavascriptInterface fun opponentElo() = 1500
                @JavascriptInterface fun predictionTarget() = "reply"
            }, "MaiaAndroid")
            web.addJavascriptInterface(object {
                @JavascriptInterface fun done(message: String) { result.set(message); done.countDown() }
            }, "TestBridge")
            web.loadUrl(MaiaWebView.TRAINER)
        }
        try {
            assertTrue("Trainer test timed out", done.await(100, TimeUnit.SECONDS))
            assertTrue(result.get(), result.get() == "OK")
        } finally { instrumentation.runOnMainSync { web.destroy() } }
    }
}

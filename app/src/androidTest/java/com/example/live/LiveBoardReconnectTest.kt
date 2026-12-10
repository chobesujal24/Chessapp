package com.example.live

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveBoardReconnectTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun samePositionIsReportedAgainAfterBoardDisappears() {
        val loaded = CountDownLatch(1)
        lateinit var web: WebView
        compose.setContent {
            AndroidView(modifier = Modifier.size(360.dp, 640.dp), factory = { context ->
                WebView(context).apply {
                    web = this
                    settings.javaScriptEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            view.evaluateJavascript(AcasWebBridgeScripts.INJECTION_SCRIPT) {
                                view.postDelayed({ loaded.countDown() }, 1000)
                            }
                        }
                    }
                    loadDataWithBaseURL("https://www.chess.com/", """
                        <!doctype html><html><head><meta name="viewport" content="width=device-width"></head>
                        <body><script>
                        window.messages=[];
                        window.AcasCommLinkChannel={postMessage:s=>window.messages.push(JSON.parse(s))};
                        </script><wc-chess-board style="display:block;width:320px;height:320px">
                        <div class="piece wk square-51"></div><div class="piece bk square-58"></div>
                        </wc-chess-board></body></html>
                    """.trimIndent(), "text/html", "UTF-8", null)
                }
            }, onRelease = { it.destroy() })
        }
        assertTrue("initial board did not load", loaded.await(30, TimeUnit.SECONDS))
        val complete = CountDownLatch(1)
        var result = ""
        compose.runOnUiThread {
            web.evaluateJavascript("""(function(){
                clearInterval(window.__ACAS_INTERVAL__);
                window.savedBoard=document.querySelector('wc-chess-board');
                window.savedBoard.remove();
                setTimeout(() => document.body.appendChild(window.savedBoard), 400);
            })()""") {
                web.postDelayed({
                    web.evaluateJavascript("JSON.stringify(window.messages)") {
                        result = it
                        complete.countDown()
                    }
                }, 1200)
            }
        }
        assertTrue("reconnected board was not scanned", complete.await(30, TimeUnit.SECONDS))
        val messages = JSONArray(JSONTokener(result).nextValue() as String)
        val positions = (0 until messages.length()).map { messages.getJSONObject(it) }
            .filter { it.optString("type") == "boardState" }
        assertTrue("expected initial and reconnected positions: $messages", positions.size >= 2)
        assertEquals(positions.first().getString("fen"), positions.last().getString("fen"))
        assertTrue((0 until messages.length()).map { messages.getJSONObject(it) }
            .any { it.optString("type") == "boardStatus" && !it.optBoolean("detected", true) })
    }
}

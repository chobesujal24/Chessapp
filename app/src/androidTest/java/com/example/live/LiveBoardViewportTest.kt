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
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the actual Chromium layout, including a page with no mobile viewport. */
@RunWith(AndroidJUnit4::class)
class LiveBoardViewportTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @SuppressLint("SetJavaScriptEnabled")
    private fun inspectPage(host: String, meta: String = "", desktopGrid: Boolean = false): JSONObject {
        // Reproduce Chess.com's desktop grid and its named board column/gutters.
        val layoutCss = if (desktopGrid) """
            <style>
            body.board-layout { display:grid; grid-template-columns: 135px 55px 220px 250px; padding-left: 30px;
                --boardContainerWidth: 450px; --boardWidth: 220px; --evalAndGutter: 70px;
                --boardLayoutChessboardBoardMargin: 0 0 0 230px; }
            .board-layout-main { grid-column:3; display:flex; flex-direction:column; }
            .board-layout-chessboard { display:grid; grid-template-columns: [evaluation] var(--evalAndGutter) [pieces] 0px [board] var(--boardContainerWidth) [board-controls] 0px; }
            .board-layout-chessboard > * { grid-row:1; }
            .board-layout-chessboard .board { grid-column:board; margin:var(--boardLayoutChessboardBoardMargin); }
            </style>
        """.trimIndent() else ""
        val finished = CountDownLatch(1)
        lateinit var web: WebView
        compose.setContent {
            AndroidView(modifier = Modifier.size(width = 360.dp, height = 640.dp), factory = { context ->
                WebView(context).apply {
                    web = this
                    settings.javaScriptEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            view.evaluateJavascript(AcasWebBridgeScripts.RENDERER_STABILITY_SHIM) {
                                // A viewport-meta change schedules Chromium's media-query/layout pass
                                // asynchronously; wait for it before measuring the board.
                                view.postDelayed({ finished.countDown() }, 1000)
                            }
                        }
                    }
                    loadDataWithBaseURL("https://$host/", """
                        <!doctype html><html><head>$meta $layoutCss</head>
                        <body class="board-layout"><main class="board-layout-main">
                        <div id="board-layout-player-top" class="board-layout-player">Opponent</div>
                        <div class="board-layout-chessboard" style="width:220px;height:220px">
                        <chess-board id="board-play-computer" class="board" style="display:block;width:220px;height:220px"></chess-board>
                        </div><div id="board-layout-player-bottom" class="board-layout-player">Player</div>
                        </main><aside class="board-layout-sidebar">Controls</aside></body></html>
                    """.trimIndent(), "text/html", "UTF-8", null)
                }
            }, onRelease = { it.destroy() })
        }
        assertTrue("page/shim did not load", finished.await(30, TimeUnit.SECONDS))
        val result = CountDownLatch(1)
        var json = ""
        compose.runOnUiThread {
            web.evaluateJavascript("""(function(){let b=document.querySelector('chess-board').getBoundingClientRect(); return JSON.stringify({viewport:innerWidth, height:innerHeight, board:b.width, boardHeight:b.height, left:b.left, right:b.right,
                hitLeft:document.elementFromPoint(b.left+5,b.top+b.height/2)?.tagName,
                hitRight:document.elementFromPoint(b.right-5,b.top+b.height/2)?.tagName, meta:document.querySelector('meta[name=viewport]')?.content || '', host:location.hostname, media:matchMedia('(orientation: portrait) and (max-width: 760px)').matches, variable:getComputedStyle(document.documentElement).getPropertyValue('--acas-board-size'), style:document.querySelector('#acas-lite-css')?.textContent || '', hit:document.elementFromPoint(b.left+b.width/2,b.top+b.height/2)?.tagName});})()""") {
                json = it
                result.countDown()
            }
        }
        assertTrue("layout query timed out", result.await(30, TimeUnit.SECONDS))
        return JSONObject(JSONTokener(json).nextValue() as String)
    }

    @Test fun chessComWithoutViewportUsesMobileWidthAndClickableSquareBoard() {
        val data = inspectPage("www.chess.com")
        assertTrue(data.toString(), data.getInt("viewport") <= 400)
        assertTrue(data.toString(), data.getDouble("board") >= data.getDouble("viewport") - 2)
        assertEquals(data.getDouble("board"), data.getDouble("boardHeight"), 1.0)
        assertEquals("CHESS-BOARD", data.getString("hit"))
        assertTrue(data.getString("meta").contains("width=device-width"))
    }

    @Test fun desktopGridDoesNotPushTheBoardOffScreen() {
        val data = inspectPage("www.chess.com", desktopGrid = true)
        assertTrue(data.toString(), data.getDouble("board") >= data.getDouble("viewport") - 2)
        assertTrue(data.toString(), data.getDouble("left") >= -1 && data.getDouble("left") <= 1)
        assertTrue(data.toString(), data.getDouble("right") <= data.getDouble("viewport") + 1)
        assertEquals(data.getDouble("board"), data.getDouble("boardHeight"), 1.0)
        assertEquals("CHESS-BOARD", data.getString("hitLeft"))
        assertEquals("CHESS-BOARD", data.getString("hitRight"))
    }

    @Test fun otherSitesKeepTheirOwnViewportAndBoardSizing() {
        val data = inspectPage("example.org", "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        assertEquals(220.0, data.getDouble("board"), 1.0)
        assertEquals("width=device-width, initial-scale=1", data.getString("meta"))
    }
}

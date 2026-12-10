package com.example.maia

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.RenderProcessGoneDetail
import android.view.ViewGroup
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.URL

/** Serves packaged files and strictly validated public model/game requests; all other requests and navigation are denied. */
object MaiaWebView {
    const val ORIGIN = "https://appassets.androidplatform.net"
    const val TRAINER = "$ORIGIN/maia/tools/doppelmaia/android.html"
    const val INFERENCE = "$ORIGIN/maia/tools/doppelmaia/inference.html"
    const val FUSION_STOCKFISH = "$ORIGIN/maia/tools/doppelmaia/fusion-stockfish.html"

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context, onRendererGone: () -> Unit = {}, onPageLoaded: (WebView) -> Unit = {}): WebView = WebView(context).apply {
        // Keep the offscreen/local ONNX WebView renderer waivable when hidden so Android LMKD
        // reclaims this renderer under memory pressure instead of killing the host app process.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
        }
        // Keep our trusted, locally served pages in their own persistent profile.
        // Only opt this exact origin into WebView's relaxed isolation on versions
        // that explicitly support it; never allowlist arbitrary browsing content.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(this, "maia-local")
            if (WebViewFeature.isFeatureSupported(WebViewFeature.CROSS_ORIGIN_ISOLATED_ALLOWLIST)) {
                WebViewCompat.getProfile(this).setCrossOriginIsolatedAllowlist(setOf(ORIGIN))
            }
        }
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        // The system picker grants access only to user-selected content URIs.
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // A dead renderer cannot be reused. Detach and destroy every affected
                // WebView or Android may terminate the app after an OOM/crash.
                runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                runCatching { view.destroy() }
                onRendererGone()
                return true
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (url == TRAINER || url == INFERENCE || url == FUSION_STOCKFISH) onPageLoaded(view)
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val u: Uri = request.url
                val path = u.path ?: ""
                if (u.scheme != "https" || u.host != "appassets.androidplatform.net" || u.port != -1 ||
                    !path.startsWith("/maia/") || path.split('/').any { it == ".." || it == "." } || request.method != "GET") return denied()
                if (path == "/maia/base-model.download") return downloadBase()
                if (path == "/maia/games.download") return downloadGames(u)
                return try {
                    val input = context.assets.open(path.removePrefix("/"))
                    val mime = when (path.substringAfterLast('.', "")) {
                        "html" -> "text/html"; "js", "mjs" -> "text/javascript"
                        "json" -> "application/json"; "wasm" -> "application/wasm"
                        else -> "application/octet-stream"
                    }
                    WebResourceResponse(mime, if (mime.startsWith("text/") || mime == "application/json") "UTF-8" else null,
                        200, "OK", mapOf("Document-Isolation-Policy" to "isolate-and-require-corp",
                            "Cross-Origin-Opener-Policy" to "same-origin",
                            "Cross-Origin-Embedder-Policy" to "require-corp",
                            "Cross-Origin-Resource-Policy" to "same-origin",
                            // 'unsafe-eval' is required by bundled Emscripten/ONNX Runtime Web (new Function in embind methodCaller).
                            // Safe here because this WebView strictly serves packaged local assets and denies all external navigation.
                            "Content-Security-Policy" to "default-src 'self'; script-src 'self' 'wasm-unsafe-eval' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; worker-src 'self' blob:; connect-src 'self'; object-src 'none'; base-uri 'none'"), input)
                } catch (_: Exception) { denied() }
            }
        }
    }
    // Pinned, immutable public upstream sources (commit-pinned raw CDN primary to avoid
    // GitHub's 60 req/hr unauthenticated api.github.com IP limit, with git-blob fallback).
    // SHA-256 is verified by saveBase before anything enters persistent storage.
    private val BASE_MODEL_ENDPOINTS = listOf(
        "https://raw.githubusercontent.com/Psyyke/A.C.A.S/aa2b26ac3b64bd98a8d24159381c4c590d88e2f1/app/assets/engines/Maia3/model/maia3_simplified.onnx" to "application/octet-stream",
        "https://api.github.com/repos/Psyyke/A.C.A.S/git/blobs/f8a21282b2a8e8a44257fba20d4b40f9b9678c38" to "application/vnd.github.raw+json"
    )

    private fun downloadBase(): WebResourceResponse {
        val maxSize = 45_683_686L
        for ((endpoint, accept) in BASE_MODEL_ENDPOINTS) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(endpoint).openConnection() as HttpURLConnection
                val conn = connection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 20_000; conn.readTimeout = 30_000
                conn.setRequestProperty("Accept", accept)
                conn.setRequestProperty("User-Agent", "ChessApp-Maia3")
                check(conn.responseCode == 200) { "Model download failed (${conn.responseCode})" }
                val length = conn.contentLengthLong
                check(length < 0 || length == maxSize) { "Unexpected model size" }
                val stream = object : FilterInputStream(conn.inputStream) {
                    private var count = 0L
                    override fun read(): Int {
                        val value = `in`.read()
                        if (value >= 0 && ++count > maxSize) throw java.io.IOException("Model is too large")
                        return value
                    }
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val size = `in`.read(b, off, len)
                        if (size > 0) { count += size; if (count > maxSize) throw java.io.IOException("Model is too large") }
                        return size
                    }
                    override fun close() { try { super.close() } finally { conn.disconnect() } }
                }
                return WebResourceResponse("application/octet-stream", null, 200, "OK",
                    mapOf("Cross-Origin-Resource-Policy" to "same-origin", "Content-Length" to maxSize.toString(), "Cache-Control" to "no-store"), stream)
            } catch (_: Exception) {
                connection?.disconnect()
            }
        }
        return WebResourceResponse("text/plain", "UTF-8", 503, "Model download failed", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
    // The URL is constructed from validated user options, never from a remote
    // archive URL. Requests cannot carry app cookies or authentication.
    private fun downloadGames(uri: Uri): WebResourceResponse {
        val target = PublicGameRequest.target(uri) ?: return denied()
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(target).openConnection() as HttpURLConnection
            val conn = connection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 20_000; conn.readTimeout = 45_000
            conn.setRequestProperty("Accept", if (uri.getQueryParameter("site") == "lichess") "application/x-ndjson" else "application/json")
            conn.setRequestProperty("Accept-Encoding", "identity")
            conn.setRequestProperty("User-Agent", "ChessApp-Maia-Game-Importer")
            val code = conn.responseCode
            if (code != 200) {
                conn.disconnect()
                val status = if (code == 404 || code == 429) code else 502
                return WebResourceResponse("text/plain", "UTF-8", status, if (status == 404) "Not Found" else if (status == 429) "Too Many Requests" else "Bad Gateway", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            val max = 32L * 1024 * 1024
            check(conn.contentLengthLong < 0 || conn.contentLengthLong <= max) { "Response too large" }
            val stream = object : FilterInputStream(conn.inputStream) {
                private var count = 0L
                override fun read(): Int {
                    val value = `in`.read()
                    if (value >= 0 && ++count > max) throw java.io.IOException("Response too large")
                    return value
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = `in`.read(b, off, len)
                    if (n > 0) { count += n; if (count > max) throw java.io.IOException("Response too large") }
                    return n
                }
                override fun close() { try { super.close() } finally { conn.disconnect() } }
            }
            WebResourceResponse("application/octet-stream", null, 200, "OK",
                mapOf("Cross-Origin-Resource-Policy" to "same-origin", "Cache-Control" to "no-store"), stream)
        } catch (_: Exception) {
            connection?.disconnect()
            WebResourceResponse("text/plain", "UTF-8", 502, "Game service unavailable", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
    }
    private fun denied() = WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

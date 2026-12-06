package com.example.maia

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/** Only packaged files are served; every other request and navigation is denied. */
object MaiaWebView {
    const val ORIGIN = "https://appassets.androidplatform.net"
    const val TRAINER = "$ORIGIN/maia/tools/doppelmaia/android.html"
    const val INFERENCE = "$ORIGIN/maia/tools/doppelmaia/inference.html"

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        // The system picker grants access only to user-selected content URIs.
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val u: Uri = request.url
                val path = u.path ?: ""
                if (u.scheme != "https" || u.host != "appassets.androidplatform.net" || u.port != -1 ||
                    !path.startsWith("/maia/") || path.split('/').any { it == ".." || it == "." } || request.method != "GET") return denied()
                return try {
                    val input = context.assets.open(path.removePrefix("/"))
                    val mime = when (path.substringAfterLast('.', "")) {
                        "html" -> "text/html"; "js", "mjs" -> "text/javascript"
                        "json" -> "application/json"; "wasm" -> "application/wasm"
                        else -> "application/octet-stream"
                    }
                    WebResourceResponse(mime, if (mime.startsWith("text/") || mime == "application/json") "UTF-8" else null,
                        200, "OK", mapOf("Cross-Origin-Opener-Policy" to "same-origin",
                            "Cross-Origin-Embedder-Policy" to "require-corp",
                            "Cross-Origin-Resource-Policy" to "same-origin",
                            "Content-Security-Policy" to "default-src 'self'; script-src 'self' 'wasm-unsafe-eval' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; worker-src 'self' blob:; connect-src 'self'; object-src 'none'; base-uri 'none'"), input)
                } catch (_: Exception) { denied() }
            }
        }
    }
    private fun denied() = WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

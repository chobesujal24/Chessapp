package com.example.net

import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp base client and bounded I/O utilities.
 *
 * Deriving per-feature clients with `base.newBuilder()` reuses a single [okhttp3.ConnectionPool]
 * and [okhttp3.Dispatcher] across the app instead of spawning redundant daemon thread pools and
 * socket pools, while disabling HTTPS-to-HTTP downgrade redirects by default.
 */
object SharedHttpClients {
    val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    /** Returns true for `https://` URLs with a non-blank host and no embedded credentials. */
    fun isHttpsUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 4096) return false
        val uri = runCatching { URI(trimmed.substringBefore('#').substringBefore('?')) }.getOrNull() ?: return false
        return "https".equals(uri.scheme, ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.rawUserInfo.isNullOrEmpty()
    }

    /**
     * Returns true for `http://` loopback addresses permitted by `network_security_config.xml`
     * (`127.0.0.1`, `localhost`, `10.0.2.2`).
     */
    fun isLoopbackHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 4096) return false
        val uri = runCatching { URI(trimmed.substringBefore('#').substringBefore('?')) }.getOrNull() ?: return false
        if (!"http".equals(uri.scheme, ignoreCase = true)) return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host == "127.0.0.1" || host == "localhost" || host == "10.0.2.2"
    }

    /** Returns true for `https://` URLs or loopback `http://` URLs. */
    fun isHttpsOrLoopbackUrl(raw: String): Boolean = isHttpsUrl(raw) || isLoopbackHttpUrl(raw)
}

/** Reads an HTTP [ResponseBody] as UTF-8 up to [maxBytes], failing before OOM on oversized payloads. */
@Throws(IOException::class)
fun ResponseBody.readUtf8Limited(maxBytes: Long): String {
    require(maxBytes > 0L) { "maxBytes must be positive" }
    val declared = contentLength()
    if (declared > maxBytes) {
        throw IOException("Response exceeds maximum allowed size ($maxBytes bytes).")
    }
    byteStream().use { input ->
        val initial = if (declared in 1L..65_536L) declared.toInt() else 4096
        val out = ByteArrayOutputStream(initial)
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n.toLong() > maxBytes - total) {
                throw IOException("Response exceeds maximum allowed size ($maxBytes bytes).")
            }
            out.write(buffer, 0, n)
            total += n
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

/** Reads a [File] as UTF-8 up to [maxBytes], rejecting oversized files before loading them into heap. */
@Throws(IOException::class)
fun File.readUtf8Limited(maxBytes: Long): String {
    require(maxBytes > 0L) { "maxBytes must be positive" }
    if (length() > maxBytes) {
        throw IOException("File ${name} exceeds maximum allowed size ($maxBytes bytes).")
    }
    inputStream().use { input ->
        val out = ByteArrayOutputStream(length().coerceIn(256L, 65_536L).toInt())
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n.toLong() > maxBytes - total) {
                throw IOException("File ${name} exceeds maximum allowed size ($maxBytes bytes).")
            }
            out.write(buffer, 0, n)
            total += n
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

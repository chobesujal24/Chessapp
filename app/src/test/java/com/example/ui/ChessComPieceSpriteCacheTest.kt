package com.example.ui

import android.graphics.Bitmap
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.compose.ui.graphics.ImageBitmap
import android.util.LruCache
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.ui.theme.PieceVisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Regression tests for the sprite cache's concurrency fixes:
 *  - prefetchStyle honours the per-key failure backoff (no CDN hammering),
 *  - clearDiskCache beats in-flight loads (no memory/disk resurrection),
 *  - successful loads bump cacheRevision through the atomic update path.
 * Network is replaced with a fake interceptor, so every test is hermetic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ChessComPieceSpriteCacheTest {
    private val style = PieceVisualStyle.NEO
    private val piece = Piece(PieceColor.WHITE, PieceType.KING)
    private val slug = style.chessComSlug
    private val code = "wk"
    private val key = "$slug/$code"
    private val pngBytes = pseudoRandomPng()

    private lateinit var cache: ChessComPieceSpriteCache
    private lateinit var cacheRoot: File

    @Before fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        cache = ChessComPieceSpriteCache(context)
        cacheRoot = File(context.cacheDir, "chesscom_pieces")
    }

    @Test fun prefetchStyleSkipsKeysInFailureBackoff() {
        val calls = AtomicInteger(0)
        installClient { request ->
            calls.incrementAndGet()
            response(request, 404)
        }

        cache.prefetchStyle(style)
        awaitUntil("first prefetch marks every piece failed") {
            failedKeys().size >= 12
        }
        val callsAfterFirstPass = calls.get()
        assertTrue("first pass must have attempted the network", callsAfterFirstPass >= 12)

        // Second pass: every key is inside the 120s backoff window, so no request may fire.
        cache.prefetchStyle(style)
        Thread.sleep(400)
        assertEquals(
            "prefetch must not re-attempt keys inside the failure backoff",
            callsAfterFirstPass, calls.get()
        )
    }

    @Test fun clearDiskCacheBeatsAnInFlightLoad() {
        val gate = CountDownLatch(1)
        val downloadStarted = CountDownLatch(1)
        installClient { request ->
            downloadStarted.countDown()
            gate.await(5, TimeUnit.SECONDS)
            response(request, 200, pngBytes)
        }

        val file = File(cacheRoot, "$slug/$code.png")
        val before = cache.cacheRevision.value
        assertNull(cache.getSprite(style, piece))
        assertTrue("download must start", downloadStarted.await(5, TimeUnit.SECONDS))

        cache.clearDiskCache()
        awaitUntil("clearDiskCache bumps the epoch") {
            field<AtomicInteger>("clearEpoch").get() >= 1
        }

        gate.countDown()
        awaitUntil("in-flight load settles") {
            field<MutableSet<String>>("inFlightKeys").isEmpty()
        }

        // The pre-clear load must not republish into memory or disk.
        val memory = field<LruCache<String, ImageBitmap>>("memoryCache")
        assertNull("stale sprite must not resurrect in memory", memory.get(key))
        assertFalse("stale sprite must not resurrect on disk", file.exists())
        assertTrue("clear itself bumps the revision", cache.cacheRevision.value > before)
    }

    @Test fun diskHitLoadsIntoMemoryAndBumpsRevision() {
        installClient { request -> response(request, 404) } // must never be reached
        val file = File(cacheRoot, "$slug/$code.png")
        file.parentFile.mkdirs()
        file.writeBytes(pngBytes)

        val before = cache.cacheRevision.value
        assertNull(cache.getSprite(style, piece))
        awaitUntil("disk hit bumps cacheRevision") { cache.cacheRevision.value > before }
        assertNotNull("second lookup served from memory", cache.getSprite(style, piece))
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private fun installClient(handler: (Request) -> Response) {
        val fake = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        val field = ChessComPieceSpriteCache::class.java.getDeclaredField("client")
        field.isAccessible = true
        field.set(cache, fake)
    }

    private fun response(request: Request, code: Int, bytes: ByteArray? = null): Response {
        val body = if (bytes != null) {
            bytes.toResponseBody("image/png".toMediaType())
        } else {
            ByteArray(0).toResponseBody()
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Not Found")
            .body(body)
            .build()
    }

    private fun failedKeys(): Set<String> {
        // Collections.synchronizedMap requires holding the map monitor while iterating.
        val map = field<MutableMap<String, Long>>("failedUntilMs")
        return synchronized(map) { map.keys.toSet() }
    }

    private fun <T> field(name: String): T {
        val f = ChessComPieceSpriteCache::class.java.getDeclaredField(name)
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return f.get(cache) as T
    }

    private fun awaitUntil(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("timed out waiting for: $what")
            }
            Thread.sleep(20)
        }
    }

    companion object {
        /** A decode-able PNG larger than the 256-byte sanity floor in loadOrDownload. */
        private fun pseudoRandomPng(): ByteArray {
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val v = (x * 73856093 xor y * 19349663) and 0xFFFFFF
                    bmp.setPixel(x, y, 0xFF000000.toInt() or v)
                }
            }
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            check(out.size() > 256) { "test PNG too small: ${out.size()}" }
            return out.toByteArray()
        }
    }
}

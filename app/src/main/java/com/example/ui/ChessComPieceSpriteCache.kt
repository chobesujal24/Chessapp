package com.example.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.ui.theme.PieceVisualStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.example.net.SharedHttpClients
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Two-tier (in-memory LruCache + app cacheDir disk) Chess.com HD piece sprite fetcher.
 * Fetches official 150px PNG piece sprites per style on Dispatchers.IO and seamlessly falls
 * back to procedural ChessPieceRenderer vectors while downloading or when offline.
 */
class ChessComPieceSpriteCache(context: Context) {

    private val cacheRoot = File(context.applicationContext.cacheDir, "chesscom_pieces")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = SharedHttpClients.base.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Sized for the full style catalogue (12 piece codes each) so scrolling the gallery in the
    // Tools screen never evicts a set that is still on screen.
    private val memoryCache = LruCache<String, ImageBitmap>(
        (PieceVisualStyle.entries.size * 12).coerceAtLeast(96)
    )
    private val inFlightKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val failedUntilMs = Collections.synchronizedMap(HashMap<String, Long>())

    private val _cacheRevision = MutableStateFlow(0)
    val cacheRevision: StateFlow<Int> = _cacheRevision.asStateFlow()

    // Bumped by clearDiskCache; loads issued under an older epoch must not republish into the
    // just-cleared memory/disk caches (otherwise a clear loses the race with an in-flight fetch).
    private val clearEpoch = AtomicInteger(0)

    companion object {
        private const val RETRY_BACKOFF_MS = 120_000L

        private val ALL_PIECES: List<Piece> = buildList {
            for (color in PieceColor.entries) {
                for (type in PieceType.entries) {
                    add(Piece(color, type))
                }
            }
        }

        fun pieceCode(piece: Piece): String {
            val c = if (piece.color == PieceColor.WHITE) 'w' else 'b'
            val t = when (piece.type) {
                PieceType.PAWN -> 'p'
                PieceType.KNIGHT -> 'n'
                PieceType.BISHOP -> 'b'
                PieceType.ROOK -> 'r'
                PieceType.QUEEN -> 'q'
                PieceType.KING -> 'k'
            }
            return "$c$t"
        }
    }

    /**
     * Non-blocking lookup suitable for Canvas draw calls.
     * Returns the decoded ImageBitmap if ready in memory, otherwise schedules an async
     * disk/network load on Dispatchers.IO and returns null so the caller draws vector fallback.
     */
    fun getSprite(
        style: PieceVisualStyle,
        piece: Piece,
        onlineSpritesEnabled: Boolean = true
    ): ImageBitmap? {
        if (!onlineSpritesEnabled) return null
        val slug = style.chessComSlug
        val code = pieceCode(piece)
        val key = "$slug/$code"

        memoryCache.get(key)?.let { return it }

        val retryAt = failedUntilMs[key]
        if (retryAt != null && System.currentTimeMillis() < retryAt) {
            return null
        }

        if (inFlightKeys.add(key)) {
            val epoch = clearEpoch.get()
            scope.launch {
                try {
                    val bmp = loadOrDownload(slug, code, epoch)
                    if (bmp != null) {
                        if (clearEpoch.get() == epoch) {
                            memoryCache.put(key, bmp)
                            failedUntilMs.remove(key)
                            _cacheRevision.update { it + 1 }
                        }
                    } else if (clearEpoch.get() == epoch) {
                        failedUntilMs[key] = System.currentTimeMillis() + RETRY_BACKOFF_MS
                    }
                } finally {
                    inFlightKeys.remove(key)
                }
            }
        }
        return null
    }

    /**
     * Prefetches all 12 piece sprites for a given PieceVisualStyle in the background.
     */
    fun prefetchStyle(style: PieceVisualStyle, onlineSpritesEnabled: Boolean = true) {
        if (!onlineSpritesEnabled) return
        val slug = style.chessComSlug
        scope.launch {
            val epoch = clearEpoch.get()
            var loadedAny = false
            for (piece in ALL_PIECES) {
                val code = pieceCode(piece)
                val key = "$slug/$code"
                if (memoryCache.get(key) != null) continue
                // Honour the failure backoff like getSprite does: a prefetch burst must not
                // hammer a CDN that is already failing.
                val retryAt = failedUntilMs[key]
                if (retryAt != null && System.currentTimeMillis() < retryAt) continue
                if (!inFlightKeys.add(key)) continue
                try {
                    val bmp = loadOrDownload(slug, code, epoch)
                    if (bmp != null) {
                        if (clearEpoch.get() == epoch) {
                            memoryCache.put(key, bmp)
                            failedUntilMs.remove(key)
                            loadedAny = true
                        }
                    } else if (clearEpoch.get() == epoch) {
                        failedUntilMs[key] = System.currentTimeMillis() + RETRY_BACKOFF_MS
                    }
                } finally {
                    inFlightKeys.remove(key)
                }
            }
            if (loadedAny) {
                _cacheRevision.update { it + 1 }
            }
        }
    }

    fun clearDiskCache() {
        scope.launch {
            // Loads issued before this point must not republish into the just-cleared caches.
            clearEpoch.incrementAndGet()
            memoryCache.evictAll()
            failedUntilMs.clear()
            runCatching { cacheRoot.deleteRecursively() }
            _cacheRevision.update { it + 1 }
        }
    }

    private fun loadOrDownload(slug: String, code: String, expectedEpoch: Int): ImageBitmap? {
        val dir = File(cacheRoot, slug)
        val file = File(dir, "$code.png")

        if (file.exists() && file.length() > 256L) {
            val decoded = decodeSafe(file)
            if (decoded != null) return decoded
            runCatching { file.delete() }
        }

        val urls = listOf(
            "https://images.chesscomfiles.com/chess-themes/pieces/$slug/150/$code.png",
            "https://www.chess.com/chess-themes/pieces/$slug/150/$code.png"
        )
        for (url in urls) {
            val bytes = downloadBytes(url) ?: continue
            val decoded = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
            if (decoded != null) {
                // A clear issued while this download was in flight must not resurrect the file.
                if (clearEpoch.get() == expectedEpoch) {
                    runCatching {
                        dir.mkdirs()
                        val tmp = File(dir, "$code.png.tmp")
                        tmp.writeBytes(bytes)
                        if (file.exists()) file.delete()
                        tmp.renameTo(file)
                    }
                }
                return decoded
            }
        }
        return null
    }

    private fun decodeSafe(file: File): ImageBitmap? = runCatching {
        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
    }.getOrNull()

    private fun downloadBytes(url: String): ByteArray? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) ACASMobile/2.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            if (bytes.size < 256) null else bytes
        }
    }.getOrNull()
}

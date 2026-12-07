package com.example.chess

import com.example.net.SharedHttpClients
import com.example.net.readUtf8Limited
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Lichess returns cached evaluations, not live engine searches. A miss is normal. */
class LichessCloudEvalClient(
    private val client: OkHttpClient = SharedHttpClients.base.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val ENDPOINT = "https://lichess.org/api/cloud-eval"
        private const val MAX_RESPONSE_BYTES = 512L * 1024 // 512 KB
        private val WS_REGEX = Regex("\\s+")

        // Lichess may encode even standard castling as king-to-rook (e1h1/e1a1).
        private fun normalizeMoves(start: ChessPosition, raw: String): String {
            var pos = start
            val normalized = mutableListOf<String>()
            for (token in raw.trim().split(WS_REGEX).take(8)) {
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                val move = legal.firstOrNull { it.uci.equals(token, ignoreCase = true) }
                    ?: legal.firstOrNull { move ->
                        move.isCastle && token.equals(
                            "${move.from.algebraic}${('a' + (move.castleRookFromFile ?: if (move.to.file == 6) 7 else 0))}${move.from.rank + 1}",
                            ignoreCase = true
                        )
                    } ?: break
                normalized.add(move.uci)
                pos = ChessBoardEngine.applyMoveUnchecked(pos, move)
            }
            return normalized.joinToString(" ")
        }

        internal fun parse(raw: String, pos: ChessPosition): UciStreamSnapshot? {
            return try {
                val obj = JSONObject(raw)
                val responseFen = obj.getString("fen").trim().split(WS_REGEX).take(4)
                val expectedFen = pos.toFen().trim().split(WS_REGEX).take(4)
                if (responseFen.size < 4 || responseFen != expectedFen) return null
                val depth = obj.getInt("depth").coerceIn(1, 255)
                val nodes = obj.optLong("knodes", 0L).coerceIn(0L, Long.MAX_VALUE / 1000L) * 1000L
                val pvs = obj.getJSONArray("pvs")
                val lines = buildList {
                    for (i in 0 until minOf(pvs.length(), 5)) {
                        val pv = pvs.getJSONObject(i)
                        val scoreType = when {
                            pv.has("mate") -> "mate"
                            pv.has("cp") -> "cp"
                            else -> continue
                        }
                        // Lichess reports White's perspective; UCI parser expects side to move.
                        val whiteScore = pv.getInt(scoreType).coerceIn(-30000, 30000)
                        val uciScore = if (pos.sideToMove == PieceColor.WHITE) whiteScore else -whiteScore
                        val moves = normalizeMoves(pos, pv.getString("moves"))
                        if (moves.isEmpty()) continue
                        val line = "info depth $depth multipv ${i + 1} score $scoreType $uciScore nodes $nodes pv $moves"
                        val parsed = PersistentUciWsClient.parseUciInfoLine(line, pos, "Lichess cloud cache")
                        if (parsed != null) add(parsed.pvLine)
                    }
                }
                if (lines.isEmpty()) null else UciStreamSnapshot(depth, nodes, lines, true)
            } catch (_: Exception) {
                null
            }
        }
    }

    private data class CacheEntry(val atNanos: Long, val result: UciStreamSnapshot?)
    private val cacheLock = Any()
    private val recent = LinkedHashMap<String, CacheEntry>()
    private var lastRequestNanos = 0L
    private var backoffUntilNanos = 0L

    suspend fun lookup(pos: ChessPosition, multiPv: Int): UciStreamSnapshot? = withContext(Dispatchers.IO) {
        // Variant formats and Chess960 castling require variant-specific FEN/UCI handling.
        if (pos.variant != ChessVariant.STANDARD) return@withContext null
        val count = multiPv.coerceIn(1, 5)
        val key = "${pos.toFen()}|$count"
        val now = System.nanoTime()
        synchronized(cacheLock) {
            val cached = recent[key]
            if (cached != null && now - cached.atNanos < TimeUnit.MINUTES.toNanos(2)) {
                return@withContext cached.result
            }
            // The upstream API is for occasional requests, not a stream of positions.
            if (now < backoffUntilNanos || (lastRequestNanos != 0L &&
                    now - lastRequestNanos < TimeUnit.SECONDS.toNanos(5))) return@withContext null
            lastRequestNanos = now
        }
        val url = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("fen", pos.toFen())
            .addQueryParameter("multiPv", count.toString())
            .build()
        val request = Request.Builder().url(url).header("User-Agent", "AcasMobile/1.0 (Android)").build()
        try {
            client.newCall(request).execute().use { response ->
                val result = if (!response.isSuccessful) null else response.body?.readUtf8Limited(MAX_RESPONSE_BYTES)?.let { parse(it, pos) }
                synchronized(cacheLock) {
                    if (response.code == 429) backoffUntilNanos = System.nanoTime() + TimeUnit.MINUTES.toNanos(1)
                    recent[key] = CacheEntry(System.nanoTime(), result)
                    if (recent.size > 64) recent.remove(recent.keys.first())
                }
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        }
    }
}

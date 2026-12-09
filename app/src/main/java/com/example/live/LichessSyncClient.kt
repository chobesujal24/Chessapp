package com.example.live

import com.example.chess.PgnParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.net.SharedHttpClients
import com.example.net.readUtf8Limited
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class LichessPerfFilter(val id: String, val label: String, val apiParam: String?) {
    ALL("all", "All", null),
    BULLET("bullet", "Bullet", "bullet"),
    BLITZ("blitz", "Blitz", "blitz"),
    RAPID("rapid", "Rapid", "rapid"),
    CLASSICAL("classical", "Classical", "classical")
}

/**
 * Official Lichess public game export client (no API key or login needed for public games).
 * Streams NDJSON with embedded PGN (`pgnInJson=true`) and opening metadata.
 */
class LichessSyncClient(
    private val httpClient: OkHttpClient = SharedHttpClients.base.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        // Bounds the whole NDJSON stream: readTimeout alone resets on every trickled chunk.
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val USER_AGENT = "AcasMobile/1.0 (Android; Lichess Game Review Sync)"
        private const val MAX_RESPONSE_BYTES = 16L * 1024 * 1024 // 16 MB
        private val USERNAME_REGEX = Regex("^[A-Za-z0-9_-]{2,30}$")

        fun isValidUsername(username: String): Boolean = USERNAME_REGEX.matches(username.trim())

        internal fun buildExportUrl(
            username: String,
            maxGames: Int = 25,
            perfFilter: LichessPerfFilter = LichessPerfFilter.ALL
        ): String {
            val clean = username.trim()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val clampedMax = maxGames.coerceIn(1, 50)
            val perfPart = perfFilter.apiParam?.let { "&perfType=$it" }.orEmpty()
            return "https://lichess.org/api/games/user/$encoded" +
                "?max=$clampedMax&pgnInJson=true&opening=true&clocks=false&evals=false&ongoing=false$perfPart"
        }

        internal fun parseNdjsonGames(ndjsonBody: String): List<ChessComGameSummary> {
            if (ndjsonBody.isBlank()) return emptyList()
            val games = mutableListOf<ChessComGameSummary>()
            ndjsonBody.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || !line.startsWith("{")) return@forEach
                val obj = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
                val variant = obj.optString("variant", "standard").lowercase()
                if (variant != "standard" && variant != "chess960") return@forEach
                val pgn = obj.optString("pgn", "").trim()
                if (pgn.isBlank()) return@forEach

                val id = obj.optString("id", "")
                val url = if (id.isNotBlank()) "https://lichess.org/$id" else ""
                val players = obj.optJSONObject("players")
                val whiteObj = players?.optJSONObject("white")
                val blackObj = players?.optJSONObject("black")
                val whiteName = whiteObj?.optJSONObject("user")?.optString("name")
                    ?.takeIf { it.isNotBlank() }
                    ?: whiteObj?.optInt("aiLevel")?.takeIf { it > 0 }?.let { "Stockfish AI Lv.$it" }
                    ?: "White"
                val blackName = blackObj?.optJSONObject("user")?.optString("name")
                    ?.takeIf { it.isNotBlank() }
                    ?: blackObj?.optInt("aiLevel")?.takeIf { it > 0 }?.let { "Stockfish AI Lv.$it" }
                    ?: "Black"
                val whiteRating = whiteObj?.optInt("rating", 0) ?: 0
                val blackRating = blackObj?.optInt("rating", 0) ?: 0

                val winner = obj.optString("winner", "")
                val status = obj.optString("status", "")
                val whiteResult = when (winner) {
                    "white" -> "win"
                    "black" -> if (status == "outoftime") "timeout" else if (status == "mate") "checkmated" else "resigned"
                    else -> "draw"
                }
                val blackResult = when (winner) {
                    "black" -> "win"
                    "white" -> if (status == "outoftime") "timeout" else if (status == "mate") "checkmated" else "resigned"
                    else -> "draw"
                }

                val clockObj = obj.optJSONObject("clock")
                val tcRaw = if (clockObj != null) {
                    "${clockObj.optInt("initial", 0)}+${clockObj.optInt("increment", 0)}"
                } else ""
                val tcDisplay = if (tcRaw.isNotBlank()) PgnParser.formatTimeControl(tcRaw) else ""

                val lastMoveAtMs = obj.optLong("lastMoveAt", obj.optLong("createdAt", 0L))
                val openingObj = obj.optJSONObject("opening")
                val openingName = openingObj?.optString("name", "").orEmpty()
                val speed = obj.optString("speed", obj.optString("perf", "rapid"))

                games.add(
                    ChessComGameSummary(
                        url = url,
                        pgn = pgn,
                        timeClass = speed,
                        timeControlDisplay = tcDisplay,
                        endTimeEpochSec = lastMoveAtMs / 1000L,
                        rated = obj.optBoolean("rated", false),
                        rules = if (variant == "chess960") "chess960" else "chess",
                        whiteUsername = whiteName,
                        whiteRating = whiteRating,
                        whiteResult = whiteResult,
                        blackUsername = blackName,
                        blackRating = blackRating,
                        blackResult = blackResult,
                        site = "Lichess",
                        openingName = openingName
                    )
                )
            }
            return games.sortedByDescending { it.endTimeEpochSec }
        }
    }

    suspend fun fetchRecentGames(
        rawUsername: String,
        maxGames: Int = 25,
        perfFilter: LichessPerfFilter = LichessPerfFilter.ALL
    ): Result<List<ChessComGameSummary>> = withContext(Dispatchers.IO) {
        val username = rawUsername.trim()
        if (!isValidUsername(username)) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a valid Lichess username (2–30 letters, numbers, _ or -).")
            )
        }
        try {
            val request = Request.Builder()
                .url(buildExportUrl(username, maxGames, perfFilter))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/x-ndjson")
                .get()
                .build()

            httpClient.newCall(request).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val body = resp.body?.readUtf8Limited(MAX_RESPONSE_BYTES).orEmpty()
                        Result.success(parseNdjsonGames(body))
                    }
                    404 -> Result.failure(IOException("Lichess user \"$username\" was not found."))
                    429 -> Result.failure(IOException("Lichess rate limit reached. Wait a moment and retry."))
                    else -> Result.failure(IOException("Lichess returned HTTP ${resp.code}."))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

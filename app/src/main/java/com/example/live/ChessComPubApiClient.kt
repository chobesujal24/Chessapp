package com.example.live

import com.example.chess.PgnParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

data class ChessComGameSummary(
    val url: String,
    val pgn: String,
    val timeClass: String,
    val timeControlDisplay: String,
    val endTimeEpochSec: Long,
    val rated: Boolean,
    val rules: String,
    val whiteUsername: String,
    val whiteRating: Int,
    val whiteResult: String,
    val blackUsername: String,
    val blackRating: Int,
    val blackResult: String,
    val whiteAccuracy: Double? = null,
    val blackAccuracy: Double? = null,
    val site: String = "Chess.com",
    val openingName: String = ""
) {
    val resultScore: String
        get() = when {
            whiteResult == "win" -> "1-0"
            blackResult == "win" -> "0-1"
            else -> "1/2-1/2"
        }

    fun outcomeFor(username: String): String {
        val isWhite = whiteUsername.equals(username, ignoreCase = true)
        val res = if (isWhite) whiteResult else blackResult
        return when (res) {
            "win" -> "Win"
            "checkmated", "timeout", "resigned", "lose", "abandoned" -> "Loss"
            else -> "Draw"
        }
    }
}

/**
 * Official Chess.com Published-Data API (PubAPI) client.
 * Requires no API key or OAuth; sends a compliant User-Agent header per Chess.com PubAPI policy.
 */
class ChessComPubApiClient(
    private val httpClient: OkHttpClient = SharedHttpClients.base.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        // Bounds the whole call: readTimeout alone resets on every trickled byte.
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val USER_AGENT = "AcasMobile/1.0 (Android; Chess.com Game Review Sync)"
        private const val MAX_RESPONSE_BYTES = 16L * 1024 * 1024 // 16 MB
        private val USERNAME_LOWER_REGEX = Regex("^[a-z0-9_-]{2,32}$")
        internal fun isArchiveUrlForUser(url: String, username: String): Boolean {
            if (!username.matches(USERNAME_LOWER_REGEX)) return false
            return url.matches(Regex("^https://api[.]chess[.]com/pub/player/${Regex.escape(username)}/games/[0-9]{4}/(0[1-9]|1[0-2])$", RegexOption.IGNORE_CASE))
        }
    }

    suspend fun fetchRecentGames(
        rawUsername: String,
        maxGames: Int = 30
    ): Result<List<ChessComGameSummary>> = withContext(Dispatchers.IO) {
        val username = rawUsername.trim().lowercase()
        if (username.isEmpty() || !username.matches(Regex("^[a-z0-9_-]{2,32}$"))) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a valid Chess.com username (letters, numbers, _ or -).")
            )
        }

        try {
            val encodedUser = URLEncoder.encode(username, "UTF-8")
            val archivesUrl = "https://api.chess.com/pub/player/$encodedUser/games/archives"
            val archivesBody = executeGet(archivesUrl, username)
            val archivesArr = JSONObject(archivesBody).optJSONArray("archives")
                ?: throw IOException("Chess.com returned an invalid archives response.")

            if (archivesArr.length() == 0) {
                return@withContext Result.success(emptyList())
            }

            // Pull from the most recent 2 monthly archives (newest first)
            val collected = mutableListOf<ChessComGameSummary>()
            val startIdx = (archivesArr.length() - 1)
            val endIdx = (archivesArr.length() - 2).coerceAtLeast(0)

            for (i in startIdx downTo endIdx) {
                val monthUrl = archivesArr.optString(i)
                currentCoroutineContext().ensureActive()
                if (!isArchiveUrlForUser(monthUrl, username)) throw IOException("Chess.com returned an invalid archive address.")
                // Do not turn a rate limit or network failure into a misleading empty list.
                val monthBody = executeGet(monthUrl, username)
                val gamesArr = JSONObject(monthBody).optJSONArray("games")
                    ?: throw IOException("Chess.com returned an invalid games response.")

                for (g in gamesArr.length() - 1 downTo 0) {
                    val obj = gamesArr.optJSONObject(g) ?: continue
                    val pgn = obj.optString("pgn", "")
                    if (pgn.isBlank()) continue
                    val rules = obj.optString("rules", "chess")
                    if (rules != "chess" && rules != "chess960") continue

                    val whiteObj = obj.optJSONObject("white")
                    val blackObj = obj.optJSONObject("black")
                    val accObj = obj.optJSONObject("accuracies")

                    collected.add(
                        ChessComGameSummary(
                            url = obj.optString("url", ""),
                            pgn = pgn,
                            timeClass = obj.optString("time_class", "rapid"),
                            timeControlDisplay = PgnParser.formatTimeControl(obj.optString("time_control", "")),
                            endTimeEpochSec = obj.optLong("end_time", 0L),
                            rated = obj.optBoolean("rated", true),
                            rules = rules,
                            whiteUsername = whiteObj?.optString("username", "White") ?: "White",
                            whiteRating = whiteObj?.optInt("rating", 0) ?: 0,
                            whiteResult = whiteObj?.optString("result", "") ?: "",
                            blackUsername = blackObj?.optString("username", "Black") ?: "Black",
                            blackRating = blackObj?.optInt("rating", 0) ?: 0,
                            blackResult = blackObj?.optString("result", "") ?: "",
                            whiteAccuracy = accObj?.takeIf { it.has("white") }?.optDouble("white"),
                            blackAccuracy = accObj?.takeIf { it.has("black") }?.optDouble("black")
                        )
                    )
                    if (collected.size >= maxGames) break
                }
                if (collected.size >= maxGames) break
            }

            Result.success(collected.sortedByDescending { it.endTimeEpochSec })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executeGet(url: String, username: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        httpClient.newCall(request).execute().use { resp ->
            when (resp.code) {
                200 -> return resp.body?.readUtf8Limited(MAX_RESPONSE_BYTES) ?: throw IOException("Empty response from Chess.com.")
                404 -> throw IOException("Chess.com user \"$username\" was not found.")
                410 -> throw IOException("Chess.com archive unavailable for \"$username\".")
                429 -> throw IOException("Chess.com rate limit reached. Wait a few seconds and retry.")
                else -> throw IOException("Chess.com returned HTTP ${resp.code}.")
            }
        }
    }
}

package com.example.chess

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.net.SharedHttpClients
import com.example.net.readUtf8Limited
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Fetches live daily & training tactical puzzles from Lichess and Chess.com Public APIs
 * with zero login or API key requirements, backed by a curated, engine-verified offline pack.
 */
class TacticalPuzzleClient(
    private val httpClient: OkHttpClient = SharedHttpClients.base.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        // Small bounded payloads; a trickling server must not keep the call alive forever.
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val USER_AGENT = "AcasMobile/1.0 (Android; Tactical Puzzle Trainer)"
        private const val MAX_RESPONSE_BYTES = 2L * 1024 * 1024 // 2 MB
        private val UCI_SOLUTION_REGEX = Regex("[a-h][1-8][a-h][1-8][qrbn]?")
        private val PGN_HEADER_STRIP_REGEX = Regex("""\[[A-Za-z0-9_]+\s+"[^"]*"\]""")
        private val CAMEL_SPLIT_REGEX = Regex("([a-z])([A-Z])")
        private const val LICHESS_DAILY_URL = "https://lichess.org/api/puzzle/daily"
        private const val CHESSCOM_DAILY_URL = "https://api.chess.com/pub/puzzle"
        private const val CHESSCOM_RANDOM_URL = "https://api.chess.com/pub/puzzle/random"

        fun todayDateKey(): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date())
        }

        /**
         * 12 classic, legally verified multi-move tactical puzzles across Club, Tactician, and Master tiers.
         * Covers White & Black perspectives, back-rank mates, smothered mates, forks, skewers,
         * discovered attacks, Opera mate, Boden's mate, Anastasia's mate, and promotions.
         */
        val offlinePuzzlePack: List<TacticalPuzzle> = listOf(
            TacticalPuzzle(
                id = "offline_back_rank_knockout",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Back-Rank Queen Sacrifice",
                rating = 1050,
                themes = listOf("Back Rank", "Mate in 2", "Sacrifice"),
                preSetupFen = "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
                solutionUci = listOf("e2e8", "d8e8", "e1e8")
            ),
            TacticalPuzzle(
                id = "offline_royal_knight_fork",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Royal Triple Knight Fork",
                rating = 1150,
                themes = listOf("Fork", "Knight Tactic", "Win Queen"),
                preSetupFen = "r3k3/ppp2ppp/8/1N1q4/8/8/PPP2PPP/R3K2R w KQq - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "r3k3/ppp2ppp/8/1N1q4/8/8/PPP2PPP/R3K2R w KQq - 0 1",
                solutionUci = listOf("b5c7", "e8d7", "c7d5")
            ),
            TacticalPuzzle(
                id = "offline_opera_mate",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Morphy's Opera Checkmate",
                rating = 1250,
                themes = listOf("Opera Mate", "Queen Sacrifice", "Mate in 2"),
                preSetupFen = "4kb1r/p2n1ppp/4q3/4p1B1/4P3/1Q6/PPP2PPP/2KR4 w k - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "4kb1r/p2n1ppp/4q3/4p1B1/4P3/1Q6/PPP2PPP/2KR4 w k - 0 1",
                solutionUci = listOf("b3b8", "d7b8", "d1d8")
            ),
            TacticalPuzzle(
                id = "offline_rook_skewer",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Endgame File Skewer",
                rating = 1300,
                themes = listOf("Skewer", "Endgame", "Win Queen"),
                preSetupFen = "4q3/pp3ppp/4k3/8/8/8/PP3PPP/R5K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "4q3/pp3ppp/4k3/8/8/8/PP3PPP/R5K1 w - - 0 1",
                solutionUci = listOf("a1e1", "e6d7", "e1e8")
            ),
            TacticalPuzzle(
                id = "offline_smothered_white",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Philidor's Smothered Mate",
                rating = 1350,
                themes = listOf("Smothered Mate", "Queen Sacrifice", "Mate in 2"),
                preSetupFen = "r4r1k/6pp/7N/8/8/1Q6/5PPP/6K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "r4r1k/6pp/7N/8/8/1Q6/5PPP/6K1 w - - 0 1",
                solutionUci = listOf("b3g8", "f8g8", "h6f7")
            ),
            TacticalPuzzle(
                id = "offline_anastasia_mate",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Anastasia's Mating Net",
                rating = 1450,
                themes = listOf("Anastasia's Mate", "Queen Sacrifice", "Mate in 2"),
                preSetupFen = "5r1k/4N1pp/8/8/7Q/4R3/5PPP/6K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "5r1k/4N1pp/8/8/7Q/4R3/5PPP/6K1 w - - 0 1",
                solutionUci = listOf("h4h7", "h8h7", "e3h3")
            ),
            TacticalPuzzle(
                id = "offline_black_back_rank",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Back-Rank Deflection (Black)",
                rating = 1480,
                themes = listOf("Back Rank", "Deflection", "Mate in 2"),
                preSetupFen = "4r1k1/5ppp/8/8/8/4q3/5PPP/3R2K1 b - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "4r1k1/5ppp/8/8/8/4q3/5PPP/3R2K1 b - - 0 1",
                solutionUci = listOf("e3e1", "d1e1", "e8e1")
            ),
            TacticalPuzzle(
                id = "offline_boden_mate",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Boden's Crisscross Bishops",
                rating = 1550,
                themes = listOf("Boden's Mate", "Bishop Pair", "Mate in 2"),
                preSetupFen = "2kr3r/pp1n1ppp/2p5/8/Q4B2/8/PPP2PPP/2KR1B2 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "2kr3r/pp1n1ppp/2p5/8/Q4B2/8/PPP2PPP/2KR1B2 w - - 0 1",
                solutionUci = listOf("a4c6", "b7c6", "f1a6")
            ),
            TacticalPuzzle(
                id = "offline_black_smothered",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Counterattack Smothered Mate",
                rating = 1600,
                themes = listOf("Smothered Mate", "Sacrifice", "Mate in 2"),
                preSetupFen = "6k1/5ppp/8/8/8/7n/5qPP/R4R1K b - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "6k1/5ppp/8/8/8/7n/5qPP/R4R1K b - - 0 1",
                solutionUci = listOf("f2g1", "f1g1", "h3f2")
            ),
            TacticalPuzzle(
                id = "offline_discovered_queen",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Discovered Check Discovery",
                rating = 1650,
                themes = listOf("Discovered Attack", "Win Queen", "Tactics"),
                preSetupFen = "3q1rk1/5ppp/8/3B4/8/8/5PPP/3R2K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "3q1rk1/5ppp/8/3B4/8/8/5PPP/3R2K1 w - - 0 1",
                solutionUci = listOf("d5f7", "g8f7", "d1d8")
            ),
            TacticalPuzzle(
                id = "offline_promotion_deflection",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Promotion Back-Rank Finish",
                rating = 1750,
                themes = listOf("Promotion", "Deflection", "Mate in 2"),
                preSetupFen = "4r1k1/2P2ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "4r1k1/2P2ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
                solutionUci = listOf("d1d8", "e8d8", "c7d8q")
            ),
            TacticalPuzzle(
                id = "offline_underpromotion_mate",
                source = PuzzleSource.OFFLINE_PACK,
                dateKey = "offline",
                title = "Knight Underpromotion Mate",
                rating = 1950,
                themes = listOf("Underpromotion", "Smothered Mate", "Mate in 1"),
                preSetupFen = "6nb/5Ppk/6pp/8/8/8/5PPP/6K1 w - - 0 1",
                setupMoveUci = "",
                puzzleStartFen = "6nb/5Ppk/6pp/8/8/8/5PPP/6K1 w - - 0 1",
                solutionUci = listOf("f7f8n")
            )
        )
    }

    suspend fun fetchLichessDaily(): Result<TacticalPuzzle> = withContext(Dispatchers.IO) {
        try {
            val body = executeGet(LICHESS_DAILY_URL)
            val parsed = parseLichessDailyJson(body, todayDateKey())
                ?: return@withContext Result.failure(IOException("Could not parse Lichess daily puzzle."))
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchChessComDaily(): Result<TacticalPuzzle> = withContext(Dispatchers.IO) {
        try {
            val body = executeGet(CHESSCOM_DAILY_URL)
            val parsed = parseChessComJson(body, PuzzleSource.CHESSCOM_DAILY, todayDateKey())
                ?: return@withContext Result.failure(IOException("Could not parse Chess.com daily puzzle."))
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchChessComRandom(): Result<TacticalPuzzle> = withContext(Dispatchers.IO) {
        try {
            val body = executeGet(CHESSCOM_RANDOM_URL)
            val parsed = parseChessComJson(body, PuzzleSource.CHESSCOM_RANDOM, todayDateKey())
                ?: return@withContext Result.failure(IOException("Could not parse Chess.com random puzzle."))
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseLichessDailyJson(rawJson: String, dateKey: String): TacticalPuzzle? {
        val root = JSONObject(rawJson)
        val gameObj = root.optJSONObject("game") ?: return null
        val puzzleObj = root.optJSONObject("puzzle") ?: return null

        val puzzleId = puzzleObj.optString("id", "").ifBlank { "lichess_$dateKey" }
        val rating = puzzleObj.optInt("rating", 1500).coerceIn(600, 3000)
        val initialPly = puzzleObj.optInt("initialPly", -1)
        if (initialPly < 0) return null
        val solArr = puzzleObj.optJSONArray("solution") ?: return null
        val solutionUci = buildList {
            for (i in 0 until solArr.length()) {
                val mv = solArr.optString(i, "").trim().lowercase(Locale.US)
                if (!mv.matches(UCI_SOLUTION_REGEX)) return null
                add(mv)
            }
        }
        if (solutionUci.isEmpty()) return null

        val themes = mutableListOf<String>()
        puzzleObj.optJSONArray("themes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val rawTheme = arr.optString(i, "").trim()
                if (rawTheme.isNotEmpty()) themes.add(formatThemeLabel(rawTheme))
            }
        }

        val rawPgn = gameObj.optString("pgn", "").trim()
        if (rawPgn.isBlank()) return null
        val parsedGame = PgnParser.parsePgn(rawPgn, strict = true) ?: return null
        if (parsedGame.positions.isEmpty()) return null

        // initialPly is the zero-based index of the setup move in the game.
        val chosenIdx = initialPly + 1
        if (chosenIdx !in parsedGame.positions.indices) return null

        val puzzleStartPos = parsedGame.positions[chosenIdx]
        val preSetupPos = if (chosenIdx > 0) parsedGame.positions[chosenIdx - 1] else puzzleStartPos
        val setupMoveUci = if (chosenIdx > 0) parsedGame.plies.getOrNull(chosenIdx - 1)?.uci.orEmpty() else ""

        // Verify the entire solution sequence is legal from puzzleStartPos
        val verifiedSolution = verifySolutionLine(puzzleStartPos, solutionUci) ?: return null

        val gameId = gameObj.optString("id", "")
        val perfName = gameObj.optJSONObject("perf")?.optString("name", "")?.ifBlank { "Tactics" } ?: "Tactics"
        val primaryTheme = themes.firstOrNull { it != "Short" && it != "Long" && it != "Middlegame" && it != "Endgame" }
            ?: themes.firstOrNull()
            ?: perfName

        return TacticalPuzzle(
            id = "lichess_$puzzleId",
            source = PuzzleSource.LICHESS_DAILY,
            dateKey = dateKey,
            title = "Lichess Daily • $primaryTheme",
            rating = rating,
            themes = themes.take(4).ifEmpty { listOf("Daily Tactic") },
            preSetupFen = preSetupPos.toFen(),
            setupMoveUci = setupMoveUci,
            puzzleStartFen = puzzleStartPos.toFen(),
            solutionUci = verifiedSolution,
            sourceUrl = if (gameId.isNotBlank()) "https://lichess.org/training/$puzzleId" else "https://lichess.org/training/daily"
        )
    }

    internal fun parseChessComJson(rawJson: String, source: PuzzleSource, dateKey: String): TacticalPuzzle? {
        val root = JSONObject(rawJson)
        val fen = root.optString("fen", "").trim()
        val pgn = root.optString("pgn", "").trim()
        if (fen.isBlank() || pgn.isBlank()) return null

        val startPos = ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD)
        val title = root.optString("title", "").ifBlank {
            if (source == PuzzleSource.CHESSCOM_DAILY) "Chess.com Daily Puzzle" else "Chess.com Tactical Problem"
        }
        val url = root.optString("url", "")
        val publishTime = root.optLong("publish_time", System.currentTimeMillis() / 1000L)

        // Strip any PGN headers before tokenizing solution moves
        val moveTextOnly = PGN_HEADER_STRIP_REGEX.replace(pgn, " ")
        val tokens = PgnParser.tokenizeMoveText(moveTextOnly)
        val solutionUci = mutableListOf<String>()
        var cursor = startPos
        val resultTokens = setOf("1-0", "0-1", "1/2-1/2", "*")
        for ((index, tok) in tokens.withIndex()) {
            if (tok in resultTokens) {
                if (index != tokens.lastIndex) return null
                break
            }
            val resolved = PgnParser.resolveMoveToken(cursor, tok) ?: return null
            solutionUci.add(resolved.uci)
            cursor = ChessBoardEngine.applyMoveUnchecked(cursor, resolved)
        }
        if (solutionUci.isEmpty()) return null

        val inferredThemes = inferThemesFromTitleAndSolution(title, startPos, solutionUci)
        val estimatedRating = when {
            solutionUci.size >= 7 -> 1850
            solutionUci.size >= 5 -> 1650
            solutionUci.size >= 3 -> 1450
            else -> 1250
        }

        val idPrefix = if (source == PuzzleSource.CHESSCOM_DAILY) "chesscom_daily_$dateKey" else "chesscom_rand_$publishTime"
        return TacticalPuzzle(
            id = idPrefix,
            source = source,
            dateKey = dateKey,
            title = title,
            rating = estimatedRating,
            themes = inferredThemes,
            preSetupFen = startPos.toFen(),
            setupMoveUci = "",
            puzzleStartFen = startPos.toFen(),
            solutionUci = solutionUci,
            sourceUrl = url
        )
    }

    private fun verifySolutionLine(startPos: ChessPosition, solutionUci: List<String>): List<String>? {
        val verified = mutableListOf<String>()
        var pos = startPos
        for (uci in solutionUci) {
            val legal = ChessBoardEngine.generateLegalMoves(pos)
            val matched = legal.firstOrNull { it.uci.equals(uci, ignoreCase = true) } ?: return null
            verified.add(matched.uci)
            pos = ChessBoardEngine.applyMoveUnchecked(pos, matched)
        }
        return verified
    }

    private fun inferThemesFromTitleAndSolution(
        title: String,
        startPos: ChessPosition,
        solutionUci: List<String>
    ): List<String> {
        val themes = mutableListOf<String>()
        var pos = startPos
        for (uci in solutionUci) {
            val mv = ChessBoardEngine.generateLegalMoves(pos).firstOrNull { it.uci == uci } ?: break
            pos = ChessBoardEngine.applyMoveUnchecked(pos, mv)
        }
        val finalStatus = ChessBoardEngine.evaluateGameStatus(pos, emptyList())
        if (finalStatus.termination == GameTermination.CHECKMATE) {
            val mateMoves = ((solutionUci.size + 1) / 2).coerceAtLeast(1)
            themes.add("Mate in $mateMoves")
        }
        val lower = title.lowercase(Locale.US)
        when {
            "fork" in lower -> themes.add("Fork")
            "pin" in lower -> themes.add("Pin")
            "skewer" in lower -> themes.add("Skewer")
            "sacrifice" in lower || "sac" in lower -> themes.add("Sacrifice")
            "back rank" in lower -> themes.add("Back Rank")
            "smother" in lower -> themes.add("Smothered Mate")
            "discover" in lower -> themes.add("Discovered Attack")
            "endgame" in lower || "pawn" in lower -> themes.add("Endgame")
        }
        if (themes.isEmpty()) themes.add("Daily Tactic")
        return themes.distinct().take(3)
    }

    private fun formatThemeLabel(camelCase: String): String {
        val spaced = camelCase.replace(CAMEL_SPLIT_REGEX, "$1 $2")
            .replace("mateIn", "Mate in ")
            .replace("oneMove", "One Move")
        return spaced.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        httpClient.newCall(request).execute().use { resp ->
            when (resp.code) {
                200 -> return resp.body?.readUtf8Limited(MAX_RESPONSE_BYTES) ?: throw IOException("Empty response from puzzle server.")
                429 -> throw IOException("Puzzle server rate limit reached. Try again shortly.")
                else -> throw IOException("Puzzle server returned HTTP ${resp.code}.")
            }
        }
    }
}

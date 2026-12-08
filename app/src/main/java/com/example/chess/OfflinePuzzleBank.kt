package com.example.chess

import android.content.Context
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.random.Random

/**
 * Difficulty bands for the bundled offline tactical puzzle bank.
 * [ADAPTIVE] dynamically targets a band around the user's current tactical Elo.
 */
enum class OfflinePuzzleDifficulty(
    val id: String,
    val label: String,
    val minRating: Int,
    val maxRating: Int
) {
    ADAPTIVE("adaptive", "Adaptive", 0, 4000),
    BEGINNER("beginner", "<1100", 0, 1099),
    INTERMEDIATE("intermediate", "1100–1500", 1100, 1499),
    CLUB("club", "1500–1900", 1500, 1899),
    ADVANCED("advanced", "1900–2250", 1900, 2249),
    MASTER("master", "2250+", 2250, 4000)
}

/**
 * Tactical motif filters matching official Lichess CC0 puzzle theme tokens.
 */
enum class OfflinePuzzleTheme(
    val id: String,
    val label: String,
    val lichessTokens: Set<String>,
    val curatedKeywords: Set<String>
) {
    ALL("all", "All Motifs", emptySet(), emptySet()),
    MATE_IN_1("mateIn1", "Mate in 1", setOf("mateIn1"), setOf("mate in 1")),
    MATE_IN_2("mateIn2", "Mate in 2", setOf("mateIn2"), setOf("mate in 2")),
    MATE_IN_3("mateIn3", "Mate in 3+", setOf("mateIn3", "mateIn4", "mateIn5"), setOf("mate in 3", "mate in 4")),
    FORK("fork", "Fork", setOf("fork"), setOf("fork")),
    PIN("pin", "Pin", setOf("pin"), setOf("pin")),
    SKEWER("skewer", "Skewer", setOf("skewer"), setOf("skewer")),
    SACRIFICE("sacrifice", "Sacrifice", setOf("sacrifice"), setOf("sacrifice")),
    DISCOVERED("discoveredAttack", "Discovered", setOf("discoveredAttack", "doubleCheck"), setOf("discovered", "double check")),
    BACK_RANK("backRankMate", "Back Rank", setOf("backRankMate"), setOf("back rank")),
    DEFLECTION("deflection", "Deflection", setOf("deflection", "attraction", "clearance"), setOf("deflection", "attraction", "decoy")),
    PROMOTION("promotion", "Promotion", setOf("promotion", "advancedPawn"), setOf("promotion")),
    ENDGAME("endgame", "Endgame", setOf("endgame"), setOf("endgame")),
    OPENING("opening", "Opening", setOf("opening"), setOf("opening")),
    DEFENSIVE("defensiveMove", "Defense", setOf("defensiveMove"), setOf("defense")),
    QUIET_MOVE("quietMove", "Quiet Move", setOf("quietMove", "zugzwang"), setOf("quiet")),
    MASTER_GAMES("master", "Master", setOf("master", "masterVsMaster", "superGM"), setOf("master"))
}

/**
 * High-capacity offline tactical puzzle bank powered by 17,444 Stockfish-verified, high-popularity
 * CC0-1.0 Lichess puzzles (`assets/puzzles/offline_puzzles.tsv.bin`, Elo 600–2799) combined with
 * the 12 classic curated entries in [TacticalPuzzleClient.offlinePuzzlePack].
 *
 * Kept compact in memory as flat rows sorted ascending by rating for fast binary-search windowing.
 * Every selected puzzle is validated against [ChessBoardEngine] legal move generation before display.
 */
object OfflinePuzzleBank {

    /**
     * Stored with a `.bin` suffix (rather than `.gz`) because Android's native `AssetManager`
     * strips/auto-inflates `.gz` asset filenames, causing `FileNotFoundException` or `Not in GZIP format`.
     */
    internal const val BUNDLED_ASSET_PATH = "puzzles/offline_puzzles.tsv.bin"
    @Volatile internal var lastLoadError: String? = null
        private set

    internal data class CompactEntry(
        val id: String,
        val rating: Int,
        val preSetupFen: String,
        val movesSpace: String,
        val themesSpace: String
    ) {
        fun matchesTheme(theme: OfflinePuzzleTheme): Boolean {
            if (theme == OfflinePuzzleTheme.ALL) return true
            if (themesSpace.isEmpty()) return false
            return theme.lichessTokens.any { token -> containsWord(themesSpace, token) }
        }
    }

    private val loadLock = Any()
    @Volatile private var loaded = false
    @Volatile private var entries: List<CompactEntry> = emptyList()

    private val CAMEL_SPLIT_REGEX = Regex("([a-z])([A-Z])")
    private val GENERIC_THEMES = setOf(
        "short", "long", "veryLong", "oneMove", "advantage", "crushing",
        "middlegame", "endgame", "opening", "master", "masterVsMaster", "superGM", "equality"
    )

    val isLoaded: Boolean
        get() = loaded

    val bundledCount: Int
        get() = entries.size

    val totalAvailableCount: Int
        get() = entries.size + TacticalPuzzleClient.offlinePuzzlePack.size

    /** Loads the compressed offline puzzle asset once on a background thread. */
    fun ensureLoaded(context: Context): Boolean {
        if (loaded) return true
        return synchronized(loadLock) {
            if (loaded) return@synchronized true
            val appCtx = context.applicationContext ?: context
            runCatching {
                appCtx.assets.open(BUNDLED_ASSET_PATH).use { raw ->
                    loadFromGzipStreamLocked(raw)
                }
            }.onFailure { err ->
                lastLoadError = "${err.javaClass.simpleName}: ${err.message}"
                runCatching { android.util.Log.w("OfflinePuzzleBank", "Failed loading $BUNDLED_ASSET_PATH", err) }
            }.getOrDefault(false)
        }
    }

    internal fun loadFromGzipStream(stream: InputStream): Boolean = synchronized(loadLock) {
        loadFromGzipStreamLocked(stream)
    }

    private fun openPossiblyGzipped(stream: InputStream): InputStream {
        val pb = PushbackInputStream(stream.buffered(), 2)
        val header = ByteArray(2)
        val read = pb.read(header)
        if (read > 0) pb.unread(header, 0, read)
        val isGzip = read == 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte()
        return if (isGzip) GZIPInputStream(pb) else pb
    }

    private fun loadFromGzipStreamLocked(stream: InputStream): Boolean {
        val list = ArrayList<CompactEntry>(18_000)
        openPossiblyGzipped(stream).use { decoded ->
            BufferedReader(InputStreamReader(decoded, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val tab1 = line.indexOf('\t')
                    if (tab1 <= 0) continue
                    val tab2 = line.indexOf('\t', tab1 + 1)
                    if (tab2 <= tab1) continue
                    val tab3 = line.indexOf('\t', tab2 + 1)
                    if (tab3 <= tab2) continue
                    val tab4 = line.indexOf('\t', tab3 + 1)
                    if (tab4 <= tab3) continue
                    val id = line.substring(0, tab1).trim()
                    val rating = line.substring(tab1 + 1, tab2).trim().toIntOrNull() ?: continue
                    val fen = line.substring(tab2 + 1, tab3).trim()
                    val moves = line.substring(tab3 + 1, tab4).trim()
                    val themes = line.substring(tab4 + 1).trim()
                    if (id.isNotEmpty() && fen.isNotEmpty() && moves.isNotEmpty()) {
                        list.add(CompactEntry("offline_li_$id", rating, fen, moves, themes))
                    }
                }
            }
        }
        if (list.isEmpty()) return false
        // File is pre-sorted ascending by rating; verify invariant in O(N) and sort only if needed.
        var sorted = true
        for (i in 1 until list.size) {
            if (list[i].rating < list[i - 1].rating) {
                sorted = false
                break
            }
        }
        if (!sorted) list.sortBy { it.rating }
        entries = list
        loaded = true
        return true
    }

    /** Counts how many offline puzzles match the selected [difficulty] and [theme]. */
    fun countMatching(
        difficulty: OfflinePuzzleDifficulty,
        theme: OfflinePuzzleTheme
    ): Int {
        val bank = entries
        if (bank.isEmpty()) {
            return matchingCurated(difficulty, theme).size
        }
        val (lo, hi) = ratingSlice(bank, difficulty.minRating, difficulty.maxRating)
        if (theme == OfflinePuzzleTheme.ALL) return (hi - lo).coerceAtLeast(0) + matchingCurated(difficulty, theme).size
        var count = 0
        for (i in lo until hi) {
            if (bank[i].matchesTheme(theme)) count++
        }
        return count + matchingCurated(difficulty, theme).size
    }

    /**
     * Selects the next high-quality unsolved offline puzzle honoring [difficulty], [theme],
     * [solvedIds], and [recentIds]. In [OfflinePuzzleDifficulty.ADAPTIVE] mode, starts within
     * `±125` Elo of [userRating] and widens gracefully (`±250`, `±450`, full range) so training
     * never runs dry.
     */
    fun pickNextPuzzle(
        userRating: Int,
        difficulty: OfflinePuzzleDifficulty = OfflinePuzzleDifficulty.ADAPTIVE,
        theme: OfflinePuzzleTheme = OfflinePuzzleTheme.ALL,
        solvedIds: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        random: Random = Random.Default
    ): TacticalPuzzle {
        val bank = entries
        if (bank.isNotEmpty()) {
            val ratingWindows: List<Pair<Int, Int>> = when (difficulty) {
                OfflinePuzzleDifficulty.ADAPTIVE -> {
                    val target = userRating.coerceIn(650, 2650)
                    listOf(
                        (target - 125) to (target + 125),
                        (target - 260) to (target + 260),
                        (target - 480) to (target + 480),
                        0 to 4000
                    )
                }
                else -> listOf(
                    difficulty.minRating to difficulty.maxRating,
                    0 to 4000
                )
            }

            // Pass 1: exact theme, strictly unsolved & not recently shown.
            for ((minR, maxR) in ratingWindows) {
                pickFromRange(bank, minR, maxR, theme, solvedIds, recentIds, random)?.let { return it }
            }
            // Pass 2: exact theme, allow recently shown (still unsolved).
            for ((minR, maxR) in ratingWindows) {
                pickFromRange(bank, minR, maxR, theme, solvedIds, emptySet(), random)?.let { return it }
            }
            // Pass 3: exact theme in target band even if all solved (still skip immediate recents).
            pickFromRange(bank, difficulty.minRating, difficulty.maxRating, theme, emptySet(), recentIds, random)
                ?.let { return it }
            // Pass 4: any matching puzzle in entire bank.
            pickFromRange(bank, 0, 4000, OfflinePuzzleTheme.ALL, solvedIds, recentIds, random)?.let { return it }
            pickFromRange(bank, 0, 4000, OfflinePuzzleTheme.ALL, emptySet(), emptySet(), random)?.let { return it }
        }

        // Fallback to the 12 built-in classic curated tactics.
        val curated = matchingCurated(difficulty, theme).ifEmpty { TacticalPuzzleClient.offlinePuzzlePack }
        val fresh = curated.filter { it.id !in solvedIds && it.id !in recentIds }
            .ifEmpty { curated.filter { it.id !in solvedIds } }
            .ifEmpty { curated.filter { it.id !in recentIds } }
            .ifEmpty { curated }
        return fresh[random.nextInt(fresh.size)]
    }

    internal fun snapshotEntries(): List<CompactEntry> = entries

    internal fun materialize(entry: CompactEntry): TacticalPuzzle? {
        val allMoves = entry.movesSpace.split(' ').filter { it.isNotEmpty() }
        if (allMoves.size < 2 || allMoves.size % 2 != 0) return null

        val prePos = runCatching {
            ChessBoardEngine.fromFen(entry.preSetupFen, ChessVariant.STANDARD)
        }.getOrNull() ?: return null

        val setupUci = allMoves[0]
        val setupMove = ChessBoardEngine.generateLegalMoves(prePos)
            .firstOrNull { it.uci.equals(setupUci, ignoreCase = true) }
            ?: return null
        val startPos = ChessBoardEngine.applyMoveUnchecked(prePos, setupMove)

        val rawSolution = allMoves.subList(1, allMoves.size)
        val verifiedSolution = ArrayList<String>(rawSolution.size)
        var cursor = startPos
        for (uci in rawSolution) {
            val matched = ChessBoardEngine.generateLegalMoves(cursor)
                .firstOrNull { it.uci.equals(uci, ignoreCase = true) }
                ?: return null
            verifiedSolution.add(matched.uci)
            cursor = ChessBoardEngine.applyMoveUnchecked(cursor, matched)
        }

        val rawTokens = entry.themesSpace.split(' ').filter { it.isNotEmpty() }
        val displayThemes = buildDisplayThemes(rawTokens, verifiedSolution.size, cursor)
        val title = buildTacticalTitle(rawTokens, displayThemes)
        val lichessId = entry.id.removePrefix("offline_li_")

        return TacticalPuzzle(
            id = entry.id,
            source = PuzzleSource.OFFLINE_PACK,
            dateKey = "offline",
            title = title,
            rating = entry.rating,
            themes = displayThemes,
            preSetupFen = prePos.toFen(),
            setupMoveUci = setupMove.uci,
            puzzleStartFen = startPos.toFen(),
            solutionUci = verifiedSolution,
            sourceUrl = "https://lichess.org/training/$lichessId"
        )
    }

    private fun pickFromRange(
        bank: List<CompactEntry>,
        minRating: Int,
        maxRating: Int,
        theme: OfflinePuzzleTheme,
        solvedIds: Set<String>,
        recentIds: Set<String>,
        random: Random
    ): TacticalPuzzle? {
        val (lo, hi) = ratingSlice(bank, minRating, maxRating)
        val span = hi - lo
        if (span <= 0) return null

        // Fast reservoir / random-probe sampling avoids copying thousands of indices in the common case.
        val probeAttempts = minOf(span * 2, 48)
        for (attempt in 0 until probeAttempts) {
            val idx = lo + random.nextInt(span)
            val entry = bank[idx]
            if (entry.id in solvedIds || entry.id in recentIds) continue
            if (!entry.matchesTheme(theme)) continue
            val puzzle = materialize(entry)
            if (puzzle != null) return puzzle
        }

        // Deterministic scan from a random offset guarantees finding even sparse motifs cleanly.
        val startOffset = random.nextInt(span)
        for (step in 0 until span) {
            val idx = lo + ((startOffset + step) % span)
            val entry = bank[idx]
            if (entry.id in solvedIds || entry.id in recentIds) continue
            if (!entry.matchesTheme(theme)) continue
            val puzzle = materialize(entry)
            if (puzzle != null) return puzzle
        }
        return null
    }

    private fun ratingSlice(bank: List<CompactEntry>, minRating: Int, maxRating: Int): Pair<Int, Int> {
        val lo = lowerBound(bank, minRating)
        val hi = upperBound(bank, maxRating)
        return lo to hi
    }

    private fun lowerBound(bank: List<CompactEntry>, target: Int): Int {
        var l = 0
        var r = bank.size
        while (l < r) {
            val mid = (l + r) ushr 1
            if (bank[mid].rating < target) l = mid + 1 else r = mid
        }
        return l
    }

    private fun upperBound(bank: List<CompactEntry>, target: Int): Int {
        var l = 0
        var r = bank.size
        while (l < r) {
            val mid = (l + r) ushr 1
            if (bank[mid].rating <= target) l = mid + 1 else r = mid
        }
        return l
    }

    private fun matchingCurated(
        difficulty: OfflinePuzzleDifficulty,
        theme: OfflinePuzzleTheme
    ): List<TacticalPuzzle> = TacticalPuzzleClient.offlinePuzzlePack.filter { p ->
        val ratingOk = difficulty == OfflinePuzzleDifficulty.ADAPTIVE ||
            p.rating in difficulty.minRating..difficulty.maxRating
        val themeOk = theme == OfflinePuzzleTheme.ALL ||
            p.themes.any { t ->
                val low = t.lowercase(Locale.US)
                theme.curatedKeywords.any { kw -> kw in low }
            }
        ratingOk && themeOk
    }

    private fun containsWord(haystack: String, word: String): Boolean {
        var idx = haystack.indexOf(word)
        while (idx >= 0) {
            val startOk = idx == 0 || haystack[idx - 1] == ' '
            val endPos = idx + word.length
            val endOk = endPos == haystack.length || haystack[endPos] == ' '
            if (startOk && endOk) return true
            idx = haystack.indexOf(word, idx + 1)
        }
        return false
    }

    private fun buildDisplayThemes(
        rawTokens: List<String>,
        solutionLength: Int,
        finalPos: ChessPosition
    ): List<String> {
        val prioritized = rawTokens
            .filterNot { it in setOf("short", "long", "veryLong", "oneMove", "mate") }
            .sortedBy { if (it in GENERIC_THEMES) 1 else 0 }
            .map { formatThemeToken(it) }
            .distinct()
            .take(3)
            .toMutableList()

        if (prioritized.none { it.startsWith("Mate in") } &&
            rawTokens.any { it == "mate" } &&
            ChessBoardEngine.evaluateGameStatus(finalPos, emptyList()).termination == GameTermination.CHECKMATE
        ) {
            val mateMoves = ((solutionLength + 1) / 2).coerceAtLeast(1)
            prioritized.add(0, "Mate in $mateMoves")
        }
        return prioritized.ifEmpty { listOf("Tactics") }.take(3)
    }

    private fun buildTacticalTitle(rawTokens: List<String>, displayThemes: List<String>): String {
        val tokenSet = rawTokens.toSet()
        val mateLabel = when {
            "smotheredMate" in tokenSet -> "Smothered Mate"
            "anastasiaMate" in tokenSet -> "Anastasia's Mate"
            "arabianMate" in tokenSet -> "Arabian Mate"
            "bodenMate" in tokenSet -> "Boden's Mate"
            "hookMate" in tokenSet -> "Hook Mate"
            "backRankMate" in tokenSet -> "Back-Rank Mate"
            "doubleBishopMate" in tokenSet -> "Double-Bishop Mate"
            "dovetailMate" in tokenSet -> "Dovetail Mate"
            "mateIn1" in tokenSet -> "Mate in 1"
            "mateIn2" in tokenSet -> "Mate in 2"
            "mateIn3" in tokenSet -> "Mate in 3"
            "mateIn4" in tokenSet -> "Mate in 4"
            "mateIn5" in tokenSet -> "Mate in 5"
            else -> null
        }
        val motif = when {
            "fork" in tokenSet -> "Fork"
            "pin" in tokenSet -> "Pin"
            "skewer" in tokenSet -> "Skewer"
            "discoveredAttack" in tokenSet -> "Discovered Attack"
            "doubleCheck" in tokenSet -> "Double Check"
            "sacrifice" in tokenSet -> "Tactical Sacrifice"
            "deflection" in tokenSet -> "Deflection"
            "attraction" in tokenSet -> "Attraction Decoy"
            "clearance" in tokenSet -> "Clearance"
            "interference" in tokenSet -> "Interference"
            "intermezzo" in tokenSet -> "Zwischenzug"
            "xRayAttack" in tokenSet -> "X-Ray Attack"
            "trappedPiece" in tokenSet -> "Trapped Piece"
            "hangingPiece" in tokenSet -> "Hanging Piece"
            "promotion" in tokenSet -> "Pawn Promotion"
            "underPromotion" in tokenSet -> "Underpromotion"
            "zugzwang" in tokenSet -> "Zugzwang"
            "quietMove" in tokenSet -> "Quiet Move"
            "defensiveMove" in tokenSet -> "Defensive Resource"
            "kingsideAttack" in tokenSet -> "Kingside Attack"
            "exposedKing" in tokenSet -> "Exposed King"
            "capturingDefender" in tokenSet -> "Remove the Defender"
            "overloading" in tokenSet -> "Overloaded Piece"
            else -> null
        }
        val phasePrefix = when {
            "superGM" in tokenSet -> "GM "
            "masterVsMaster" in tokenSet || "master" in tokenSet -> "Master "
            else -> ""
        }
        return when {
            mateLabel != null && motif != null && !mateLabel.contains(motif, ignoreCase = true) ->
                "$mateLabel · $motif"
            mateLabel != null -> "${phasePrefix}$mateLabel"
            motif != null && "endgame" in tokenSet -> "${phasePrefix}Endgame $motif"
            motif != null && "opening" in tokenSet -> "${phasePrefix}Opening $motif"
            motif != null -> "${phasePrefix}$motif"
            "endgame" in tokenSet -> "${phasePrefix}Endgame Tactic"
            "opening" in tokenSet -> "${phasePrefix}Opening Tactic"
            else -> "${phasePrefix}${displayThemes.firstOrNull() ?: "Tactical"} Combination"
        }
    }

    private fun formatThemeToken(token: String): String = when (token) {
        "mateIn1" -> "Mate in 1"
        "mateIn2" -> "Mate in 2"
        "mateIn3" -> "Mate in 3"
        "mateIn4" -> "Mate in 4"
        "mateIn5" -> "Mate in 5"
        "backRankMate" -> "Back Rank"
        "smotheredMate" -> "Smothered Mate"
        "discoveredAttack" -> "Discovered Attack"
        "xRayAttack" -> "X-Ray"
        "intermezzo" -> "Zwischenzug"
        "masterVsMaster" -> "Master Game"
        "superGM" -> "Super-GM"
        "capturingDefender" -> "Remove Defender"
        "defensiveMove" -> "Defense"
        "advancedPawn" -> "Passed Pawn"
        "kingsideAttack" -> "Kingside Attack"
        "queensideAttack" -> "Queenside Attack"
        "hangingPiece" -> "Hanging Piece"
        "trappedPiece" -> "Trapped Piece"
        "quietMove" -> "Quiet Move"
        else -> CAMEL_SPLIT_REGEX.replace(token, "$1 $2")
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }
}

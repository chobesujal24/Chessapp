package com.example.chess

/** A small, interpretable fit for the existing heuristic, not Maia model training. */
enum class StylePlayerSide { AUTO, WHITE, BLACK }

data class LearnedGameStyle(
    val games: Int,
    val moves: Int,
    val captures: Int,
    val checks: Int,
    val castledGames: Int,
    val captureOpportunities: Int,
    val checkOpportunities: Int,
    val aggression: Float?,
    val sharpness: Float?,
    val skippedGames: Int,
    val duplicates: Int
)

object GameStyleLearner {
    const val MAX_PGN_CHARS = 2_000_000
    const val MAX_GAMES = 200
    private const val MAX_GAME_CHARS = 50_000
    private const val MAX_PLIES = 500
    private val tag = Regex("""^\s*\[([A-Za-z0-9_]+)\s+"([^"]*)"\]\s*$""")

    /** Splits exported, tagged PGNs; also accepts one untagged move list. */
    internal fun splitGames(raw: String): List<String> {
        require(raw.length <= MAX_PGN_CHARS) { "PGN is too large. Use a file under 2 MB." }
        val games = mutableListOf<String>()
        var current = StringBuilder()
        var hasMoves = false
        var braces = 0
        var variation = 0
        for (line in raw.lineSequence()) {
            val isHeader = braces == 0 && variation == 0 && tag.matches(line)
            if (isHeader && hasMoves) {
                games.add(current.toString())
                require(games.size < MAX_GAMES) { "Too many games. Use at most $MAX_GAMES games." }
                current = StringBuilder()
                hasMoves = false
            }
            current.append(line).append('\n')
            require(current.length <= MAX_GAME_CHARS) { "A game is too large to process." }
            if (!isHeader) {
                for (c in line) {
                    if (c == ';' && braces == 0 && variation == 0) break
                    when {
                        c == '{' -> braces++
                        c == '}' && braces > 0 -> braces--
                        braces > 0 -> Unit
                        c == '(' -> variation++
                        c == ')' && variation > 0 -> variation--
                        variation == 0 && !c.isWhitespace() -> hasMoves = true
                    }
                }
            }
        }
        if (current.isNotBlank()) games.add(current.toString())
        return games
    }

    fun learn(raw: String, player: String, side: StylePlayerSide, checkpoint: () -> Unit = {}): LearnedGameStyle {
        val selectedName = player.trim()
        require(side != StylePlayerSide.AUTO || selectedName.isNotEmpty()) { "Enter the player name for Auto selection." }
        val seen = HashSet<String>()
        var games = 0; var moves = 0; var captures = 0; var checks = 0; var castles = 0
        var captureOpps = 0; var checkOpps = 0; var skipped = 0; var duplicates = 0
        for (source in splitGames(raw)) {
            checkpoint()
            // Reject unknown variants instead of letting the general parser assume standard.
            val variant = source.lineSequence().mapNotNull { line -> tag.matchEntire(line)?.let { it.groupValues[1] to it.groupValues[2] } }
                .firstOrNull { it.first.equals("Variant", true) }?.second
            if (variant != null && variant.lowercase() !in setOf("standard", "chess", "normal", "classical")) { skipped++; continue }
            val game = runCatching { PgnParser.parsePgn(source, strict = true) }.getOrNull()
            if (game == null || game.variant != ChessVariant.STANDARD || game.plies.size > MAX_PLIES) { skipped++; continue }
            val whiteMatches = selectedName.isNotEmpty() && game.whiteName.equals(selectedName, ignoreCase = true)
            val blackMatches = selectedName.isNotEmpty() && game.blackName.equals(selectedName, ignoreCase = true)
            val selectedColor = when (side) {
                StylePlayerSide.AUTO -> when { whiteMatches && !blackMatches -> PieceColor.WHITE; blackMatches && !whiteMatches -> PieceColor.BLACK; else -> null }
                StylePlayerSide.WHITE -> PieceColor.WHITE.takeIf { selectedName.isEmpty() || whiteMatches }
                StylePlayerSide.BLACK -> PieceColor.BLACK.takeIf { selectedName.isEmpty() || blackMatches }
            }
            if (selectedColor == null) { skipped++; continue }
            val key = game.startPosition.toFen() + ":" + game.plies.joinToString(" ") { it.uci }
            if (!seen.add(key)) { duplicates++; continue }
            val selectedPlies = game.plies.filter { it.mover == selectedColor }
            if (selectedPlies.isEmpty()) { skipped++; continue }
            games++
            var castled = false
            for (ply in selectedPlies) {
                checkpoint()
                val pos = game.positions[ply.plyIndex - 1]
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                val move = ply.move
                val isCapture = pos.pieceAt(move.to) != null || move.isEnPassant
                val isCheck = ply.san.endsWith('+') || ply.san.endsWith('#')
                if (legal.any { pos.pieceAt(it.to) != null || it.isEnPassant }) captureOpps++
                // SAN generation already includes check; test alternatives directly.
                if (legal.any { candidate ->
                    val next = ChessBoardEngine.applyMoveUnchecked(pos, candidate)
                    ChessBoardEngine.isKingInCheck(next, next.sideToMove)
                }) checkOpps++
                moves++
                if (isCapture) captures++
                if (isCheck) checks++
                if (move.isCastle) castled = true
            }
            if (castled) castles++
        }
        require(games >= 2 && moves >= 20) { "Need at least two distinct matching standard games and 20 player moves. Skipped $skipped; duplicates $duplicates." }
        // Bayesian smoothing prevents tiny samples from pushing controls to extremes.
        fun preference(chosen: Int, opportunities: Int): Float? = if (opportunities == 0) null
            else ((chosen + 5f) / (opportunities + 10f)).coerceIn(0f, 1f)
        return LearnedGameStyle(games, moves, captures, checks, castles, captureOpps, checkOpps,
            preference(captures, captureOpps), preference(checks, checkOpps), skipped, duplicates)
    }
}

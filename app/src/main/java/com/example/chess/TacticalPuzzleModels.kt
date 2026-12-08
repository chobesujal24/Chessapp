package com.example.chess

import androidx.compose.runtime.Immutable
import com.example.data.DailyPuzzleRecordEntity

enum class PuzzleSource(
    val id: String,
    val shortLabel: String,
    val badgeLabel: String
) {
    LICHESS_DAILY("lichess_daily", "Lichess", "Lichess Daily"),
    CHESSCOM_DAILY("chesscom_daily", "Chess.com", "Chess.com Daily"),
    CHESSCOM_RANDOM("chesscom_random", "Random", "Live Random"),
    OFFLINE_PACK("offline_pack", "Offline", "Offline Pack");

    companion object {
        fun fromId(id: String): PuzzleSource =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) }
                ?: LICHESS_DAILY
    }
}

enum class PuzzleSolveStatus {
    LOADING,
    PLAYER_TURN,
    CHECKING_ENGINE,
    OPPONENT_REPLY,
    WRONG_RETRY,
    SOLVED,
    FAILED_REVEALED
}

@Immutable
data class TacticalPuzzle(
    val id: String,
    val source: PuzzleSource,
    val dateKey: String,
    val title: String,
    val rating: Int,
    val themes: List<String>,
    val preSetupFen: String,
    val setupMoveUci: String,
    val puzzleStartFen: String,
    val solutionUci: List<String>,
    val sourceUrl: String = ""
) {
    val solverColor: PieceColor
        get() = ChessBoardEngine.fromFen(puzzleStartFen, ChessVariant.STANDARD).sideToMove

    val playerMoveCount: Int
        get() = ((solutionUci.size + 1) / 2).coerceAtLeast(1)

    fun toRecordEntity(
        solved: Boolean = false,
        failed: Boolean = false,
        hintsUsed: Int = 0,
        attempts: Int = 0,
        solvedAtMs: Long = 0L
    ): DailyPuzzleRecordEntity = DailyPuzzleRecordEntity(
        puzzleId = id,
        source = source.id,
        dateKey = dateKey,
        title = title,
        rating = rating,
        themesCsv = themes.joinToString(","),
        startFen = preSetupFen,
        setupMoveUci = setupMoveUci,
        solutionUciCsv = solutionUci.joinToString(","),
        sourceUrl = sourceUrl,
        solved = solved,
        failed = failed,
        hintsUsed = hintsUsed,
        attempts = attempts,
        solvedAtMs = solvedAtMs
    )

    companion object {
        fun fromRecordEntity(entity: DailyPuzzleRecordEntity): TacticalPuzzle? {
            val sol = entity.solutionUciCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (sol.isEmpty()) return null
            val prePos = ChessBoardEngine.fromFen(entity.startFen, ChessVariant.STANDARD)
            val startPos = if (entity.setupMoveUci.isNotBlank()) {
                val legal = ChessBoardEngine.generateLegalMoves(prePos)
                val setupMv = legal.firstOrNull { it.uci.equals(entity.setupMoveUci, ignoreCase = true) }
                if (setupMv != null) ChessBoardEngine.applyMoveUnchecked(prePos, setupMv) else prePos
            } else {
                prePos
            }
            return TacticalPuzzle(
                id = entity.puzzleId,
                source = PuzzleSource.fromId(entity.source),
                dateKey = entity.dateKey,
                title = entity.title,
                rating = entity.rating,
                themes = entity.themesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                preSetupFen = entity.startFen,
                setupMoveUci = entity.setupMoveUci,
                puzzleStartFen = startPos.toFen(),
                solutionUci = sol,
                sourceUrl = entity.sourceUrl
            )
        }
    }
}

@Immutable
data class TacticalPuzzleUiState(
    val selectedSource: PuzzleSource = PuzzleSource.LICHESS_DAILY,
    val activePuzzle: TacticalPuzzle? = null,
    val position: ChessPosition = ChessBoardEngine.initialPosition(ChessVariant.STANDARD),
    val boardFlipped: Boolean = false,
    val lastMove: ChessMove? = null,
    val moveCount: Int = 0,
    val selectedSquare: Square? = null,
    val legalTargets: List<Square> = emptyList(),
    val pendingPromotion: Pair<Square, Square>? = null,
    val solutionStepIndex: Int = 0,
    val status: PuzzleSolveStatus = PuzzleSolveStatus.LOADING,
    val feedbackHeadline: String = "Loading daily tactic...",
    val feedbackDetail: String = "Fetching fresh tactics from Lichess & Chess.com.",
    val lastMoveQuality: MoveQuality? = null,
    val isAltWinAccepted: Boolean = false,
    val refutationMove: ChessMove? = null,
    val hintTier: Int = 0,
    val hintOriginSquare: Square? = null,
    val hintArrowEval: EngineEvaluation? = null,
    val attemptsOnCurrent: Int = 0,
    val hintsUsedOnCurrent: Int = 0,
    val lastRatingDelta: Int? = null,
    val puzzleRating: Int = 1400,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalSolved: Int = 0,
    val offlineFallbackNotice: String? = null,
    val errorMessage: String? = null,
    val offlinePackIndex: Int = 0,
    val offlineDifficulty: OfflinePuzzleDifficulty = OfflinePuzzleDifficulty.ADAPTIVE,
    val offlineTheme: OfflinePuzzleTheme = OfflinePuzzleTheme.ALL,
    val offlineTotalCount: Int = TacticalPuzzleClient.offlinePuzzlePack.size,
    val offlineMatchingCount: Int = TacticalPuzzleClient.offlinePuzzlePack.size,
    val offlineSolvedCount: Int = 0
) {
    val playerMovesCompleted: Int
        get() = when (status) {
            PuzzleSolveStatus.SOLVED -> activePuzzle?.playerMoveCount ?: 1
            else -> (solutionStepIndex / 2).coerceAtLeast(0)
        }

    val progressFraction: Float
        get() {
            val total = (activePuzzle?.playerMoveCount ?: 1).coerceAtLeast(1)
            return (playerMovesCompleted.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

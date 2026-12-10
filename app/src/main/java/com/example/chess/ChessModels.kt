package com.example.chess

import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlin.math.roundToInt

enum class PieceColor {
    WHITE, BLACK;

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
    fun fenChar(): Char = if (this == WHITE) 'w' else 'b'
    fun displayName(): String = if (this == WHITE) "White" else "Black"
}

enum class PieceType(val symbol: Char, val valueCp: Int, val spokenName: String) {
    PAWN('p', 100, "Pawn"),
    KNIGHT('n', 320, "Knight"),
    BISHOP('b', 330, "Bishop"),
    ROOK('r', 500, "Rook"),
    QUEEN('q', 900, "Queen"),
    KING('k', 20000, "King");

    companion object {
        fun fromChar(c: Char): PieceType? = when (c.lowercaseChar()) {
            'p' -> PAWN
            'n' -> KNIGHT
            'b' -> BISHOP
            'r' -> ROOK
            'q' -> QUEEN
            'k' -> KING
            else -> null
        }
    }
}

@Immutable
data class Piece(
    val color: PieceColor,
    val type: PieceType,
    val promoted: Boolean = false
) {
    fun fenChar(): Char = if (color == PieceColor.WHITE) type.symbol.uppercaseChar() else type.symbol
    fun unicodeGlyph(): String = when (color) {
        PieceColor.WHITE -> when (type) {
            PieceType.KING -> "♔"
            PieceType.QUEEN -> "♕"
            PieceType.ROOK -> "♖"
            PieceType.BISHOP -> "♗"
            PieceType.KNIGHT -> "♘"
            PieceType.PAWN -> "♙"
        }
        PieceColor.BLACK -> when (type) {
            PieceType.KING -> "♚"
            PieceType.QUEEN -> "♛"
            PieceType.ROOK -> "♜"
            PieceType.BISHOP -> "♝"
            PieceType.KNIGHT -> "♞"
            PieceType.PAWN -> "♟"
        }
    }

    companion object {
        fun fromFenChar(c: Char): Piece? {
            val type = PieceType.fromChar(c) ?: return null
            val color = if (c.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            return Piece(color, type)
        }
    }
}

@Immutable
data class Square(val file: Int, val rank: Int) {
    val index: Int get() = rank * 8 + file
    val algebraic: String get() = "${('a' + file)}${rank + 1}"

    companion object {
        fun fromAlgebraic(s: String): Square? {
            if (s.length != 2) return null
            val f = s[0] - 'a'
            val r = s[1] - '1'
            if (f !in 0..7 || r !in 0..7) return null
            return Square(f, r)
        }

        fun fromIndex(idx: Int): Square = Square(idx % 8, idx / 8)
    }
}

@Immutable
data class ChessMove(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null,
    val dropPiece: PieceType? = null,
    val isCastle: Boolean = false,
    val isEnPassant: Boolean = false,
    val castleRookFromFile: Int? = null,
    val chess960Castle: Boolean = false
) {
    val uci: String
        get() = if (dropPiece != null) {
            "${dropPiece.symbol.uppercaseChar()}@${to.algebraic}"
        } else if (isCastle && chess960Castle && castleRookFromFile != null) {
            "${from.algebraic}${('a' + castleRookFromFile)}${from.rank + 1}"
        } else {
            "${from.algebraic}${to.algebraic}${promotion?.symbol ?: ""}"
        }

    companion object {
        fun fromUci(uci: String): ChessMove? {
            val trimmed = uci.trim()
            if (trimmed.length == 4 && trimmed[1] == '@') {
                val drop = PieceType.fromChar(trimmed[0])?.takeUnless { it == PieceType.KING } ?: return null
                val to = Square.fromAlgebraic(trimmed.substring(2, 4)) ?: return null
                return ChessMove(from = to, to = to, dropPiece = drop)
            }
            if (trimmed.length !in 4..5) return null
            val from = Square.fromAlgebraic(trimmed.substring(0, 2)) ?: return null
            val to = Square.fromAlgebraic(trimmed.substring(2, 4)) ?: return null
            val promo = if (trimmed.length == 5) PieceType.fromChar(trimmed[4])?.takeUnless { it == PieceType.PAWN } ?: return null else null
            return ChessMove(from = from, to = to, promotion = promo)
        }
    }
}

enum class GameTermination {
    ONGOING,
    CHECKMATE,
    STALEMATE,
    FIFTY_MOVE_RULE,
    THREEFOLD_REPETITION,
    INSUFFICIENT_MATERIAL,
    TIMEOUT,
    VARIANT_WIN,
    VARIANT_DRAW
}

@Immutable
data class GameStatus(
    val termination: GameTermination = GameTermination.ONGOING,
    val winner: PieceColor? = null,
    val message: String = "",
    val pgnResult: String = "*"
) {
    val isOver: Boolean get() = termination != GameTermination.ONGOING
}

enum class ChessVariant(
    val id: String,
    val displayName: String,
    val uciName: String,
    val shortSummary: String
) {
    STANDARD("standard", "Standard", "chess", "Classic FIDE rules"),
    CHESS960("chess960", "Chess960", "chess", "Fischer Random back rank"),
    CRAZYHOUSE("crazyhouse", "Crazyhouse", "crazyhouse", "Drop captured pieces back onto the board"),
    ATOMIC("atomic", "Atomic", "atomic", "Captures detonate adjacent non-pawn pieces"),
    THREE_CHECK("3check", "Three-Check", "3check", "Deliver 3 checks to win immediately"),
    KING_OF_THE_HILL("koth", "King of the Hill", "kingofthehill", "Reach center squares d4/e4/d5/e5 with your King"),
    HORDE("horde", "Horde", "horde", "36 white pawns vs standard black army"),
    ANTICHESS("antichess", "Antichess", "antichess", "Captures forced; lose all pieces to win"),
    RACING_KINGS("racingkings", "Racing Kings", "racingkings", "First King to reach the 8th rank without check");

    companion object {
        fun fromId(id: String): ChessVariant = entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class MoveQuality(
    val label: String,
    val badge: String,
    val colorHex: Long,
    val isKeyMoment: Boolean = false
) {
    BRILLIANT("Brilliant", "!!", 0xFF1BADA6, isKeyMoment = true),
    GREAT("Great", "!", 0xFF5C8BB0, isKeyMoment = true),
    BEST("Best", "★", 0xFF81B64C, isKeyMoment = false),
    EXCELLENT("Excellent", "✓", 0xFF96BC4B, isKeyMoment = false),
    GOOD("Good", "○", 0xFF7FA650, isKeyMoment = false),
    BOOK("Book", "B", 0xFFA88865, isKeyMoment = false),
    INACCURACY("Inaccuracy", "?!", 0xFFF7C631, isKeyMoment = false),
    MISTAKE("Mistake", "?", 0xFFE68A2E, isKeyMoment = true),
    MISS("Miss", "✕", 0xFFFF6B57, isKeyMoment = true),
    BLUNDER("Blunder", "??", 0xFFCA3431, isKeyMoment = true);

    val isRetryable: Boolean
        get() = this == INACCURACY || this == MISTAKE || this == MISS || this == BLUNDER
}

enum class SquareControlStatus {
    SAFE, CONTESTED, ENEMY_CONTROLLED, NEUTRAL
}

/** How Neural Maia participates when a model is selected on standard chess. */
enum class NeuralMaiaRole(val label: String, val summary: String) {
    PRIMARY(
        label = "Primary arrows",
        summary = "Maia draws solid ranked arrows (#1–#3) with move probability badges immediately, without running Stockfish for arrows."
    ),
    FUSION(
        label = "Fusion α",
        summary = "Maia 3 policy blended with Stockfish 18 Lite WASM, personality and seeded variation. Without Maia policy no Fusion suggestion is produced. Standard chess only."
    ),
    OVERLAY(
        label = "Companion overlay",
        summary = "Your enabled engine draws solid arrows; Maia adds a dashed human prediction arrow beside it."
    );

    companion object {
        fun fromStored(raw: String?): NeuralMaiaRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PRIMARY
    }
}

/** Source backing the evaluation bar (and move-quality confirmation in Studio). */
enum class EvalBarSource(val label: String, val summary: String) {
    STOCKFISH(
        label = "Stockfish (cp)",
        summary = "Objective Stockfish 19 Full centipawn/mate bar and Best/Blunder move-quality badges."
    ),
    MAIA_WIN_PROB(
        label = "Maia win %",
        summary = "Human win probability from Neural Maia; pauses Stockfish bar searches on standard chess."
    );

    companion object {
        fun fromStored(raw: String?): EvalBarSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STOCKFISH
    }
}

@Immutable
data class PvLine(
    val rank: Int,
    val scoreCp: Int,
    val mateIn: Int? = null,
    val movesUci: List<String>,
    val movesSan: List<String>,
    val bestMoveSpoken: String,
    val pvSpoken: List<String>,
    val sourceEngine: String = "Stockfish-UCI",
    val policyProbability: Float? = null,
    val isFusionLine: Boolean = false,
    /**
     * False for an unsearched Fusion α fallback line: the centipawn/mate fields are
     * placeholders and must never be displayed as an evaluation (upstream keeps
     * missing candidate scores missing rather than showing 0 cp).
     */
    val scoreAvailable: Boolean = true
) {
    private val formattedEngineScore: String
        get() = when {
            mateIn != null -> if (mateIn > 0) "M$mateIn" else "-M${kotlin.math.abs(mateIn)}"
            scoreCp >= 0 -> "+${String.format(Locale.US, "%.2f", scoreCp / 100.0)}"
            else -> String.format(Locale.US, "%.2f", scoreCp / 100.0)
        }

    val formattedScore: String
        get() = when {
            policyProbability != null && isFusionLine && !scoreAvailable ->
                "${(policyProbability.coerceIn(0f, 1f) * 100f).roundToInt()}%"
            policyProbability != null && isFusionLine ->
                "${(policyProbability.coerceIn(0f, 1f) * 100f).roundToInt()}% · $formattedEngineScore"
            policyProbability != null ->
                "${(policyProbability.coerceIn(0f, 1f) * 100f).roundToInt()}%"
            else -> formattedEngineScore
        }
}

@Immutable
data class CapturedDelta(
    val whiteCaptured: List<PieceType> = emptyList(),
    val blackCaptured: List<PieceType> = emptyList(),
    val materialAdvantageWhite: Int = 0
)

@Immutable
data class MoveRecord(
    val ply: Int,
    val uci: String,
    val san: String,
    val fenAfter: String,
    val evalAfterCp: Int,
    val quality: MoveQuality,
    // False until comparable completed searches exist for both sides of the move.
    val qualityConfirmed: Boolean = true
)

enum class UciWsWireFormat(val id: String, val label: String) {
    RAW_UCI("raw", "Raw UCI text"),
    JSON_ENVELOPE("json_envelope", "JSON envelope");

    companion object {
        fun fromId(raw: String?): UciWsWireFormat =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: RAW_UCI
    }
}

@Immutable
data class EngineProfile(
    val id: String,
    val name: String,
    val kind: EngineKind,
    val enabled: Boolean = true,
    val multiPv: Int = 3,
    val depth: Int = 4,
    val skillLevel: Int = 20,
    val limitStrength: Boolean = false,
    val uciElo: Int = 1800,
    val threads: Int = 2,
    val hashMb: Int = 64,
    val moveTimeMs: Int = 450,
    val searchNodes: Long = 0L,
    val wsUrl: String = "",
    val customUciOptions: Map<String, String> = emptyMap(),
    val wsWireFormat: UciWsWireFormat = UciWsWireFormat.RAW_UCI,
    /** Per-search restriction; never persisted as an engine preference. */
    val searchMoves: List<String> = emptyList()
)

enum class EngineKind(val displayName: String) {
    NATIVE_STOCKFISH_UCI("Stockfish 19 (local)"),
    FAIRY_VARIANT("Kotlin variant search"),
    MAIA_HUMAN("Heuristic human-style predictor"),
    WASM_FALLBACK("Kotlin fallback search"),
    EXTERNAL_WS("Raw UCI-over-WebSocket server"),
    LICHESS_CLOUD("Lichess cloud cache (standard chess)")
}

@Immutable
data class EngineEvaluation(
    val fen: String,
    val variant: ChessVariant,
    val depth: Int,
    val nodesEvaluated: Long,
    val scoreCpWhite: Int,
    val mateIn: Int? = null,
    val pvLines: List<PvLine> = emptyList(),
    val maiaPredictionUci: String? = null,
    val maiaPredictionSan: String? = null,
    val maiaPredictionSpoken: String? = null,
    val maiaConfidence: Float = 0f,
    /** White expected score (`0f..1f`) from Maia's value/WDL head, when available. */
    val maiaWinProbWhite: Float? = null,
    /** True when [maiaPredictionUci] predicts a move for the current side to move rather than a reply after PV #1. */
    val maiaPredictsCurrent: Boolean = false,
    val opponentReplyUci: String? = null,
    val opponentReplySan: String? = null,
    val premoveUci: String? = null,
    val premoveSan: String? = null,
    val premoveSpoken: String? = null,
    val premoveConfidence: Float = 0f,
    val premoveIsSafe: Boolean = false,
    val premoveReason: String = "",
    val lastMoveQuality: MoveQuality? = null,
    val squareControl: Map<Int, SquareControlStatus> = emptyMap(),
    val tacticalMotifs: List<String> = emptyList(),
    val opponentThreatSpoken: String = "",
    val activeEngineNames: List<String> = emptyList(),
    val bookHitMoveUci: String? = null,
    /** Objective Fusion search lines are held privately from arrow consumers until Maia ranks them. */
    val fusionObjectiveLines: List<PvLine> = emptyList()
) {
    /** True when the solid ranked [pvLines] come directly from Neural Maia policy probabilities. */
    val isMaiaPrimary: Boolean
        get() = pvLines.isNotEmpty() && pvLines.all { it.policyProbability != null && !it.isFusionLine }

    val isFusionBlended: Boolean
        get() = pvLines.isNotEmpty() && pvLines.any { it.isFusionLine }
}

@Immutable
data class CoachPayload(
    val sideToMove: String,
    val userLastMove: String,
    val moveQuality: String,
    val evalBeforeCp: Int,
    val evalAfterCp: Int,
    val bestMoveSan: String,
    val bestMoveSpoken: String,
    val pvLineSpoken: List<String>,
    val tacticalMotifs: List<String>,
    val opponentThreat: String,
    val maiaHumanPrediction: String
) {
    fun toCompactJson(): String {
        val pvJson = pvLineSpoken.joinToString(",") { "\"${escape(it)}\"" }
        val motifJson = tacticalMotifs.joinToString(",") { "\"${escape(it)}\"" }
        return """{"side_to_move":"${escape(sideToMove)}","user_last_move":"${escape(userLastMove)}","move_quality":"${escape(moveQuality)}","eval_before_cp":$evalBeforeCp,"eval_after_cp":$evalAfterCp,"best_move_san":"${escape(bestMoveSan)}","best_move_spoken":"${escape(bestMoveSpoken)}","pv_line_spoken":[$pvJson],"tactical_motifs":[$motifJson],"opponent_threat":"${escape(opponentThreat)}","maia_human_prediction":"${escape(maiaHumanPrediction)}"}"""
    }

    private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}

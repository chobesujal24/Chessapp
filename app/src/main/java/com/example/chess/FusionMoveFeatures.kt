package com.example.chess

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Fusion α move features — precise Kotlin port of the upstream personality feature
 * extractors from A.C.A.S (github.com/Psyyke/A.C.A.S) and Hakorr/Fusion
 * (github.com/Hakorr/Fusion), both GPL-3.0:
 *   app/assets/js/personality/boardFeatures.js  (matrixBoard, attackMatrix, matrixMove)
 *   app/assets/engines/Fusion/personality.js    (defensiveState, moveFeatures,
 *                                                personalityAdjustment)
 * Formulas, constants and clamps are kept identical to the JavaScript originals.
 * See THIRD_PARTY_NOTICES.md.
 */

/** Bounded style features for one legal move (upstream feature keys and ranges). */
data class FusionMoveFeatures(val values: Map<String, Double>) {
    operator fun get(key: String): Double = values[key] ?: 0.0
}

/** Thrown when a position cannot be parsed by the upstream matrix rules. */
class InvalidFusionPosition(message: String) : IllegalArgumentException(message)

/**
 * Piece matrix helpers ported from `boardFeatures.js`.
 *
 * Representation matches upstream exactly: `pieces[0..63]` with positive = White,
 * negative = Black, and type codes `1=pawn 2=knight 3=bishop 4=rook 5=queen 6=king`
 * (the `" pnbrqk"` alphabet). Attack counts are `[0..63] = attacks by White`,
 * `[64..127] = attacks by Black`.
 */
object FusionBoardMatrix {

    const val TYPE_ALPHABET = " pnbrqk"

    /** Upstream `pieceValues` used for exchange/exposure/phase maths (NOT centipawns). */
    val STYLE_PIECE_VALUES = intArrayOf(0, 1, 3, 3, 5, 9, 0)

    private val KNIGHT_STEPS = arrayOf(
        intArrayOf(1, 2), intArrayOf(1, -2), intArrayOf(-1, 2), intArrayOf(-1, -2),
        intArrayOf(2, 1), intArrayOf(2, -1), intArrayOf(-2, 1), intArrayOf(-2, -1)
    )
    private val DIRECTIONS = arrayOf(
        intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, -1),
        intArrayOf(0, 1), intArrayOf(1, -1), intArrayOf(1, 0), intArrayOf(1, 1)
    )
    private val DIAG_UP = arrayOf(intArrayOf(-1, 1), intArrayOf(1, 1))
    private val DIAG_DOWN = arrayOf(intArrayOf(-1, -1), intArrayOf(1, -1))

    private val FEN_PARTS = Regex("""^[wb]$""")
    private val CASTLING = Regex("""^(?:-|K?Q?k?q?)$""")
    private val EN_PASSANT = Regex("""^(?:-|[a-h][36])$""")
    private val HALFMOVE = Regex("""^\d+$""")
    private val FULLMOVE = Regex("""^[1-9]\d*$""")
    private val DOUBLE_DIGIT_RANK = Regex("""[1-8]{2}""")

    data class MatrixBoard(val pieces: IntArray, val color: Int)

    fun typeCode(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 1
        PieceType.KNIGHT -> 2
        PieceType.BISHOP -> 3
        PieceType.ROOK -> 4
        PieceType.QUEEN -> 5
        PieceType.KING -> 6
    }

    fun pieceTypeOf(code: Int): PieceType? = when (abs(code)) {
        1 -> PieceType.PAWN
        2 -> PieceType.KNIGHT
        3 -> PieceType.BISHOP
        4 -> PieceType.ROOK
        5 -> PieceType.QUEEN
        6 -> PieceType.KING
        else -> null
    }

    /** Port of `matrixBoard(fen)` — validates exactly like the upstream parser. */
    fun matrixBoard(fen: String): MatrixBoard {
        val parts = fen.trim().split(" ")
        if (parts.size != 6) throw InvalidFusionPosition("Invalid personality matrix position.")
        val ranks = parts[0].split("/")
        if (ranks.size != 8) throw InvalidFusionPosition("Invalid personality matrix position.")
        if (!FEN_PARTS.matches(parts[1])) throw InvalidFusionPosition("Invalid personality matrix position.")
        if (parts[2].isEmpty() || !CASTLING.matches(parts[2])) throw InvalidFusionPosition("Invalid personality matrix position.")
        if (!EN_PASSANT.matches(parts[3])) throw InvalidFusionPosition("Invalid personality matrix position.")
        if (!HALFMOVE.matches(parts[4])) throw InvalidFusionPosition("Invalid personality matrix position.")
        if (!FULLMOVE.matches(parts[5])) throw InvalidFusionPosition("Invalid personality matrix position.")

        val pieces = IntArray(64)
        for (row in 0 until 8) {
            if (DOUBLE_DIGIT_RANK.containsMatchIn(ranks[row])) {
                throw InvalidFusionPosition("Invalid personality matrix rank.")
            }
            var file = 0
            for (token in ranks[row]) {
                if (token in '1'..'8') {
                    file += token - '0'
                } else {
                    val type = TYPE_ALPHABET.indexOf(token.lowercaseChar())
                    if (type < 1 || file >= 8) throw InvalidFusionPosition("Invalid personality matrix piece.")
                    pieces[(7 - row) * 8 + file++] = if (token == token.uppercaseChar()) type else -type
                }
            }
            if (file != 8) throw InvalidFusionPosition("Invalid personality matrix rank.")
        }
        val color = if (parts[1] == "w") 1 else -1
        return MatrixBoard(pieces, color)
    }

    /**
     * Port of `attackMatrix(pieces)` restricted to the `counts` array that the
     * personality features consume: `counts[colorOffset + square]` with
     * `colorOffset = 0` for White-attacked and `64` for Black-attacked squares.
     */
    fun attackCounts(pieces: IntArray): IntArray {
        val counts = IntArray(128)
        for (from in 0 until 64) {
            val piece = pieces[from]
            if (piece == 0) continue
            val type = abs(piece)
            val offset = if (piece > 0) 0 else 64
            when (type) {
                1 -> {
                    val steps = if (piece > 0) DIAG_UP else DIAG_DOWN
                    for (step in steps) addJump(counts, offset, from, step)
                }
                2 -> for (step in KNIGHT_STEPS) addJump(counts, offset, from, step)
                6 -> for (step in DIRECTIONS) addJump(counts, offset, from, step)
                else -> {
                    for (direction in DIRECTIONS) {
                        val dx = direction[0]
                        val dy = direction[1]
                        if (type == 3 && (dx == 0 || dy == 0)) continue
                        if (type == 4 && dx != 0 && dy != 0) continue
                        var file = from % 8 + dx
                        var rank = from / 8 + dy
                        while (file in 0..7 && rank in 0..7) {
                            val target = rank * 8 + file
                            counts[offset + target]++
                            if (pieces[target] != 0) break
                            file += dx
                            rank += dy
                        }
                    }
                }
            }
        }
        return counts
    }

    private fun addJump(counts: IntArray, offset: Int, from: Int, step: IntArray) {
        val file = from % 8 + step[0]
        val rank = from / 8 + step[1]
        if (file in 0..7 && rank in 0..7) counts[offset + rank * 8 + file]++
    }

    /**
     * Port of `matrixMove(board, move)` for standard chess: applies from/to,
     * promotion, en passant and standard (non-Chess960) castling to the matrix.
     * [color] is the side to move BEFORE the move (+1 White, -1 Black).
     */
    fun matrixMove(pieces: IntArray, move: ChessMove, color: Int): IntArray {
        val next = pieces.copyOf()
        val from = move.from.index
        val to = move.to.index
        val moving = abs(next[from])
        next[from] = 0
        val landed = if (move.promotion != null) typeCode(move.promotion) else moving
        next[to] = color * landed
        if (move.isEnPassant) next[to - color * 8] = 0
        if (move.isCastle && !move.chess960Castle) {
            if (move.to.file > move.from.file) {
                // Kingside: rook h→f (to-1), vacate h (to+1).
                next[to - 1] = next[to + 1]
                next[to + 1] = 0
            } else {
                // Queenside: rook a→d (to+1), vacate a (to-2).
                next[to + 1] = next[to - 2]
                next[to - 2] = 0
            }
        }
        return next
    }
}

/** Internal defensive snapshot used by the upstream `defensiveState`. */
internal data class FusionDefensiveState(
    val king: Int,
    val enemyKing: Int,
    val shelter: Double,
    val pressure: Int,
    val exposure: Double,
    val phase: Double
)

/**
 * Port of `personality.js`: `defensiveState`, `moveFeatures` and
 * `personalityAdjustment`. Features compare the board before and after each
 * legal move exactly like the upstream implementation.
 */
object FusionMoveFeaturesCalc {

    private fun fileOf(square: Int): Int = square % 8
    private fun rankOf(square: Int): Int = square / 8
    private fun distance(a: Int, b: Int): Int =
        max(abs(fileOf(a) - fileOf(b)), abs(rankOf(a) - rankOf(b)))

    private fun clamp1(value: Double): Double = max(-1.0, min(1.0, value))

    /** Port of `defensiveState(board, color)` — throws when either king is missing. */
    internal fun defensiveState(pieces: IntArray, color: Int): FusionDefensiveState {
        val graph = FusionBoardMatrix.attackCounts(pieces)
        val king = pieces.indexOf(if (color > 0) 6 else -6)
        val enemyKing = pieces.indexOf(if (color > 0) -6 else 6)
        if (king < 0 || enemyKing < 0) throw InvalidFusionPosition("Fusion personality requires both kings.")
        val ownOffset = if (color > 0) 0 else 64
        val enemyOffset = if (color > 0) 64 else 0

        var shelter = 0.0
        var pressure = 0
        val kingFile = fileOf(king)
        val kingRank = rankOf(king)
        for (x in max(0, kingFile - 1)..min(7, kingFile + 1)) {
            for (y in max(0, kingRank - 1)..min(7, kingRank + 1)) {
                if (graph[enemyOffset + y * 8 + x] > 0) pressure++
            }
            for (step in 1..2) {
                val y = kingRank + color * step
                if (y in 0..7 && pieces[y * 8 + x] == color) shelter += if (step == 1) 1.0 else 0.5
            }
        }

        var exposure = 0.0
        var material = 0
        for (square in 0 until 64) {
            val piece = pieces[square]
            val type = abs(piece)
            if (type in 2..5) material += FusionBoardMatrix.STYLE_PIECE_VALUES[type]
            if (piece != 0 && kotlin.math.sign(piece.toDouble()).toInt() == color && type != 6 &&
                graph[enemyOffset + square] > 0
            ) {
                val value = FusionBoardMatrix.STYLE_PIECE_VALUES[type]
                exposure += value * if (graph[ownOffset + square] > 0) 0.25 else 1.0
            }
        }
        val phase = min(1.0, material / 62.0)
        return FusionDefensiveState(king, enemyKing, shelter, pressure, exposure, phase)
    }

    /**
     * Port of `moveFeatures(fen, legal)`.
     *
     * [fen] supplies the fullmove clock (early-queen feature) and is validated by
     * the upstream matrix parser. [moves] are the legal moves to score — upstream
     * passes every legal move; callers may pass the policy subset because missing
     * features read as 0 exactly like the JavaScript `features[key] || 0`.
     */
    fun moveFeatures(fen: String, moves: List<ChessMove>): Map<String, FusionMoveFeatures> {
        val board = FusionBoardMatrix.matrixBoard(fen)
        val color = board.color
        val fullmove = fen.trim().split(" ")[5].toIntOrNull() ?: 1
        val before = defensiveState(board.pieces, color)
        val features = HashMap<String, FusionMoveFeatures>(moves.size * 2)

        for (move in moves) {
            val movingPiece = board.pieces[move.from.index]
            val movingType = FusionBoardMatrix.pieceTypeOf(movingPiece) ?: continue
            val captured = if (move.isEnPassant) {
                PieceType.PAWN
            } else {
                FusionBoardMatrix.pieceTypeOf(board.pieces[move.to.index])
            }
            val afterPieces = FusionBoardMatrix.matrixMove(board.pieces, move, color)
            val after = defensiveState(afterPieces, color)
            val enemyKing = after.enemyKing

            val advance = (rankOf(move.to.index) - rankOf(move.from.index)) * color
            val exchange = if (captured != null) {
                min(FusionBoardMatrix.STYLE_PIECE_VALUES[FusionBoardMatrix.typeCode(movingType)],
                    FusionBoardMatrix.STYLE_PIECE_VALUES[FusionBoardMatrix.typeCode(captured)]) / 9.0
            } else {
                0.0
            }
            val backRank = if (color > 0) 0 else 7
            val givesCheck = run {
                val graph = FusionBoardMatrix.attackCounts(afterPieces)
                val moverOffset = if (color > 0) 0 else 64
                graph[moverOffset + enemyKing] > 0
            }

            val values = HashMap<String, Double>(14)
            values["check"] = if (givesCheck) 1.0 else 0.0
            values["capture"] = if (captured != null) 1.0 else 0.0
            values["advance"] = clamp1(advance / 2.0)
            values["retreat"] = if (movingType != PieceType.PAWN && advance < 0) 1.0 else 0.0
            values["central"] = if (move.to.file in 2..5 && move.to.rank in 2..5) 1.0 else 0.0
            values["development"] = if (
                (movingType == PieceType.KNIGHT || movingType == PieceType.BISHOP) &&
                rankOf(move.from.index) == backRank && advance > 0
            ) 1.0 else 0.0
            values["earlyQueen"] = if (movingType == PieceType.QUEEN && fullmove <= 10) 1.0 else 0.0
            values["castle"] = if (move.isCastle) 1.0 else 0.0
            values["exchange"] = exchange
            values["queenTrade"] = if (movingType == PieceType.QUEEN && captured == PieceType.QUEEN) 1.0 else 0.0
            values["pawnStorm"] = if (movingType == PieceType.PAWN && advance > 0) {
                clamp1((distance(move.from.index, before.enemyKing) - distance(move.to.index, enemyKing)) / 2.0)
            } else {
                0.0
            }
            values["kingSafety"] = clamp1((before.pressure - after.pressure) / 3.0) * before.phase
            values["shelter"] = clamp1((after.shelter - before.shelter) / 2.0) * before.phase
            values["rescue"] = clamp1((before.exposure - after.exposure) / 5.0)
            features[move.uci.lowercase()] = FusionMoveFeatures(values)
        }
        return features
    }

    /**
     * Port of `personalityAdjustment(features, personality, strength, personalStyle)`:
     * bounded named-style bonus plus the individually seeded (±0.5) style, clamped
     * to ±2 overall. A style can multiply policy odds, never replace the policy.
     */
    fun personalityAdjustment(
        features: FusionMoveFeatures?,
        personality: FusionPersonality,
        strength: Int,
        personalStyle: Map<String, Double>
    ): Double {
        if (features == null) return 0.0
        var adjustment = 0.0
        for ((key, weight) in personality.style) {
            adjustment += weight * features[key]
        }
        adjustment = adjustment * strength / 100.0
        var individual = 0.0
        for ((key, weight) in personalStyle) {
            individual += weight * features[key]
        }
        individual = max(-0.5, min(0.5, individual))
        return max(-2.0, min(2.0, adjustment + individual))
    }
}

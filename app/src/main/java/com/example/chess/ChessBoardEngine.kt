package com.example.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs

@Immutable
data class ChessPosition(
    val board: Array<Piece?>,
    val sideToMove: PieceColor = PieceColor.WHITE,
    val castlingRights: String = "KQkq",
    val enPassantSquare: Square? = null,
    val halfMoveClock: Int = 0,
    val fullMoveNumber: Int = 1,
    val variant: ChessVariant = ChessVariant.STANDARD,
    val whiteChecksGiven: Int = 0,
    val blackChecksGiven: Int = 0,
    val whitePocket: List<PieceType> = emptyList(),
    val blackPocket: List<PieceType> = emptyList()
) {
    fun pieceAt(sq: Square): Piece? = board[sq.index]
    fun pieceAt(file: Int, rank: Int): Piece? =
        if (file in 0..7 && rank in 0..7) board[rank * 8 + file] else null

    fun toFen(): String {
        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = board[rank * 8 + file]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(p.fenChar())
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        sb.append(' ').append(sideToMove.fenChar())
        sb.append(' ').append(castlingRights.ifBlank { "-" })
        sb.append(' ').append(enPassantSquare?.algebraic ?: "-")
        sb.append(' ').append(halfMoveClock)
        sb.append(' ').append(fullMoveNumber)
        return sb.toString()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChessPosition) return false
        return board.contentEquals(other.board) &&
            sideToMove == other.sideToMove &&
            castlingRights == other.castlingRights &&
            enPassantSquare == other.enPassantSquare &&
            variant == other.variant &&
            whiteChecksGiven == other.whiteChecksGiven &&
            blackChecksGiven == other.blackChecksGiven
    }

    override fun hashCode(): Int {
        var r = board.contentHashCode()
        r = 31 * r + sideToMove.hashCode()
        r = 31 * r + castlingRights.hashCode()
        r = 31 * r + variant.hashCode()
        return r
    }
}

object ChessBoardEngine {
    const val STANDARD_START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    const val HORDE_START_FEN = "rnbqkbnr/pppppppp/8/1PP2PP1/PPPPPPPP/PPPPPPPP/PPPPPPPP/PPPPPPPP w kq - 0 1"
    const val RACING_KINGS_START_FEN = "8/8/8/8/8/8/krbnNBRK/qrbnNBRQ w - - 0 1"

    fun initialPosition(variant: ChessVariant = ChessVariant.STANDARD): ChessPosition {
        val fen = when (variant) {
            ChessVariant.HORDE -> HORDE_START_FEN
            ChessVariant.RACING_KINGS -> RACING_KINGS_START_FEN
            ChessVariant.CHESS960 -> generateChess960Fen()
            else -> STANDARD_START_FEN
        }
        return fromFen(fen, variant)
    }

    private fun generateChess960Fen(): String {
        val backRank = CharArray(8) { ' ' }
        val evenFiles = listOf(0, 2, 4, 6)
        val oddFiles = listOf(1, 3, 5, 7)
        backRank[evenFiles.random()] = 'b'
        backRank[oddFiles.random()] = 'b'
        val empty1 = (0..7).filter { backRank[it] == ' ' }.toMutableList()
        val qIdx = empty1.random(); backRank[qIdx] = 'q'; empty1.remove(qIdx)
        val n1 = empty1.random(); backRank[n1] = 'n'; empty1.remove(n1)
        val n2 = empty1.random(); backRank[n2] = 'n'; empty1.remove(n2)
        empty1.sort()
        backRank[empty1[0]] = 'r'
        backRank[empty1[1]] = 'k'
        backRank[empty1[2]] = 'r'
        val black = String(backRank)
        val white = black.uppercase()
        return "$black/pppppppp/8/8/8/8/PPPPPPPP/$white w KQkq - 0 1"
    }

    fun fromFen(fen: String, variant: ChessVariant = ChessVariant.STANDARD): ChessPosition {
        val parts = fen.trim().split(Regex("\\s+"))
        val board = arrayOfNulls<Piece>(64)
        val rows = parts.getOrNull(0)?.split('/') ?: emptyList()
        for (rowIdx in rows.indices) {
            if (rowIdx >= 8) break
            val rank = 7 - rowIdx
            var file = 0
            for (ch in rows[rowIdx]) {
                if (ch.isDigit()) {
                    file += ch - '0'
                } else if (file < 8) {
                    val piece = Piece.fromFenChar(ch)
                    if (piece != null) board[rank * 8 + file] = piece
                    file++
                }
            }
        }
        val side = if (parts.getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
        val castling = parts.getOrNull(2)?.takeIf { it != "-" } ?: ""
        val ep = parts.getOrNull(3)?.takeIf { it != "-" }?.let { Square.fromAlgebraic(it) }
        val half = parts.getOrNull(4)?.toIntOrNull() ?: 0
        val full = parts.getOrNull(5)?.toIntOrNull() ?: 1
        return ChessPosition(
            board = board,
            sideToMove = side,
            castlingRights = castling,
            enPassantSquare = ep,
            halfMoveClock = half,
            fullMoveNumber = full,
            variant = variant
        )
    }

    fun generateLegalMoves(pos: ChessPosition): List<ChessMove> {
        val pseudo = generatePseudoLegalMoves(pos)
        if (pos.variant == ChessVariant.ANTICHESS) {
            val captures = pseudo.filter { m ->
                pos.pieceAt(m.to) != null || m.isEnPassant
            }
            return captures.ifEmpty { pseudo }
        }
        return pseudo.filter { move ->
            val next = applyMoveUnchecked(pos, move)
            val movingColor = pos.sideToMove
            if (pos.variant == ChessVariant.ATOMIC) {
                val ownKingExists = findKing(next, movingColor) != null
                val oppKingExists = findKing(next, movingColor.opposite()) != null
                ownKingExists && (!oppKingExists || !isKingInCheck(next, movingColor))
            } else if (pos.variant == ChessVariant.RACING_KINGS) {
                !isKingInCheck(next, movingColor) && !isKingInCheck(next, movingColor.opposite())
            } else {
                !isKingInCheck(next, movingColor)
            }
        }
    }

    private fun generatePseudoLegalMoves(pos: ChessPosition): List<ChessMove> {
        val moves = ArrayList<ChessMove>(48)
        val side = pos.sideToMove
        val dir = if (side == PieceColor.WHITE) 1 else -1
        val startRank = if (side == PieceColor.WHITE) 1 else 6
        val promoRank = if (side == PieceColor.WHITE) 7 else 0

        for (idx in 0 until 64) {
            val piece = pos.board[idx] ?: continue
            if (piece.color != side) continue
            val from = Square.fromIndex(idx)
            when (piece.type) {
                PieceType.PAWN -> {
                    val r1 = from.rank + dir
                    if (r1 in 0..7 && pos.pieceAt(from.file, r1) == null) {
                        addPawnMove(moves, from, Square(from.file, r1), promoRank, pos.variant)
                        val r2 = from.rank + 2 * dir
                        if ((from.rank == startRank || (pos.variant == ChessVariant.HORDE && side == PieceColor.WHITE && from.rank == 0))
                            && r2 in 0..7 && pos.pieceAt(from.file, r2) == null
                        ) {
                            moves.add(ChessMove(from, Square(from.file, r2)))
                        }
                    }
                    for (df in listOf(-1, 1)) {
                        val nf = from.file + df
                        if (nf in 0..7 && r1 in 0..7) {
                            val target = Square(nf, r1)
                            val occupant = pos.pieceAt(target)
                            if (occupant != null && occupant.color != side) {
                                addPawnMove(moves, from, target, promoRank, pos.variant)
                            } else if (pos.enPassantSquare == target) {
                                moves.add(ChessMove(from, target, isEnPassant = true))
                            }
                        }
                    }
                }
                PieceType.KNIGHT -> {
                    val deltas = arrayOf(
                        -2 to -1, -2 to 1, -1 to -2, -1 to 2,
                        1 to -2, 1 to 2, 2 to -1, 2 to 1
                    )
                    for ((df, dr) in deltas) {
                        val nf = from.file + df
                        val nr = from.rank + dr
                        if (nf in 0..7 && nr in 0..7) {
                            val occ = pos.pieceAt(nf, nr)
                            if (occ == null || occ.color != side) {
                                moves.add(ChessMove(from, Square(nf, nr)))
                            }
                        }
                    }
                }
                PieceType.BISHOP -> addSlidingMoves(pos, from, side, moves, arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1))
                PieceType.ROOK -> addSlidingMoves(pos, from, side, moves, arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1))
                PieceType.QUEEN -> addSlidingMoves(
                    pos, from, side, moves,
                    arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1)
                )
                PieceType.KING -> {
                    for (df in -1..1) {
                        for (dr in -1..1) {
                            if (df == 0 && dr == 0) continue
                            val nf = from.file + df
                            val nr = from.rank + dr
                            if (nf in 0..7 && nr in 0..7) {
                                val occ = pos.pieceAt(nf, nr)
                                if (occ == null || occ.color != side) {
                                    moves.add(ChessMove(from, Square(nf, nr)))
                                }
                            }
                        }
                    }
                    if (pos.variant != ChessVariant.ANTICHESS && pos.variant != ChessVariant.RACING_KINGS) {
                        val homeRank = if (side == PieceColor.WHITE) 0 else 7
                        if (from.rank == homeRank && !isKingInCheck(pos, side)) {
                            val ksFlag = if (side == PieceColor.WHITE) 'K' else 'k'
                            val qsFlag = if (side == PieceColor.WHITE) 'Q' else 'q'
                            val is960 = pos.variant == ChessVariant.CHESS960

                            if (pos.castlingRights.contains(ksFlag)) {
                                val rookFile = if (!is960) {
                                    if (from.file == 4 && pos.pieceAt(7, homeRank) == Piece(side, PieceType.ROOK)) 7 else -1
                                } else {
                                    (7 downTo from.file + 1).firstOrNull { f ->
                                        pos.pieceAt(f, homeRank) == Piece(side, PieceType.ROOK)
                                    } ?: -1
                                }
                                if (rookFile != -1) {
                                    val kingTarget = 6
                                    val rookTarget = 5
                                    val minClear = minOf(from.file, kingTarget, rookFile, rookTarget)
                                    val maxClear = maxOf(from.file, kingTarget, rookFile, rookTarget)
                                    val pathClear = (minClear..maxClear).all { f ->
                                        f == from.file || f == rookFile || pos.pieceAt(f, homeRank) == null
                                    }
                                    val kingStep = if (from.file <= kingTarget) from.file..kingTarget else kingTarget..from.file
                                    val kingSafe = kingStep.all { f ->
                                        !isSquareAttacked(pos, Square(f, homeRank), side.opposite())
                                    }
                                    if (pathClear && kingSafe) {
                                        moves.add(
                                            ChessMove(
                                                from = from,
                                                to = Square(kingTarget, homeRank),
                                                isCastle = true,
                                                castleRookFromFile = rookFile
                                            )
                                        )
                                    }
                                }
                            }

                            if (pos.castlingRights.contains(qsFlag)) {
                                val rookFile = if (!is960) {
                                    if (from.file == 4 && pos.pieceAt(0, homeRank) == Piece(side, PieceType.ROOK)) 0 else -1
                                } else {
                                    (0 until from.file).firstOrNull { f ->
                                        pos.pieceAt(f, homeRank) == Piece(side, PieceType.ROOK)
                                    } ?: -1
                                }
                                if (rookFile != -1) {
                                    val kingTarget = 2
                                    val rookTarget = 3
                                    val minClear = minOf(from.file, kingTarget, rookFile, rookTarget)
                                    val maxClear = maxOf(from.file, kingTarget, rookFile, rookTarget)
                                    val pathClear = (minClear..maxClear).all { f ->
                                        f == from.file || f == rookFile || pos.pieceAt(f, homeRank) == null
                                    }
                                    val kingStep = if (from.file <= kingTarget) from.file..kingTarget else kingTarget..from.file
                                    val kingSafe = kingStep.all { f ->
                                        !isSquareAttacked(pos, Square(f, homeRank), side.opposite())
                                    }
                                    if (pathClear && kingSafe) {
                                        moves.add(
                                            ChessMove(
                                                from = from,
                                                to = Square(kingTarget, homeRank),
                                                isCastle = true,
                                                castleRookFromFile = rookFile
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pos.variant == ChessVariant.CRAZYHOUSE) {
            val pocket = if (side == PieceColor.WHITE) pos.whitePocket else pos.blackPocket
            for (pt in pocket.distinct()) {
                for (idx in 0 until 64) {
                    if (pos.board[idx] != null) continue
                    val sq = Square.fromIndex(idx)
                    if (pt == PieceType.PAWN && (sq.rank == 0 || sq.rank == 7)) continue
                    moves.add(ChessMove(from = sq, to = sq, dropPiece = pt))
                }
            }
        }
        return moves
    }

    private fun addPawnMove(
        moves: MutableList<ChessMove>,
        from: Square,
        to: Square,
        promoRank: Int,
        variant: ChessVariant
    ) {
        if (to.rank == promoRank) {
            moves.add(ChessMove(from, to, PieceType.QUEEN))
            moves.add(ChessMove(from, to, PieceType.ROOK))
            moves.add(ChessMove(from, to, PieceType.BISHOP))
            moves.add(ChessMove(from, to, PieceType.KNIGHT))
            if (variant == ChessVariant.ANTICHESS) {
                moves.add(ChessMove(from, to, PieceType.KING))
            }
        } else {
            moves.add(ChessMove(from, to))
        }
    }

    private fun addSlidingMoves(
        pos: ChessPosition,
        from: Square,
        side: PieceColor,
        moves: MutableList<ChessMove>,
        dirs: Array<Pair<Int, Int>>
    ) {
        for ((df, dr) in dirs) {
            var nf = from.file + df
            var nr = from.rank + dr
            while (nf in 0..7 && nr in 0..7) {
                val occ = pos.pieceAt(nf, nr)
                if (occ == null) {
                    moves.add(ChessMove(from, Square(nf, nr)))
                } else {
                    if (occ.color != side) moves.add(ChessMove(from, Square(nf, nr)))
                    break
                }
                nf += df
                nr += dr
            }
        }
    }

    fun applyMove(pos: ChessPosition, move: ChessMove): ChessPosition? {
        val legal = generateLegalMoves(pos).firstOrNull {
            it.from == move.from && it.to == move.to &&
                (move.promotion == null || it.promotion == move.promotion) &&
                it.dropPiece == move.dropPiece
        } ?: return null
        return applyMoveUnchecked(pos, legal)
    }

    fun applyMoveUnchecked(pos: ChessPosition, move: ChessMove): ChessPosition {
        val newBoard = pos.board.copyOf()
        val side = pos.sideToMove
        var newCastling = pos.castlingRights
        var newEp: Square? = null
        var newHalf = pos.halfMoveClock + 1
        var whitePocket = pos.whitePocket
        var blackPocket = pos.blackPocket

        if (move.dropPiece != null) {
            newBoard[move.to.index] = Piece(side, move.dropPiece)
            if (side == PieceColor.WHITE) {
                whitePocket = whitePocket.toMutableList().apply { remove(move.dropPiece) }
            } else {
                blackPocket = blackPocket.toMutableList().apply { remove(move.dropPiece) }
            }
        } else {
            val moving = newBoard[move.from.index] ?: return pos
            if (move.isCastle) {
                val rank = move.from.rank
                val rookFromFile = move.castleRookFromFile ?: if (move.to.file == 6) 7 else 0
                val rookTargetFile = if (move.to.file == 6) 5 else 3
                val rookPiece = newBoard[rank * 8 + rookFromFile]
                newBoard[move.from.index] = null
                if (rookFromFile in 0..7) newBoard[rank * 8 + rookFromFile] = null
                newBoard[rank * 8 + move.to.file] = moving
                if (rookPiece != null) newBoard[rank * 8 + rookTargetFile] = rookPiece
            } else {
                val captured = newBoard[move.to.index]
                newBoard[move.from.index] = null

                var epCapturedPiece: Piece? = null
                if (move.isEnPassant) {
                    val capRank = if (side == PieceColor.WHITE) move.to.rank - 1 else move.to.rank + 1
                    epCapturedPiece = newBoard[capRank * 8 + move.to.file]
                    newBoard[capRank * 8 + move.to.file] = null
                    newHalf = 0
                }

                val placed = if (move.promotion != null) Piece(side, move.promotion) else moving
                newBoard[move.to.index] = placed

                val effectiveCaptured = captured ?: epCapturedPiece
                if (effectiveCaptured != null) {
                    newHalf = 0
                    if (pos.variant == ChessVariant.CRAZYHOUSE && effectiveCaptured.type != PieceType.KING) {
                        if (side == PieceColor.WHITE) whitePocket = whitePocket + effectiveCaptured.type
                        else blackPocket = blackPocket + effectiveCaptured.type
                    }
                    if (pos.variant == ChessVariant.ATOMIC) {
                        newBoard[move.to.index] = null
                        for (df in -1..1) {
                            for (dr in -1..1) {
                                val nf = move.to.file + df
                                val nr = move.to.rank + dr
                                if (nf in 0..7 && nr in 0..7) {
                                    val blastPiece = newBoard[nr * 8 + nf]
                                    if (blastPiece != null && blastPiece.type != PieceType.PAWN) {
                                        newBoard[nr * 8 + nf] = null
                                    }
                                }
                            }
                        }
                    }
                }

                if (moving.type == PieceType.PAWN) {
                    newHalf = 0
                    if (abs(move.to.rank - move.from.rank) == 2) {
                        newEp = Square(move.from.file, (move.from.rank + move.to.rank) / 2)
                    }
                }
            }

            if (moving.type == PieceType.KING) {
                newCastling = if (side == PieceColor.WHITE) newCastling.replace("K", "").replace("Q", "")
                else newCastling.replace("k", "").replace("q", "")
            }
            if (move.from == Square(0, 0) || move.to == Square(0, 0)) newCastling = newCastling.replace("Q", "")
            if (move.from == Square(7, 0) || move.to == Square(7, 0)) newCastling = newCastling.replace("K", "")
            if (move.from == Square(0, 7) || move.to == Square(0, 7)) newCastling = newCastling.replace("q", "")
            if (move.from == Square(7, 7) || move.to == Square(7, 7)) newCastling = newCastling.replace("k", "")
        }

        val nextPos = ChessPosition(
            board = newBoard,
            sideToMove = side.opposite(),
            castlingRights = newCastling,
            enPassantSquare = newEp,
            halfMoveClock = newHalf,
            fullMoveNumber = if (side == PieceColor.BLACK) pos.fullMoveNumber + 1 else pos.fullMoveNumber,
            variant = pos.variant,
            whiteChecksGiven = pos.whiteChecksGiven,
            blackChecksGiven = pos.blackChecksGiven,
            whitePocket = whitePocket,
            blackPocket = blackPocket
        )
        val gaveCheck = isKingInCheck(nextPos, side.opposite())
        return if (gaveCheck && pos.variant == ChessVariant.THREE_CHECK) {
            if (side == PieceColor.WHITE) nextPos.copy(whiteChecksGiven = pos.whiteChecksGiven + 1)
            else nextPos.copy(blackChecksGiven = pos.blackChecksGiven + 1)
        } else {
            nextPos
        }
    }

    fun findKing(pos: ChessPosition, color: PieceColor): Square? {
        for (idx in 0 until 64) {
            val p = pos.board[idx]
            if (p != null && p.color == color && p.type == PieceType.KING) return Square.fromIndex(idx)
        }
        return null
    }

    fun isKingInCheck(pos: ChessPosition, color: PieceColor): Boolean {
        val kingSq = findKing(pos, color) ?: return false
        return isSquareAttacked(pos, kingSq, color.opposite())
    }

    fun isSquareAttacked(pos: ChessPosition, target: Square, byColor: PieceColor): Boolean {
        return countAttackers(pos, target, byColor) > 0
    }

    fun countAttackers(pos: ChessPosition, target: Square, byColor: PieceColor): Int {
        var count = 0
        val pawnRank = if (byColor == PieceColor.WHITE) target.rank - 1 else target.rank + 1
        if (pawnRank in 0..7) {
            for (df in listOf(-1, 1)) {
                val pf = target.file + df
                if (pf in 0..7) {
                    val p = pos.pieceAt(pf, pawnRank)
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) count++
                }
            }
        }
        val knightDeltas = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
        for ((df, dr) in knightDeltas) {
            val p = pos.pieceAt(target.file + df, target.rank + dr)
            if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) count++
        }
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val p = pos.pieceAt(target.file + df, target.rank + dr)
                if (p != null && p.color == byColor && p.type == PieceType.KING) count++
            }
        }
        for ((df, dr) in arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)) {
            var nf = target.file + df
            var nr = target.rank + dr
            while (nf in 0..7 && nr in 0..7) {
                val p = pos.pieceAt(nf, nr)
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) count++
                    break
                }
                nf += df; nr += dr
            }
        }
        for ((df, dr) in arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
            var nf = target.file + df
            var nr = target.rank + dr
            while (nf in 0..7 && nr in 0..7) {
                val p = pos.pieceAt(nf, nr)
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) count++
                    break
                }
                nf += df; nr += dr
            }
        }
        return count
    }

    fun computeSquareControlHeatmap(pos: ChessPosition, perspective: PieceColor): Map<Int, SquareControlStatus> {
        val result = HashMap<Int, SquareControlStatus>(64)
        for (idx in 0 until 64) {
            val sq = Square.fromIndex(idx)
            val friendly = countAttackers(pos, sq, perspective)
            val enemy = countAttackers(pos, sq, perspective.opposite())
            result[idx] = when {
                friendly == 0 && enemy == 0 -> SquareControlStatus.NEUTRAL
                friendly > enemy -> SquareControlStatus.SAFE
                enemy > friendly -> SquareControlStatus.ENEMY_CONTROLLED
                else -> SquareControlStatus.CONTESTED
            }
        }
        return result
    }

    fun computeCapturedDelta(pos: ChessPosition): CapturedDelta {
        val startCounts = mapOf(
            PieceType.PAWN to 8,
            PieceType.KNIGHT to 2,
            PieceType.BISHOP to 2,
            PieceType.ROOK to 2,
            PieceType.QUEEN to 1
        )
        val wCounts = HashMap<PieceType, Int>()
        val bCounts = HashMap<PieceType, Int>()
        var wMat = 0
        var bMat = 0
        for (p in pos.board) {
            if (p == null || p.type == PieceType.KING) continue
            if (p.color == PieceColor.WHITE) {
                wCounts[p.type] = (wCounts[p.type] ?: 0) + 1
                wMat += p.type.valueCp
            } else {
                bCounts[p.type] = (bCounts[p.type] ?: 0) + 1
                bMat += p.type.valueCp
            }
        }
        val whiteCaptured = mutableListOf<PieceType>()
        val blackCaptured = mutableListOf<PieceType>()
        for ((pt, expected) in startCounts) {
            val missingBlack = (expected - (bCounts[pt] ?: 0)).coerceAtLeast(0)
            repeat(missingBlack) { whiteCaptured.add(pt) }
            val missingWhite = (expected - (wCounts[pt] ?: 0)).coerceAtLeast(0)
            repeat(missingWhite) { blackCaptured.add(pt) }
        }
        return CapturedDelta(
            whiteCaptured = whiteCaptured,
            blackCaptured = blackCaptured,
            materialAdvantageWhite = (wMat - bMat) / 100
        )
    }

    fun moveToSan(pos: ChessPosition, move: ChessMove): String {
        if (move.dropPiece != null) {
            val pSym = if (move.dropPiece == PieceType.PAWN) "" else move.dropPiece.symbol.uppercase()
            return "$pSym@${move.to.algebraic}"
        }
        val piece = pos.pieceAt(move.from) ?: return move.uci
        if (move.isCastle) return if (move.to.file == 6) "O-O" else "O-O-O"

        val isCapture = pos.pieceAt(move.to) != null || move.isEnPassant
        val sb = StringBuilder()
        if (piece.type != PieceType.PAWN) {
            sb.append(piece.type.symbol.uppercaseChar())
            val ambiguous = generateLegalMoves(pos).filter {
                it.from != move.from && it.to == move.to && pos.pieceAt(it.from)?.type == piece.type
            }
            if (ambiguous.isNotEmpty()) {
                val sameFile = ambiguous.any { it.from.file == move.from.file }
                val sameRank = ambiguous.any { it.from.rank == move.from.rank }
                if (!sameFile) sb.append('a' + move.from.file)
                else if (!sameRank) sb.append(move.from.rank + 1)
                else sb.append(move.from.algebraic)
            }
        } else if (isCapture) {
            sb.append('a' + move.from.file)
        }
        if (isCapture) sb.append('x')
        sb.append(move.to.algebraic)
        if (move.promotion != null) sb.append('=').append(move.promotion.symbol.uppercaseChar())

        val next = applyMoveUnchecked(pos, move)
        if (isKingInCheck(next, next.sideToMove)) {
            val nextLegal = generateLegalMoves(next)
            sb.append(if (nextLegal.isEmpty()) '#' else '+')
        }
        return sb.toString()
    }

    fun sanToSpoken(san: String): String {
        if (san == "O-O") return "Castles kingside"
        if (san == "O-O-O") return "Castles queenside"
        val clean = san.trim()
        if (clean.isEmpty()) return ""
        val sb = StringBuilder()
        var idx = 0
        when (clean[0]) {
            'N' -> { sb.append("Knight "); idx = 1 }
            'B' -> { sb.append("Bishop "); idx = 1 }
            'R' -> { sb.append("Rook "); idx = 1 }
            'Q' -> { sb.append("Queen "); idx = 1 }
            'K' -> { sb.append("King "); idx = 1 }
            else -> sb.append("Pawn ")
        }
        val body = clean.substring(idx).replace("+", "").replace("#", "")
        if (body.contains('@')) {
            val sq = body.substringAfter('@')
            sb.append("drops on ").append(sq)
        } else if (body.contains('x')) {
            val target = body.substringAfter('x').substringBefore('=')
            sb.append("takes ").append(target)
        } else {
            val target = body.substringBefore('=').takeLast(2)
            sb.append("to ").append(target)
        }
        if (body.contains('=')) {
            val promo = PieceType.fromChar(body.substringAfter('=').firstOrNull() ?: 'q')?.spokenName ?: "Queen"
            sb.append(" promotes to ").append(promo)
        }
        if (clean.endsWith("#")) sb.append(" checkmate")
        else if (clean.endsWith("+")) sb.append(" check")
        return sb.toString().trim()
    }

    fun classifyMoveQuality(evalDeltaForMoverCp: Int, isTopEngineMove: Boolean, isBook: Boolean = false): MoveQuality {
        if (isBook) return MoveQuality.BOOK
        return when {
            isTopEngineMove && evalDeltaForMoverCp >= 160 -> MoveQuality.BRILLIANT
            isTopEngineMove || evalDeltaForMoverCp >= -15 -> MoveQuality.BEST
            evalDeltaForMoverCp >= -40 -> MoveQuality.EXCELLENT
            evalDeltaForMoverCp >= -75 -> MoveQuality.GOOD
            evalDeltaForMoverCp >= -135 -> MoveQuality.INACCURACY
            evalDeltaForMoverCp >= -250 -> MoveQuality.MISTAKE
            else -> MoveQuality.BLUNDER
        }
    }

    fun extractTacticalMotifs(pos: ChessPosition, bestMove: ChessMove?): Pair<List<String>, String> {
        val motifs = linkedSetOf<String>()
        val side = pos.sideToMove
        val opp = side.opposite()

        if (bestMove != null) {
            val next = applyMoveUnchecked(pos, bestMove)
            val movedPiece = next.pieceAt(bestMove.to)
            val gaveCheck = isKingInCheck(next, opp)
            if (gaveCheck) motifs.add("exposed_king")

            if (movedPiece != null) {
                var valuableTargets = 0
                val attackMoves = generatePseudoLegalMoves(next.copy(sideToMove = side))
                    .filter { it.from == bestMove.to }
                for (am in attackMoves) {
                    val victim = next.pieceAt(am.to)
                    if (victim != null && victim.color == opp && victim.type.valueCp >= PieceType.KNIGHT.valueCp) {
                        valuableTargets++
                    }
                }
                if (valuableTargets >= 2) motifs.add("fork")
            }

            val victim = pos.pieceAt(bestMove.to)
            if (victim != null) {
                val defenders = countAttackers(pos, bestMove.to, opp)
                if (defenders == 0) motifs.add("hanging_piece")
                else if (victim.type.valueCp > (pos.pieceAt(bestMove.from)?.type?.valueCp ?: 0)) {
                    motifs.add("winning_exchange")
                }
            }

            if (movedPiece?.type == PieceType.PAWN) {
                val promoDist = if (side == PieceColor.WHITE) 7 - bestMove.to.rank else bestMove.to.rank
                if (promoDist <= 2) motifs.add("passed_pawn")
            }

            if (bestMove.to.file in 3..4 && bestMove.to.rank in 3..4) {
                motifs.add("center_control")
            }

            val oppBackRank = if (opp == PieceColor.WHITE) 0 else 7
            if (bestMove.to.rank == oppBackRank && (movedPiece?.type == PieceType.ROOK || movedPiece?.type == PieceType.QUEEN)) {
                motifs.add("back_rank_threat")
            }
        }

        val oppPos = pos.copy(sideToMove = opp, enPassantSquare = null)
        val oppMoves = generateLegalMoves(oppPos)
        var topThreatMove: ChessMove? = null
        var topThreatScore = 0
        for (om in oppMoves) {
            val victim = oppPos.pieceAt(om.to)
            var s = victim?.type?.valueCp ?: 0
            val afterOpp = applyMoveUnchecked(oppPos, om)
            if (isKingInCheck(afterOpp, side)) s += 180
            if (s > topThreatScore) {
                topThreatScore = s
                topThreatMove = om
            }
        }
        val threatText = if (topThreatMove != null && topThreatScore >= 180) {
            val san = moveToSan(oppPos, topThreatMove)
            "${opp.displayName()} threatens ${sanToSpoken(san)}"
        } else {
            ""
        }

        if (motifs.isEmpty()) motifs.add("positional_improvement")
        return motifs.toList() to threatText
    }

    fun evaluateGameStatus(pos: ChessPosition, positionHistory: List<ChessPosition>): GameStatus {
        val side = pos.sideToMove

        when (pos.variant) {
            ChessVariant.THREE_CHECK -> {
                if (pos.whiteChecksGiven >= 3) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins by Three-Check!", "1-0")
                }
                if (pos.blackChecksGiven >= 3) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins by Three-Check!", "0-1")
                }
            }
            ChessVariant.KING_OF_THE_HILL -> {
                val center = setOf(Square(3, 3), Square(4, 3), Square(3, 4), Square(4, 4))
                val wk = findKing(pos, PieceColor.WHITE)
                val bk = findKing(pos, PieceColor.BLACK)
                if (wk in center) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins — King of the Hill!", "1-0")
                }
                if (bk in center) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins — King of the Hill!", "0-1")
                }
            }
            ChessVariant.ATOMIC -> {
                val wk = findKing(pos, PieceColor.WHITE)
                val bk = findKing(pos, PieceColor.BLACK)
                if (wk == null && bk != null) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins — White King detonated!", "0-1")
                }
                if (bk == null && wk != null) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins — Black King detonated!", "1-0")
                }
            }
            ChessVariant.HORDE -> {
                val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                if (whitePieces == 0) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins — Horde eliminated!", "0-1")
                }
            }
            ChessVariant.ANTICHESS -> {
                val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                val blackPieces = pos.board.count { it?.color == PieceColor.BLACK }
                if (whitePieces == 0) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins Antichess!", "1-0")
                }
                if (blackPieces == 0) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins Antichess!", "0-1")
                }
            }
            ChessVariant.RACING_KINGS -> {
                val wk = findKing(pos, PieceColor.WHITE)
                val bk = findKing(pos, PieceColor.BLACK)
                val wOn8 = wk?.rank == 7
                val bOn8 = bk?.rank == 7
                if (wOn8 && bOn8) {
                    return GameStatus(GameTermination.VARIANT_DRAW, null, "Draw — Both Kings reached the 8th rank!", "1/2-1/2")
                }
                if (bOn8) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins Racing Kings!", "0-1")
                }
                if (wOn8 && side == PieceColor.WHITE) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins Racing Kings!", "1-0")
                }
            }
            else -> Unit
        }

        val legal = generateLegalMoves(pos)
        if (legal.isEmpty()) {
            if (pos.variant == ChessVariant.ANTICHESS) {
                val winResult = if (side == PieceColor.WHITE) "1-0" else "0-1"
                return GameStatus(GameTermination.VARIANT_WIN, side, "${side.displayName()} wins Antichess (no legal moves)!", winResult)
            }
            val inCheck = isKingInCheck(pos, side)
            return if (inCheck) {
                val winner = side.opposite()
                val res = if (winner == PieceColor.WHITE) "1-0" else "0-1"
                GameStatus(GameTermination.CHECKMATE, winner, "Checkmate — ${winner.displayName()} wins!", res)
            } else {
                GameStatus(GameTermination.STALEMATE, null, "Draw by Stalemate", "1/2-1/2")
            }
        }

        if (pos.halfMoveClock >= 100) {
            return GameStatus(GameTermination.FIFTY_MOVE_RULE, null, "Draw by 50-move rule", "1/2-1/2")
        }

        val currentKey = repetitionKey(pos)
        val priorMatches = positionHistory.count { repetitionKey(it) == currentKey }
        if (priorMatches >= 2) {
            return GameStatus(GameTermination.THREEFOLD_REPETITION, null, "Draw by threefold repetition", "1/2-1/2")
        }

        if ((pos.variant == ChessVariant.STANDARD || pos.variant == ChessVariant.CHESS960) && isInsufficientMaterial(pos)) {
            return GameStatus(GameTermination.INSUFFICIENT_MATERIAL, null, "Draw by insufficient material", "1/2-1/2")
        }

        return GameStatus()
    }

    private fun repetitionKey(pos: ChessPosition): String {
        val parts = pos.toFen().split(' ')
        return if (parts.size >= 4) "${parts[0]} ${parts[1]} ${parts[2]} ${parts[3]}" else pos.toFen()
    }

    private fun isInsufficientMaterial(pos: ChessPosition): Boolean {
        val nonKings = mutableListOf<Pair<Square, Piece>>()
        for (idx in 0 until 64) {
            val p = pos.board[idx] ?: continue
            if (p.type != PieceType.KING) nonKings.add(Square.fromIndex(idx) to p)
        }
        if (nonKings.isEmpty()) return true
        if (nonKings.size == 1) {
            val t = nonKings[0].second.type
            return t == PieceType.KNIGHT || t == PieceType.BISHOP
        }
        if (nonKings.size == 2 && nonKings.all { it.second.type == PieceType.BISHOP }) {
            val sameColorSq = ((nonKings[0].first.file + nonKings[0].first.rank) % 2) ==
                ((nonKings[1].first.file + nonKings[1].first.rank) % 2)
            return sameColorSq
        }
        return false
    }

    fun buildPgn(
        moves: List<MoveRecord>,
        variant: ChessVariant = ChessVariant.STANDARD,
        result: String = "*",
        whiteName: String = "Player",
        blackName: String = "Opponent"
    ): String {
        val sb = StringBuilder()
        sb.appendLine("[Event \"A.C.A.S Mobile Study\"]")
        sb.appendLine("[Variant \"${variant.displayName}\"]")
        sb.appendLine("[White \"$whiteName\"]")
        sb.appendLine("[Black \"$blackName\"]")
        sb.appendLine("[Result \"$result\"]")
        sb.appendLine()
        moves.forEachIndexed { idx, rec ->
            if (idx % 2 == 0) sb.append("${idx / 2 + 1}. ")
            sb.append(rec.san).append(' ')
        }
        sb.append(result)
        return sb.toString().trim()
    }
}

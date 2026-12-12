package com.example.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.random.Random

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
    val blackPocket: List<PieceType> = emptyList(),
    // False when an imported variant FEN omitted state that cannot be inferred.
    val externalStateComplete: Boolean = true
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
                    if (variant == ChessVariant.CRAZYHOUSE && p.promoted) sb.append('~')
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        if (variant == ChessVariant.CRAZYHOUSE) {
            sb.append('[')
            whitePocket.forEach { sb.append(it.symbol.uppercaseChar()) }
            blackPocket.forEach { sb.append(it.symbol) }
            sb.append(']')
        }
        sb.append(' ').append(sideToMove.fenChar())
        sb.append(' ').append(castlingRights.ifBlank { "-" })
        sb.append(' ').append(enPassantSquare?.algebraic ?: "-")
        if (variant == ChessVariant.THREE_CHECK) {
            sb.append(' ').append((3 - whiteChecksGiven).coerceIn(0, 3))
                .append('+').append((3 - blackChecksGiven).coerceIn(0, 3))
        }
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
            halfMoveClock == other.halfMoveClock && fullMoveNumber == other.fullMoveNumber &&
            externalStateComplete == other.externalStateComplete &&
            variant == other.variant &&
            whiteChecksGiven == other.whiteChecksGiven &&
            blackChecksGiven == other.blackChecksGiven &&
            whitePocket == other.whitePocket && blackPocket == other.blackPocket
    }

    override fun hashCode(): Int {
        var r = board.contentHashCode()
        r = 31 * r + sideToMove.hashCode()
        r = 31 * r + castlingRights.hashCode()
        r = 31 * r + (enPassantSquare?.hashCode() ?: 0)
        r = 31 * r + halfMoveClock
        r = 31 * r + fullMoveNumber
        r = 31 * r + variant.hashCode()
        r = 31 * r + whiteChecksGiven
        r = 31 * r + blackChecksGiven
        r = 31 * r + whitePocket.hashCode()
        r = 31 * r + blackPocket.hashCode()
        r = 31 * r + externalStateComplete.hashCode()
        return r
    }
}

object ChessBoardEngine {
    const val STANDARD_START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    const val HORDE_START_FEN = "rnbqkbnr/pppppppp/8/1PP2PP1/PPPPPPPP/PPPPPPPP/PPPPPPPP/PPPPPPPP w kq - 0 1"
    const val RACING_KINGS_START_FEN = "8/8/8/8/8/8/krbnNBRK/qrbnNBRQ w - - 0 1"

    /** Scharnagl index of the standard back rank (RNBQKBNR) among the 960 start positions. */
    const val CHESS960_STANDARD_INDEX = 518

    /**
     * Start position for [variant]. Chess960 uses [chess960Index] (0..959, Scharnagl numbering)
     * when given, so the same index always rebuilds the same position; otherwise a random index.
     */
    fun initialPosition(variant: ChessVariant = ChessVariant.STANDARD, chess960Index: Int? = null): ChessPosition {
        val fen = when (variant) {
            ChessVariant.HORDE -> HORDE_START_FEN
            ChessVariant.RACING_KINGS -> RACING_KINGS_START_FEN
            ChessVariant.CHESS960 -> chess960StartFen(chess960Index ?: Random.nextInt(960))
            ChessVariant.CRAZYHOUSE -> STANDARD_START_FEN.replace(" w ", "[] w ")
            ChessVariant.THREE_CHECK -> STANDARD_START_FEN.replace(" - 0 1", " - 3+3 0 1")
            else -> STANDARD_START_FEN
        }
        return fromFen(fen, variant)
    }

    /** Knight placements over the 5 squares left after bishops and queen (Scharnagl table). */
    private val CHESS960_KNIGHT_TABLE = arrayOf(
        intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(0, 3), intArrayOf(0, 4), intArrayOf(1, 2),
        intArrayOf(1, 3), intArrayOf(1, 4), intArrayOf(2, 3), intArrayOf(2, 4), intArrayOf(3, 4)
    )

    /** Deterministic Chess960 start FEN for Scharnagl index [index] in 0..959. */
    fun chess960StartFen(index: Int): String {
        require(index in 0..959) { "Chess960 index must be in 0..959, was $index" }
        val backRank = CharArray(8) { ' ' }
        var n = index
        backRank[2 * (n % 4) + 1] = 'b'
        n /= 4
        backRank[2 * (n % 4)] = 'b'
        n /= 4
        val queenSlot = n % 6
        n /= 6
        val afterBishops = (0..7).filter { backRank[it] == ' ' }
        backRank[afterBishops[queenSlot]] = 'q'
        val afterQueen = (0..7).filter { backRank[it] == ' ' }
        val knights = CHESS960_KNIGHT_TABLE[n]
        backRank[afterQueen[knights[0]]] = 'n'
        backRank[afterQueen[knights[1]]] = 'n'
        val remaining = (0..7).filter { backRank[it] == ' ' }
        backRank[remaining[0]] = 'r'
        backRank[remaining[1]] = 'k'
        backRank[remaining[2]] = 'r'
        val black = String(backRank)
        val white = black.uppercase()
        return "$black/pppppppp/8/8/8/8/PPPPPPPP/$white w KQkq - 0 1"
    }

    private val FEN_WS_REGEX = Regex("\\s+")

    fun fromFen(fen: String, variant: ChessVariant = ChessVariant.STANDARD): ChessPosition {
        val parts = fen.trim().split(FEN_WS_REGEX)
        val board = arrayOfNulls<Piece>(64)
        val boardPart = parts.getOrNull(0).orEmpty()
        val pocketPart = boardPart.substringAfter('[', "").substringBefore(']')
        val rows = boardPart.substringBefore('[').split('/')
        for (rowIdx in rows.indices) {
            if (rowIdx >= 8) break
            val rank = 7 - rowIdx
            var file = 0
            for (ch in rows[rowIdx]) {
                if (ch == '~') {
                    if (file in 1..8) board[rank * 8 + file - 1] = board[rank * 8 + file - 1]?.copy(promoted = true)
                } else if (ch.isDigit()) {
                    file += ch - '0'
                } else if (file < 8) {
                    val piece = Piece.fromFenChar(ch)
                    if (piece != null) board[rank * 8 + file] = piece
                    file++
                }
            }
        }
        val side = if (parts.getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
        val rawCastling = parts.getOrNull(2)?.takeIf { it != "-" } ?: ""
        // Preserve the original Chess960 rook files even if another rook is promoted later.
        val castling = when (variant) {
            ChessVariant.CHESS960 -> normalize960Rights(rawCastling, board)
            ChessVariant.ANTICHESS, ChessVariant.RACING_KINGS -> ""
            else -> rawCastling
        }
        val ep = parts.getOrNull(3)?.takeIf { it != "-" }?.let { Square.fromAlgebraic(it) }
        val hasCheckCounts = variant == ChessVariant.THREE_CHECK && parts.getOrNull(4)?.contains('+') == true
        val counts = if (hasCheckCounts) parts[4].split('+') else emptyList()
        val half = parts.getOrNull(if (hasCheckCounts) 5 else 4)?.toIntOrNull() ?: 0
        val full = parts.getOrNull(if (hasCheckCounts) 6 else 5)?.toIntOrNull() ?: 1
        return ChessPosition(
            board = board,
            sideToMove = side,
            castlingRights = castling,
            enPassantSquare = ep,
            halfMoveClock = half,
            fullMoveNumber = full,
            variant = variant,
            whiteChecksGiven = counts.getOrNull(0)?.toIntOrNull()?.let { (3 - it).coerceIn(0, 3) } ?: 0,
            blackChecksGiven = counts.getOrNull(1)?.toIntOrNull()?.let { (3 - it).coerceIn(0, 3) } ?: 0,
            whitePocket = pocketPart.filter { it.isUpperCase() }.mapNotNull { PieceType.fromChar(it) },
            blackPocket = pocketPart.filter { it.isLowerCase() }.mapNotNull { PieceType.fromChar(it) },
            externalStateComplete = when (variant) {
                ChessVariant.CRAZYHOUSE -> '[' in boardPart && boardPart.endsWith(']')
                ChessVariant.THREE_CHECK -> counts.size == 2 && counts.all { it.toIntOrNull() in 0..3 }
                else -> true
            }
        )
    }

    private fun normalize960Rights(rights: String, board: Array<Piece?>): String {
        val result = StringBuilder()
        for (flag in rights) {
            if (flag !in "KQkq") {
                if (flag in 'A'..'H' || flag in 'a'..'h') result.append(flag)
                continue
            }
            val color = if (flag.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            val rank = if (color == PieceColor.WHITE) 0 else 7
            val kingFile = (0..7).firstOrNull { board[rank * 8 + it] == Piece(color, PieceType.KING) } ?: continue
            val kingside = flag == 'K' || flag == 'k'
            val files = if (kingside) (7 downTo kingFile + 1).toList() else (0 until kingFile).toList()
            val rookFile = files.firstOrNull { board[rank * 8 + it] == Piece(color, PieceType.ROOK) } ?: continue
            result.append(if (color == PieceColor.WHITE) 'A' + rookFile else 'a' + rookFile)
        }
        return result.toString()
    }

    private fun castleRookFile(pos: ChessPosition, color: PieceColor, kingFile: Int, kingside: Boolean): Int? {
        val rank = if (color == PieceColor.WHITE) 0 else 7
        if (pos.variant != ChessVariant.CHESS960) {
            if (kingFile != 4) return null
            val flag = if (color == PieceColor.WHITE) { if (kingside) 'K' else 'Q' } else { if (kingside) 'k' else 'q' }
            val file = if (kingside) 7 else 0
            return file.takeIf { flag in pos.castlingRights && pos.pieceAt(file, rank) == Piece(color, PieceType.ROOK) }
        }
        return (0..7).firstOrNull { file ->
            val flag = if (color == PieceColor.WHITE) 'A' + file else 'a' + file
            flag in pos.castlingRights && (if (kingside) file > kingFile else file < kingFile) &&
                pos.pieceAt(file, rank) == Piece(color, PieceType.ROOK)
        }
    }

    fun generateLegalMoves(pos: ChessPosition): List<ChessMove> =
        if (variantOutcome(pos) != null) emptyList() else generateBoardMoves(pos)

    // Racing Kings needs the board moves to decide if Black can still equalize.
    private fun generateBoardMoves(pos: ChessPosition): List<ChessMove> {
        val pseudo = generatePseudoLegalMoves(pos)
        if (pos.variant == ChessVariant.ANTICHESS) {
            val captures = pseudo.filter { m ->
                pos.pieceAt(m.to) != null || m.isEnPassant
            }
            return captures.ifEmpty { pseudo }
        }
        return pseudo.filter { move ->
            // In orthodox king-safety variants checkmate ends play; the king is
            // never a capturable piece, even when an imported position is invalid.
            if (pos.variant != ChessVariant.ATOMIC && pos.pieceAt(move.to)?.type == PieceType.KING &&
                pos.pieceAt(move.to)?.color == pos.sideToMove.opposite() && !move.isCastle) return@filter false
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
                            } else if (occupant == null && pos.enPassantSquare == target &&
                                (target.rank == (if (side == PieceColor.WHITE) 5 else 2) ||
                                    (pos.variant == ChessVariant.HORDE && side == PieceColor.BLACK && target.rank == 1))) {
                                val captured = pos.pieceAt(nf, from.rank)
                                // The double-pushed pawn's original square must be vacant;
                                // otherwise this is not a possible en-passant right.
                                if (captured == Piece(side.opposite(), PieceType.PAWN) &&
                                    pos.pieceAt(nf, target.rank + dir) == null) {
                                    moves.add(ChessMove(from, target, isEnPassant = true))
                                }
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
                            val kingsideRook = castleRookFile(pos, side, from.file, true)
                            if (kingsideRook != null) {
                                val rookFile = kingsideRook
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
                                                castleRookFromFile = rookFile,
                                                chess960Castle = pos.variant == ChessVariant.CHESS960
                                            )
                                        )
                                    }
                                }
                            }

                            val queensideRook = castleRookFile(pos, side, from.file, false)
                            if (queensideRook != null) {
                                val rookFile = queensideRook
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
                                                castleRookFromFile = rookFile,
                                                chess960Castle = pos.variant == ChessVariant.CHESS960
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
        val candidates = generateLegalMoves(pos)
        val legal = candidates.firstOrNull { it == move } ?: candidates.firstOrNull {
            it.from == move.from && (it.to == move.to || (it.chess960Castle && it.uci == move.uci)) &&
                (!move.isCastle || it.isCastle) &&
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

                val placed = if (move.promotion != null) Piece(side, move.promotion, promoted = pos.variant == ChessVariant.CRAZYHOUSE) else moving
                newBoard[move.to.index] = placed

                val effectiveCaptured = captured ?: epCapturedPiece
                if (effectiveCaptured != null) {
                    newHalf = 0
                    if (pos.variant == ChessVariant.CRAZYHOUSE && effectiveCaptured.type != PieceType.KING) {
                        val capturedType = if (effectiveCaptured.promoted) PieceType.PAWN else effectiveCaptured.type
                        if (side == PieceColor.WHITE) whitePocket = whitePocket + capturedType
                        else blackPocket = blackPocket + capturedType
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
                        // The blast can remove a home rook or king outside the capture square.
                        if (newCastling.isNotEmpty()) {
                            newCastling = FenValidation.sanitizeCastlingRights(newBoard, newCastling).removePrefix("-")
                        }
                    }
                }

                if (moving.type == PieceType.PAWN) {
                    newHalf = 0
                    // A Horde double push from rank one does not grant en passant. Still accept
                    // an explicit rank-two target when replaying a legacy imported FEN.
                    if (abs(move.to.rank - move.from.rank) == 2 && move.from.rank != 0) {
                        newEp = Square(move.from.file, (move.from.rank + move.to.rank) / 2)
                    }
                }
            }

            if (moving.type == PieceType.KING) {
                newCastling = if (side == PieceColor.WHITE) newCastling.filterNot { it.isUpperCase() }
                else newCastling.filterNot { it.isLowerCase() }
            }
            if (pos.variant == ChessVariant.CHESS960) {
                // Rights belong to a specific original rook square, not a/h corners.
                newCastling = newCastling.filter { flag ->
                    val color = if (flag.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
                    val file = flag.lowercaseChar() - 'a'
                    val rank = if (color == PieceColor.WHITE) 0 else 7
                    file in 0..7 && newBoard[rank * 8 + file] == Piece(color, PieceType.ROOK) &&
                        !(moving.type == PieceType.ROOK && move.from == Square(file, rank))
                }
            } else {
                if (move.from == Square(0, 0) || move.to == Square(0, 0)) newCastling = newCastling.replace("Q", "")
                if (move.from == Square(7, 0) || move.to == Square(7, 0)) newCastling = newCastling.replace("K", "")
                if (move.from == Square(0, 7) || move.to == Square(0, 7)) newCastling = newCastling.replace("q", "")
                if (move.from == Square(7, 7) || move.to == Square(7, 7)) newCastling = newCastling.replace("k", "")
            }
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
            blackPocket = blackPocket,
            externalStateComplete = pos.externalStateComplete
        )
        return if (pos.variant == ChessVariant.THREE_CHECK && isKingInCheck(nextPos, side.opposite())) {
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
        if (pos.variant == ChessVariant.ANTICHESS) return false
        val kingSq = findKing(pos, color) ?: return false
        return isSquareAttacked(pos, kingSq, color.opposite())
    }

    fun isSquareAttacked(pos: ChessPosition, target: Square, byColor: PieceColor): Boolean {
        if (pos.variant == ChessVariant.ATOMIC) {
            // Ground truth: chessops Atomic.kingAttackers (the lichess rules engine).
            // A side with no king attacks nothing, and if the attacking side's king
            // stands next to the target, any capture there would explode their own
            // king too — so the square is not actually attacked. This is what lets
            // atomic kings stand adjacent to each other and to enemy pieces.
            val attackerKing = findKing(pos, byColor) ?: return false
            if (abs(attackerKing.file - target.file) <= 1 && abs(attackerKing.rank - target.rank) <= 1) {
                return false
            }
            return countAttackers(pos, target, byColor, includeKing = false) > 0
        }
        return countAttackers(pos, target, byColor) > 0
    }

    // Hoisted: countAttackers runs up to 128x per position inside findHangingPieces, so the
    // delta tables must not be re-allocated on every call.
    private val PAWN_ATTACK_DF = intArrayOf(-1, 1)
    private val KNIGHT_ATTACK_DELTAS = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
    private val DIAGONAL_ATTACK_DELTAS = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
    private val ORTHOGONAL_ATTACK_DELTAS = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

    fun countAttackers(pos: ChessPosition, target: Square, byColor: PieceColor, includeKing: Boolean = true): Int {
        var count = 0
        val pawnRank = if (byColor == PieceColor.WHITE) target.rank - 1 else target.rank + 1
        if (pawnRank in 0..7) {
            for (df in PAWN_ATTACK_DF) {
                val pf = target.file + df
                if (pf in 0..7) {
                    val p = pos.pieceAt(pf, pawnRank)
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) count++
                }
            }
        }
        for ((df, dr) in KNIGHT_ATTACK_DELTAS) {
            val p = pos.pieceAt(target.file + df, target.rank + dr)
            if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) count++
        }
        if (includeKing) {
            for (df in -1..1) {
                for (dr in -1..1) {
                    if (df == 0 && dr == 0) continue
                    val p = pos.pieceAt(target.file + df, target.rank + dr)
                    if (p != null && p.color == byColor && p.type == PieceType.KING) count++
                }
            }
        }
        for ((df, dr) in DIAGONAL_ATTACK_DELTAS) {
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
        for ((df, dr) in ORTHOGONAL_ATTACK_DELTAS) {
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
        val sb = StringBuilder()
        if (move.dropPiece != null) {
            // SAN includes P for pawn drops (UCI drop notation uses the same letter).
            sb.append(move.dropPiece.symbol.uppercaseChar()).append('@').append(move.to.algebraic)
        } else {
            val piece = pos.pieceAt(move.from) ?: return move.uci
            if (move.isCastle) {
                sb.append(if (move.to.file == 6) "O-O" else "O-O-O")
            } else {
                val isCapture = pos.pieceAt(move.to) != null || move.isEnPassant
                if (piece.type != PieceType.PAWN) {
                    sb.append(piece.type.symbol.uppercaseChar())
                    val ambiguous = generateLegalMoves(pos).filter {
                        it.dropPiece == null && it.from != move.from && it.to == move.to && pos.pieceAt(it.from)?.type == piece.type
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
            }
        }
        val next = applyMoveUnchecked(pos, move)
        // A decisive variant result also gets '#', even when the opponent wins in Antichess.
        when {
            pos.variant == ChessVariant.ANTICHESS -> if (generateLegalMoves(next).isEmpty()) sb.append('#')
            variantOutcome(next)?.winner != null -> sb.append('#')
            isKingInCheck(next, next.sideToMove) -> sb.append(if (generateBoardMoves(next).isEmpty()) '#' else '+')
        }
        return sb.toString()
    }

    fun sanToSpoken(san: String, variant: ChessVariant = ChessVariant.STANDARD): String {
        val clean = san.trim()
        val suffix = when {
            clean.endsWith('#') -> when (variant) {
                ChessVariant.STANDARD, ChessVariant.CHESS960, ChessVariant.CRAZYHOUSE -> " checkmate"
                else -> " game over"
            }
            clean.endsWith('+') -> " check"
            else -> ""
        }
        val castle = clean.trimEnd('+', '#')
        if (castle == "O-O" || castle == "O-O-O") {
            return (if (castle == "O-O") "Castles kingside" else "Castles queenside") + suffix
        }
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
        return sb.append(suffix).toString().trim()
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
            "${opp.displayName()} threatens ${sanToSpoken(san, pos.variant)}"
        } else {
            ""
        }

        if (motifs.isEmpty()) motifs.add("positional_improvement")
        return motifs.toList() to threatText
    }

    /** Variant objectives that can end the game even with playable pieces on the board. */
    private fun variantOutcome(pos: ChessPosition): GameStatus? {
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
                fun onHill(sq: Square?) = sq != null && sq.file in 3..4 && sq.rank in 3..4
                if (onHill(findKing(pos, PieceColor.WHITE))) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins — King of the Hill!", "1-0")
                }
                if (onHill(findKing(pos, PieceColor.BLACK))) {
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
                if (pos.board.none { it?.color == PieceColor.WHITE }) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.BLACK, "Black wins — Horde eliminated!", "0-1")
                }
            }
            ChessVariant.ANTICHESS -> {
                if (pos.board.none { it?.color == PieceColor.WHITE }) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins Antichess!", "1-0")
                }
                if (pos.board.none { it?.color == PieceColor.BLACK }) {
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
                if (wOn8 && (side == PieceColor.WHITE || bk?.rank != 6 || generateBoardMoves(pos).none {
                        it.from == bk && it.to.rank == 7
                    })) {
                    return GameStatus(GameTermination.VARIANT_WIN, PieceColor.WHITE, "White wins Racing Kings!", "1-0")
                }
            }
            else -> Unit
        }

        return null
    }

    fun evaluateGameStatus(pos: ChessPosition, positionHistory: List<ChessPosition>): GameStatus {
        val repeated = positionHistory.size >= 2 && repetitionKey(pos).let { key ->
            positionHistory.count { it.variant == pos.variant && repetitionKey(it) == key } >= 2
        }
        return terminalStatus(pos, generateLegalMoves(pos), repeated) ?: GameStatus()
    }

    /** Shared adjudication for Studio and search. [legal] must be the full, unrestricted move list. */
    internal fun terminalStatus(pos: ChessPosition, legal: List<ChessMove>, repeated: Boolean): GameStatus? {
        if (legal.isEmpty()) {
            variantOutcome(pos)?.let { return it }
            val side = pos.sideToMove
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

        // Crazyhouse does not use the 50-move or 75-move rule.
        if (pos.variant != ChessVariant.CRAZYHOUSE && pos.halfMoveClock >= 100) {
            return GameStatus(GameTermination.FIFTY_MOVE_RULE, null, "Draw by 50-move rule", "1/2-1/2")
        }

        if (repeated) {
            return GameStatus(GameTermination.THREEFOLD_REPETITION, null, "Draw by threefold repetition", "1/2-1/2")
        }

        if (isInsufficientMaterial(pos)) {
            return GameStatus(GameTermination.INSUFFICIENT_MATERIAL, null, "Draw by insufficient material", "1/2-1/2")
        }

        return null
    }

    private fun repetitionKey(pos: ChessPosition): String {
        // A non-capturable en-passant square does not change legal moves.
        val ep = if (pos.enPassantSquare != null && generateLegalMoves(pos).any { it.isEnPassant }) {
            pos.enPassantSquare.algebraic
        } else "-"
        val fenParts = pos.toFen().split(' ')
        val boardAndPocket = if (pos.variant == ChessVariant.CRAZYHOUSE) {
            val board = fenParts[0].substringBefore('[')
            val pockets = fenParts[0].substringAfter('[', "").substringBefore(']').toCharArray().sorted().joinToString("")
            "$board[$pockets]"
        } else fenParts[0]
        val checks = if (pos.variant == ChessVariant.THREE_CHECK) " ${pos.whiteChecksGiven}+${pos.blackChecksGiven}" else ""
        return "$boardAndPocket ${pos.sideToMove} ${pos.castlingRights.toCharArray().sorted().joinToString("")} $ep$checks"
    }

    private fun isInsufficientMaterial(pos: ChessPosition): Boolean {
        // Skip the endgame-specific scans and allocations at most search nodes.
        if (pos.board.any { it?.type == PieceType.PAWN || it?.type == PieceType.QUEEN }) return false
        return when (pos.variant) {
            ChessVariant.STANDARD, ChessVariant.CHESS960 -> standardInsufficientMaterial(pos)
            ChessVariant.THREE_CHECK -> {
                // chessops ThreeCheck.hasInsufficientMaterial: a draw only when both
                // sides hold nothing but their king (checks can never reach three).
                (0 until 64).all { idx -> pos.board[idx]?.type == null || pos.board[idx]!!.type == PieceType.KING }
            }
            ChessVariant.ANTICHESS ->
                antichessInsufficient(pos, PieceColor.WHITE) && antichessInsufficient(pos, PieceColor.BLACK)
            ChessVariant.ATOMIC ->
                atomicInsufficient(pos, PieceColor.WHITE) && atomicInsufficient(pos, PieceColor.BLACK)
            ChessVariant.CRAZYHOUSE -> crazyhouseInsufficient(pos)
            // KOTH and Racing Kings never adjudicate insufficient material (chessops).
            // Horde's dead-position table is not ported; 50-move/threefold still draw it.
            else -> false
        }
    }

    private fun squaresOf(pos: ChessPosition, color: PieceColor): List<Square> {
        val out = mutableListOf<Square>()
        for (idx in 0 until 64) {
            val p = pos.board[idx] ?: continue
            if (p.color == color) out.add(Square.fromIndex(idx))
        }
        return out
    }

    private fun isLight(sq: Square): Boolean = (sq.file + sq.rank) % 2 == 1

    /** chessops Antichess.hasInsufficientMaterial — verbatim semantics. */
    private fun antichessInsufficient(pos: ChessPosition, color: PieceColor): Boolean {
        val our = squaresOf(pos, color)
        if (our.isEmpty()) return false
        if (squaresOf(pos, color.opposite()).isEmpty()) return true
        val bishops = mutableListOf<Square>()
        val knights = mutableListOf<Square>()
        var onlyBishopsOrKnights = true
        for (idx in 0 until 64) {
            val p = pos.board[idx] ?: continue
            when (p.type) {
                PieceType.BISHOP -> bishops.add(Square.fromIndex(idx))
                PieceType.KNIGHT -> knights.add(Square.fromIndex(idx))
                else -> onlyBishopsOrKnights = false
            }
        }
        if (onlyBishopsOrKnights && bishops.size == pos.board.count { it != null }) {
            val weSomeOnLight = our.any { isLight(it) }
            val weSomeOnDark = our.any { !isLight(it) }
            val their = squaresOf(pos, color.opposite())
            val theyAllOnDark = their.none { isLight(it) }
            val theyAllOnLight = their.none { !isLight(it) }
            return (weSomeOnLight && theyAllOnDark) || (weSomeOnDark && theyAllOnLight)
        }
        if (onlyBishopsOrKnights && bishops.isEmpty() && knights.size == 2) {
            val whiteSq = squaresOf(pos, PieceColor.WHITE).first()
            val blackSq = squaresOf(pos, PieceColor.BLACK).first()
            val whiteOnLight = isLight(whiteSq)
            val blackOnDark = !isLight(blackSq)
            return (whiteOnLight != blackOnDark) != (pos.sideToMove == color)
        }
        return false
    }

    /** chessops Atomic.hasInsufficientMaterial — verbatim semantics. */
    private fun atomicInsufficient(pos: ChessPosition, color: PieceColor): Boolean {
        if (findKing(pos, color.opposite()) == null) return false
        val ourNonKings = squaresOf(pos, color).count { pos.pieceAt(it)?.type != PieceType.KING }
        if (ourNonKings == 0) return true
        val theirNonKings = squaresOf(pos, color.opposite()).count { pos.pieceAt(it)?.type != PieceType.KING }
        if (theirNonKings > 0) {
            // Unless there are only bishops that cannot explode each other.
            val allBishopsOrKings = (0 until 64).all { idx ->
                val p = pos.board[idx] ?: return@all true
                p.type == PieceType.BISHOP || p.type == PieceType.KING
            }
            if (allBishopsOrKings) {
                val whiteBishops = squaresOf(pos, PieceColor.WHITE).filter { pos.pieceAt(it)?.type == PieceType.BISHOP }
                val blackBishops = squaresOf(pos, PieceColor.BLACK).filter { pos.pieceAt(it)?.type == PieceType.BISHOP }
                if (whiteBishops.none { isLight(it) }) return blackBishops.none { !isLight(it) }
                if (whiteBishops.none { !isLight(it) }) return blackBishops.none { isLight(it) }
            }
            return false
        }
        // Enemy is a bare king: queen or pawn can mate; single minor/rook cannot;
        // only knights needs more than two.
        val anyQueenOrPawn = (0 until 64).any { idx ->
            pos.board[idx]?.type == PieceType.QUEEN || pos.board[idx]?.type == PieceType.PAWN
        }
        if (anyQueenOrPawn) return false
        val singleMinorOrRook = (0 until 64).count { idx ->
            pos.board[idx]?.type in listOf(PieceType.KNIGHT, PieceType.BISHOP, PieceType.ROOK)
        } == 1
        if (singleMinorOrRook) return true
        val onlyKnightsAndKings = (0 until 64).all { idx ->
            val p = pos.board[idx] ?: return@all true
            p.type == PieceType.KNIGHT || p.type == PieceType.KING
        }
        if (onlyKnightsAndKings) {
            return (0 until 64).count { pos.board[it]?.type == PieceType.KNIGHT } <= 2
        }
        return false
    }

    /** chessops Crazyhouse.hasInsufficientMaterial — verbatim semantics. */
    private fun crazyhouseInsufficient(pos: ChessPosition): Boolean {
        val pocket = pos.whitePocket + pos.blackPocket
        val promotedOnBoard = (0 until 64).any { pos.board[it]?.promoted == true }
        val rookOrQueenOnBoard = (0 until 64).any { pos.board[it]?.type in listOf(PieceType.ROOK, PieceType.QUEEN) }
        val pawnOnBoard = (0 until 64).any { pos.board[it]?.type == PieceType.PAWN }
        return pos.board.count { it != null } + pocket.size <= 3 &&
            !pawnOnBoard && !promotedOnBoard && !rookOrQueenOnBoard &&
            PieceType.PAWN !in pocket && PieceType.ROOK !in pocket && PieceType.QUEEN !in pocket
    }

    private fun standardInsufficientMaterial(pos: ChessPosition): Boolean {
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
        blackName: String = "Opponent",
        startPosition: ChessPosition? = null
    ): String {
        val sb = StringBuilder()
        sb.appendLine("[Event \"A.C.A.S Mobile Study\"]")
        sb.appendLine("[Variant \"${variant.displayName}\"]")
        sb.appendLine("[White \"$whiteName\"]")
        sb.appendLine("[Black \"$blackName\"]")
        sb.appendLine("[Result \"$result\"]")
        val start = startPosition
        if (start != null && (variant == ChessVariant.CHESS960 ||
                start.toFen() != initialPosition(variant).toFen())) {
            sb.appendLine("[SetUp \"1\"]")
            sb.appendLine("[FEN \"${start.toFen()}\"]")
        }
        sb.appendLine()
        var side = start?.sideToMove ?: PieceColor.WHITE
        var moveNumber = start?.fullMoveNumber ?: 1
        moves.forEachIndexed { idx, rec ->
            if (side == PieceColor.WHITE) sb.append("$moveNumber. ")
            else if (idx == 0) sb.append("$moveNumber... ")
            sb.append(rec.san).append(' ')
            if (side == PieceColor.BLACK) moveNumber++
            side = side.opposite()
        }
        sb.append(result)
        return sb.toString().trim()
    }
}

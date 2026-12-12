package com.example.chess

/** Validate external notation before the forgiving FEN decoder can silently alter it. */
internal object FenValidation {
    private val WS_REGEX = Regex("\\s+")
    private val CHECKS_REGEX = Regex("[0-3]\\+[0-3]")

    fun parse(fen: String, variant: ChessVariant): ChessPosition? {
        val fields = fen.trim().split(WS_REGEX)
        if (fields.size !in 4..7) return null
        val rawBoard = fields[0]
        val hasPocket = '[' in rawBoard
        if (hasPocket && (variant != ChessVariant.CRAZYHOUSE || !rawBoard.endsWith(']') ||
                rawBoard.count { it == '[' } != 1 || rawBoard.count { it == ']' } != 1)) return null
        if (!hasPocket && ']' in rawBoard) return null
        val pocket = if (hasPocket) rawBoard.substringAfter('[').dropLast(1) else ""
        if (pocket.any { it !in "PNBRQpnbrq" }) return null
        val ranks = rawBoard.substringBefore('[').split('/')
        if (ranks.size != 8) return null
        for (row in ranks) {
            var width = 0
            var previousPiece: Char? = null
            for (c in row) {
                when {
                    c in '1'..'8' -> { width += c - '0'; previousPiece = null }
                    c in "PNBRQKpnbrqk" -> { width++; previousPiece = c }
                    c == '~' && variant == ChessVariant.CRAZYHOUSE && previousPiece != null &&
                        previousPiece.lowercaseChar() in "nbrq" -> previousPiece = null
                    else -> return null
                }
                if (width > 8) return null
            }
            if (width != 8) return null
        }
        if (fields[1] !in setOf("w", "b")) return null
        val rights = fields[2]
        val allowedRights = if (variant == ChessVariant.CHESS960) "KQkqABCDEFGHabcdefgh" else "KQkq"
        if (rights != "-" && (rights.isEmpty() || rights.length > 4 ||
                rights.any { it !in allowedRights } || rights.toSet().size != rights.length)) return null
        val ep = fields[3]
        if (ep != "-") {
            if (ep.length != 2 || ep[0] !in 'a'..'h') return null
            val validRank = if (fields[1] == "w") ep[1] == '6'
                else ep[1] == '3' || (variant == ChessVariant.HORDE && ep[1] == '2')
            if (!validRank) return null
        }
        val hasChecks = variant == ChessVariant.THREE_CHECK && fields.getOrNull(4)?.contains('+') == true
        if (hasChecks && !fields[4].matches(CHECKS_REGEX)) return null
        val counterStart = if (hasChecks) 5 else 4
        if (fields.size - counterStart !in 0..2) return null
        if (fields.getOrNull(counterStart)?.toIntOrNull()?.let { it in 0..32767 } == false ||
            fields.getOrNull(counterStart + 1)?.toIntOrNull()?.let { it in 1..100000 } == false) return null
        // A present, non-numeric counter must not be mistaken for an omitted one.
        if (fields.getOrNull(counterStart) != null && fields[counterStart].toIntOrNull() == null) return null
        if (fields.getOrNull(counterStart + 1) != null && fields[counterStart + 1].toIntOrNull() == null) return null
        val pos = ChessBoardEngine.fromFen(fen, variant)
        if (variant == ChessVariant.STANDARD || variant == ChessVariant.CHESS960) {
            for (color in PieceColor.entries) {
                if (pos.board.count { it == Piece(color, PieceType.KING) } != 1) return null
            }
            if ((0..7).any { file -> pos.pieceAt(file, 0)?.type == PieceType.PAWN || pos.pieceAt(file, 7)?.type == PieceType.PAWN }) return null
        }
        return pos
    }

    /** Validate a complete setup before using it as an imported playable position.
     * Live DOM observations intentionally use parse() separately so their turn can be reconciled. */
    fun parsePlayable(fen: String, variant: ChessVariant): ChessPosition? {
        val pos = parse(fen, variant) ?: return null
        if (variant == ChessVariant.STANDARD || variant == ChessVariant.CHESS960) {
            if (diagnoseForStockfish(pos) != null) return null
        }
        return pos
    }

    /** En passant describes the preceding double pawn push, even if no capture is available. */
    fun enPassantProblem(pos: ChessPosition): String? {
        val ep = pos.enPassantSquare ?: return null
        val direction = if (pos.sideToMove == PieceColor.WHITE) 1 else -1
        if (ep.rank != (if (direction == 1) 5 else 2)) return "En passant rank does not match the side to move."
        if (pos.pieceAt(ep) != null) return "En passant target must be empty."
        if (pos.pieceAt(ep.file, ep.rank - direction) != Piece(pos.sideToMove.opposite(), PieceType.PAWN)) {
            return "En passant requires the opposing pawn beside the target."
        }
        if (pos.pieceAt(ep.file, ep.rank + direction) != null) {
            return "En passant requires the pawn's starting square to be empty."
        }
        return null
    }

    /**
     * Returns null when [pos] passes every structural check enforced by Stockfish 19's
     * Position::set(), or a clear user-facing diagnostic message explaining why it is invalid.
     */
    fun diagnoseForStockfish(pos: ChessPosition): String? {
        if (pos.variant != ChessVariant.STANDARD && pos.variant != ChessVariant.CHESS960) {
            return "Stockfish only supports Standard chess and Chess960."
        }
        enPassantProblem(pos)?.let { return it }
        var total = 0
        var wKing = 0; var bKing = 0
        var wPawn = 0; var bPawn = 0
        var wKnight = 0; var bKnight = 0
        var wBishop = 0; var bBishop = 0
        var wRook = 0; var bRook = 0
        var wQueen = 0; var bQueen = 0
        for (i in 0 until 64) {
            val p = pos.board[i] ?: continue
            total++
            val rank = i / 8
            if (p.type == PieceType.PAWN && (rank == 0 || rank == 7)) {
                return "Pawns cannot stand on rank 1 or rank 8."
            }
            if (p.color == PieceColor.WHITE) {
                when (p.type) {
                    PieceType.KING -> wKing++
                    PieceType.PAWN -> wPawn++
                    PieceType.KNIGHT -> wKnight++
                    PieceType.BISHOP -> wBishop++
                    PieceType.ROOK -> wRook++
                    PieceType.QUEEN -> wQueen++
                }
            } else {
                when (p.type) {
                    PieceType.KING -> bKing++
                    PieceType.PAWN -> bPawn++
                    PieceType.KNIGHT -> bKnight++
                    PieceType.BISHOP -> bBishop++
                    PieceType.ROOK -> bRook++
                    PieceType.QUEEN -> bQueen++
                }
            }
        }
        if (wKing != 1) return "Need exactly 1 White king (found $wKing)."
        if (bKing != 1) return "Need exactly 1 Black king (found $bKing)."
        if (total > 32) return "Too many pieces on the board ($total/32)."
        if (wPawn > 8) return "White has too many pawns ($wPawn/8)."
        if (bPawn > 8) return "Black has too many pawns ($bPawn/8)."
        val wExtra = (wKnight - 2).coerceAtLeast(0) + (wBishop - 2).coerceAtLeast(0) +
            (wRook - 2).coerceAtLeast(0) + (wQueen - 1).coerceAtLeast(0)
        val bExtra = (bKnight - 2).coerceAtLeast(0) + (bBishop - 2).coerceAtLeast(0) +
            (bRook - 2).coerceAtLeast(0) + (bQueen - 1).coerceAtLeast(0)
        if (wExtra > 8 - wPawn) return "White has more extra pieces ($wExtra) than promoted pawns allow (${8 - wPawn})."
        if (bExtra > 8 - bPawn) return "Black has more extra pieces ($bExtra) than promoted pawns allow (${8 - bPawn})."
        val stmInCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        val oppInCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove.opposite())
        if (stmInCheck && oppInCheck) return "Both kings are simultaneously in check."
        if (oppInCheck) {
            val oppName = pos.sideToMove.opposite().displayName()
            val stmName = pos.sideToMove.displayName()
            return "$oppName king can be captured while it is $stmName's turn — flip turn or move a piece."
        }
        return null
    }

    /**
     * Exact structural legality check matching Stockfish 19's Position::set() so an
     * invalid or mid-animation position never reaches the in-process native engine.
     */
    fun isSafeForStockfish(pos: ChessPosition): Boolean = diagnoseForStockfish(pos) == null

    /** Keeps only standard castling flags whose king and rook currently sit on home squares. */
    fun sanitizeCastlingRights(board: Array<Piece?>, requested: String): String {
        val sb = StringBuilder(4)
        val wKingHome = board[4] == Piece(PieceColor.WHITE, PieceType.KING)
        val bKingHome = board[60] == Piece(PieceColor.BLACK, PieceType.KING)
        if ('K' in requested && wKingHome && board[7] == Piece(PieceColor.WHITE, PieceType.ROOK)) sb.append('K')
        if ('Q' in requested && wKingHome && board[0] == Piece(PieceColor.WHITE, PieceType.ROOK)) sb.append('Q')
        if ('k' in requested && bKingHome && board[63] == Piece(PieceColor.BLACK, PieceType.ROOK)) sb.append('k')
        if ('q' in requested && bKingHome && board[56] == Piece(PieceColor.BLACK, PieceType.ROOK)) sb.append('q')
        return if (sb.isEmpty()) "-" else sb.toString()
    }

    /**
     * Validates a DOM-scraped live board position. If highlights/move-list heuristics
     * guessed the wrong side to move right after a check (so the opponent's king appears
     * capturable while our own is safe), flips [ChessPosition.sideToMove] and clears any
     * stale en-passant square instead of crashing or dropping the check frame.
     */
    fun reconcileObservedPosition(pos: ChessPosition): ChessPosition? {
        val stmInCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        val oppInCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove.opposite())
        if (stmInCheck && oppInCheck) return null
        val candidate = if (oppInCheck) {
            pos.copy(sideToMove = pos.sideToMove.opposite(), enPassantSquare = null)
        } else {
            pos
        }
        return candidate.takeIf { isSafeForStockfish(it) }
    }
}

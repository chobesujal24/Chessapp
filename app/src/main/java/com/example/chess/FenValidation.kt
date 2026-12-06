package com.example.chess

/** Validate external notation before the forgiving FEN decoder can silently alter it. */
internal object FenValidation {
    fun parse(fen: String, variant: ChessVariant): ChessPosition? {
        val fields = fen.trim().split(Regex("\\s+"))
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
        if (hasChecks && !fields[4].matches(Regex("[0-3]\\+[0-3]"))) return null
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
}

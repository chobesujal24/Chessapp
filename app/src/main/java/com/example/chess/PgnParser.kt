package com.example.chess

data class ParsedPly(
    val plyIndex: Int, // 1-based ply number (1 = White's 1st move, 2 = Black's 1st move)
    val move: ChessMove,
    val san: String,
    val uci: String,
    val fenBefore: String,
    val fenAfter: String,
    val mover: PieceColor
)

data class ParsedPgnGame(
    val whiteName: String = "White",
    val blackName: String = "Black",
    val whiteElo: Int? = null,
    val blackElo: Int? = null,
    val result: String = "*",
    val timeControl: String = "",
    val date: String = "",
    val eco: String = "",
    val openingName: String = "",
    val site: String = "",
    val sourceUrl: String = "",
    // Optional published Chess.com values; never confused with local calculations.
    val sourceWhiteAccuracy: Double? = null,
    val sourceBlackAccuracy: Double? = null,
    val variant: ChessVariant = ChessVariant.STANDARD,
    val startPosition: ChessPosition = ChessBoardEngine.initialPosition(ChessVariant.STANDARD),
    val plies: List<ParsedPly> = emptyList(),
    val positions: List<ChessPosition> = listOf(ChessBoardEngine.initialPosition(ChessVariant.STANDARD))
)

/**
 * Full PGN & SAN move-list parser tailored for Chess.com, Lichess, and standard PGNs.
 * Strips clock comments ({[%clk ...]}), nested variations ((...)), NAGs ($1..$255),
 * and resolves every SAN or UCI move strictly against legal move generation.
 */
object PgnParser {

    private val headerRegex = Regex("""\[([A-Za-z0-9_]+)\s+"([^"]*)"\]""")
    private val moveNumberRegex = Regex("""^\d+\.+$""")
    private val resultTokens = setOf("1-0", "0-1", "1/2-1/2", "*")

    fun parsePgn(rawPgn: String, fallbackUrl: String = "", strict: Boolean = false): ParsedPgnGame? {
        val cleaned = rawPgn.trim()
        if (cleaned.isBlank()) return null

        val headers = mutableMapOf<String, String>()
        headerRegex.findAll(cleaned).forEach { match ->
            headers[match.groupValues[1]] = match.groupValues[2]
        }

        val variantStr = headers["Variant"]?.lowercase().orEmpty()
        val variant = when {
            variantStr.contains("960") || variantStr.contains("fischer") -> ChessVariant.CHESS960
            variantStr.contains("crazyhouse") -> ChessVariant.CRAZYHOUSE
            variantStr.contains("atomic") -> ChessVariant.ATOMIC
            variantStr.contains("three") || variantStr.contains("3check") -> ChessVariant.THREE_CHECK
            variantStr.contains("king of the hill") || variantStr.contains("koth") -> ChessVariant.KING_OF_THE_HILL
            variantStr.contains("horde") -> ChessVariant.HORDE
            variantStr.contains("antichess") -> ChessVariant.ANTICHESS
            variantStr.contains("racing") -> ChessVariant.RACING_KINGS
            else -> ChessVariant.STANDARD
        }

        val startFen = headers["FEN"]?.takeIf { it.isNotBlank() }
        val startPos = if (startFen != null) {
            ChessBoardEngine.fromFen(startFen, variant)
        } else {
            ChessBoardEngine.initialPosition(variant)
        }

        // Remove header lines to isolate movetext
        val moveTextRaw = headerRegex.replace(cleaned, " ")
        val moveTokens = tokenizeMoveText(moveTextRaw)

        var detectedResult = headers["Result"]?.takeIf { it.isNotBlank() } ?: "*"
        val plies = mutableListOf<ParsedPly>()
        val positions = mutableListOf(startPos)
        var currentPos = startPos

        for (token in moveTokens) {
            if (token in resultTokens) {
                if (detectedResult == "*") detectedResult = token
                break
            }
            val move = resolveMoveToken(currentPos, token)
            if (move == null) {
                if (strict) return null
                continue
            }
            val san = ChessBoardEngine.moveToSan(currentPos, move)
            val fenBefore = currentPos.toFen()
            val mover = currentPos.sideToMove
            val nextPos = ChessBoardEngine.applyMoveUnchecked(currentPos, move)
            val fenAfter = nextPos.toFen()
            plies.add(
                ParsedPly(
                    plyIndex = plies.size + 1,
                    move = move,
                    san = san,
                    uci = move.uci,
                    fenBefore = fenBefore,
                    fenAfter = fenAfter,
                    mover = mover
                )
            )
            positions.add(nextPos)
            currentPos = nextPos
        }

        if (plies.isEmpty() && startFen == null) return null

        val openingFromUrl = headers["ECOUrl"]
            ?.substringAfterLast('/')
            ?.replace('-', ' ')
            ?.takeIf { it.isNotBlank() }

        val opening = headers["Opening"]?.takeIf { it.isNotBlank() }
            ?: openingFromUrl
            ?: OpeningExplorer.recognize(plies.map { it.uci }, currentPos)?.name
            ?: ""

        return ParsedPgnGame(
            whiteName = headers["White"]?.ifBlank { "White" } ?: "White",
            blackName = headers["Black"]?.ifBlank { "Black" } ?: "Black",
            whiteElo = headers["WhiteElo"]?.toIntOrNull(),
            blackElo = headers["BlackElo"]?.toIntOrNull(),
            result = detectedResult,
            timeControl = formatTimeControl(headers["TimeControl"].orEmpty()),
            date = headers["Date"]?.takeIf { it != "????.??.??" } ?: "",
            eco = headers["ECO"].orEmpty(),
            openingName = opening,
            site = headers["Site"].orEmpty(),
            sourceUrl = headers["Link"]?.ifBlank { fallbackUrl } ?: fallbackUrl,
            variant = variant,
            startPosition = startPos,
            plies = plies,
            positions = positions
        )
    }

    fun parseSanMoveList(
        movesSan: List<String>,
        whiteName: String = "White",
        blackName: String = "Black",
        result: String = "*",
        site: String = "Live Arena",
        variant: ChessVariant = ChessVariant.STANDARD
    ): ParsedPgnGame? {
        if (movesSan.isEmpty()) return null
        val startPos = ChessBoardEngine.initialPosition(variant)
        val plies = mutableListOf<ParsedPly>()
        val positions = mutableListOf(startPos)
        var currentPos = startPos

        for (raw in movesSan) {
            val token = raw.trim()
            if (token.isEmpty() || token in resultTokens) continue
            val move = resolveMoveToken(currentPos, token) ?: break
            val san = ChessBoardEngine.moveToSan(currentPos, move)
            val fenBefore = currentPos.toFen()
            val mover = currentPos.sideToMove
            val nextPos = ChessBoardEngine.applyMoveUnchecked(currentPos, move)
            plies.add(
                ParsedPly(
                    plyIndex = plies.size + 1,
                    move = move,
                    san = san,
                    uci = move.uci,
                    fenBefore = fenBefore,
                    fenAfter = nextPos.toFen(),
                    mover = mover
                )
            )
            positions.add(nextPos)
            currentPos = nextPos
        }

        if (plies.isEmpty()) return null
        val recognized = OpeningExplorer.recognize(plies.map { it.uci }, currentPos)
        return ParsedPgnGame(
            whiteName = whiteName,
            blackName = blackName,
            result = result,
            site = site,
            eco = recognized?.eco.orEmpty(),
            openingName = recognized?.name.orEmpty(),
            variant = variant,
            startPosition = startPos,
            plies = plies,
            positions = positions
        )
    }

    fun fromMoveHistory(
        moveHistory: List<MoveRecord>,
        positionHistory: List<ChessPosition>,
        currentPosition: ChessPosition,
        variant: ChessVariant,
        result: String,
        whiteName: String = "White",
        blackName: String = "Black"
    ): ParsedPgnGame? {
        if (moveHistory.isEmpty()) return null
        val startPos = positionHistory.firstOrNull() ?: ChessBoardEngine.initialPosition(variant)
        val plies = mutableListOf<ParsedPly>()
        val positions = mutableListOf(startPos)
        var pos = startPos

        for (rec in moveHistory) {
            val move = resolveMoveToken(pos, rec.uci) ?: resolveMoveToken(pos, rec.san) ?: break
            val fenBefore = pos.toFen()
            val mover = pos.sideToMove
            val nextPos = ChessBoardEngine.applyMoveUnchecked(pos, move)
            plies.add(
                ParsedPly(
                    plyIndex = plies.size + 1,
                    move = move,
                    san = rec.san.ifBlank { ChessBoardEngine.moveToSan(pos, move) },
                    uci = move.uci,
                    fenBefore = fenBefore,
                    fenAfter = nextPos.toFen(),
                    mover = mover
                )
            )
            positions.add(nextPos)
            pos = nextPos
        }

        if (plies.isEmpty()) return null
        val recognized = OpeningExplorer.recognize(plies.map { it.uci }, currentPosition)
        return ParsedPgnGame(
            whiteName = whiteName,
            blackName = blackName,
            result = result,
            site = "Board Studio",
            eco = recognized?.eco.orEmpty(),
            openingName = recognized?.name.orEmpty(),
            variant = variant,
            startPosition = startPos,
            plies = plies,
            positions = positions
        )
    }

    internal fun tokenizeMoveText(raw: String): List<String> {
        // Strip {comments}, ;line comments, and nested (variations)
        val stripped = StringBuilder(raw.length)
        var i = 0
        var braceDepth = 0
        var parenDepth = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                ch == '{' -> braceDepth++
                ch == '}' -> if (braceDepth > 0) braceDepth--
                braceDepth > 0 -> Unit
                ch == ';' -> {
                    while (i < raw.length && raw[i] != '\n') i++
                }
                ch == '(' -> parenDepth++
                ch == ')' -> if (parenDepth > 0) parenDepth--
                parenDepth > 0 -> Unit
                else -> stripped.append(ch)
            }
            i++
        }

        val tokens = mutableListOf<String>()
        for (rawTok in stripped.toString().split(Regex("\\s+"))) {
            var tok = rawTok.trim()
            if (tok.isEmpty()) continue
            if (tok.startsWith("$")) continue
            if (moveNumberRegex.matches(tok)) continue

            // Handle stuck move numbers like "1.e4" or "12...Nf6"
            val dotIdx = tok.lastIndexOf('.')
            if (dotIdx >= 0 && dotIdx < tok.length - 1) {
                val prefix = tok.substring(0, dotIdx + 1)
                if (prefix.all { it.isDigit() || it == '.' }) {
                    tok = tok.substring(dotIdx + 1)
                }
            }
            if (tok.isEmpty() || tok.startsWith("$") || tok.equals("e.p.", ignoreCase = true)) continue
            tokens.add(tok)
        }
        return tokens
    }

    fun resolveMoveToken(pos: ChessPosition, rawToken: String): ChessMove? {
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) return null

        // Normalize figurine SAN glyphs, Unicode dashes, and strip trailing annotations (!, ?, +, #)
        val cleaned = rawToken.trim()
            .replace("♔", "K").replace("♚", "K")
            .replace("♕", "Q").replace("♛", "Q")
            .replace("♖", "R").replace("♜", "R")
            .replace("♗", "B").replace("♝", "B")
            .replace("♘", "N").replace("♞", "N")
            .replace("–", "-").replace("—", "-")
            .trimEnd('!', '?', '+', '#')
        if (cleaned.isEmpty()) return null

        // 1. Direct UCI match (e.g., e2e4, e7e8q)
        if (cleaned.length in 4..5 && cleaned[0] in 'a'..'h' && cleaned[1] in '1'..'8' &&
            cleaned[2] in 'a'..'h' && cleaned[3] in '1'..'8'
        ) {
            legal.firstOrNull { it.uci.equals(cleaned, ignoreCase = true) }?.let { return it }
        }

        // 2. Direct SAN match against engine-generated SAN
        val normalized = cleaned.replace('0', 'O')
        legal.firstOrNull {
            ChessBoardEngine.moveToSan(pos, it).trimEnd('+', '#') == normalized
        }?.let { return it }

        // 3. Castling match
        if (normalized == "O-O" || normalized == "O-O-O") {
            val isKingside = normalized == "O-O"
            return legal.firstOrNull { mv ->
                mv.isCastle && (
                    (isKingside && mv.to.file >= 6) ||
                        (!isKingside && mv.to.file <= 2)
                    )
            }
        }

        // 4. Structured SAN parsing (handles non-standard disambiguation or missing 'x')
        var work = cleaned.replace("x", "").replace("X", "")
        var promo: PieceType? = null
        val eqIdx = work.indexOf('=')
        if (eqIdx >= 0 && eqIdx + 1 < work.length) {
            promo = PieceType.fromChar(work[eqIdx + 1])
            work = work.substring(0, eqIdx)
        } else if (work.length >= 3 && work.last() in listOf('Q', 'R', 'B', 'N') &&
            work[work.length - 2] in '1'..'8'
        ) {
            promo = PieceType.fromChar(work.last())
            work = work.dropLast(1)
        }

        if (work.length < 2) return null
        val destStr = work.takeLast(2)
        val destSq = Square.fromAlgebraic(destStr) ?: return null
        val prefix = work.dropLast(2)

        val pieceType: PieceType
        val disambig: String
        if (prefix.isNotEmpty() && prefix[0] in listOf('K', 'Q', 'R', 'B', 'N')) {
            pieceType = PieceType.fromChar(prefix[0]) ?: PieceType.PAWN
            disambig = prefix.drop(1)
        } else {
            pieceType = PieceType.PAWN
            disambig = prefix
        }

        var fromFile: Int? = null
        var fromRank: Int? = null
        for (c in disambig) {
            when (c) {
                in 'a'..'h' -> fromFile = c - 'a'
                in '1'..'8' -> fromRank = c - '1'
            }
        }

        return legal.firstOrNull { mv ->
            val p = pos.pieceAt(mv.from) ?: return@firstOrNull false
            p.type == pieceType &&
                mv.to == destSq &&
                (promo == null || mv.promotion == promo) &&
                (fromFile == null || mv.from.file == fromFile) &&
                (fromRank == null || mv.from.rank == fromRank)
        }
    }

    fun formatTimeControl(tc: String): String {
        val clean = tc.trim()
        if (clean.isEmpty()) return ""
        if (clean.contains('/')) {
            val secs = clean.substringAfter('/').toIntOrNull() ?: return clean
            val days = (secs / 86400).coerceAtLeast(1)
            return "${days}d Daily"
        }
        val parts = clean.split('+')
        val baseSecs = parts[0].toIntOrNull() ?: return clean
        val inc = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val mins = baseSecs / 60
        val remSecs = baseSecs % 60
        val baseLabel = if (mins > 0 && remSecs == 0) "$mins" else if (mins > 0) "${mins}m${remSecs}s" else "${baseSecs}s"
        return if (inc > 0) "$baseLabel+$inc" else if (mins > 0) "$mins min" else baseLabel
    }
}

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
    private val wsRegex = Regex("\\s+")
    private val resultTokens = setOf("1-0", "0-1", "1/2-1/2", "*")
    private val SAN_PATTERN = Regex("""^([KQRBN]?)([a-h]?[1-8]?)([xX-]?)([a-h][1-8])(?:=?([QRBNK]))?$""")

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
        // A Chess960 back rank cannot be recovered from the moves alone; replaying on a random
        // start silently corrupts the game. Require the PGN's FEN/SetUp tag in every mode.
        if (variant == ChessVariant.CHESS960 && startFen == null) return null
        val startPos = if (startFen != null) {
            if (strict) FenValidation.parsePlayable(startFen, variant) ?: return null
            else ChessBoardEngine.fromFen(startFen, variant)
        } else {
            ChessBoardEngine.initialPosition(variant)
        }

        // Remove header lines to isolate movetext
        val moveTextRaw = headerRegex.replace(cleaned, " ")
        val moveTokens = tokenizeMoveText(moveTextRaw)

        if (strict && headers["Result"] != null && headers["Result"] !in resultTokens) return null
        var detectedResult = headers["Result"]?.takeIf { it.isNotBlank() } ?: "*"
        val plies = mutableListOf<ParsedPly>()
        val positions = mutableListOf(startPos)
        var currentPos = startPos

        for ((tokenIndex, token) in moveTokens.withIndex()) {
            if (token in resultTokens) {
                if (strict && tokenIndex != moveTokens.lastIndex) return null
                if (strict && headers["Result"] != null && headers["Result"] != token) return null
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
        variant: ChessVariant = ChessVariant.STANDARD,
        startFen: String? = null
    ): ParsedPgnGame? {
        if (movesSan.isEmpty()) return null
        val startPos = when {
            startFen != null -> ChessBoardEngine.fromFen(startFen, variant)
            // Chess960 has no canonical start; never replay its moves on a random back rank.
            variant == ChessVariant.CHESS960 -> return null
            else -> ChessBoardEngine.initialPosition(variant)
        }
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
        val firstPosition = positionHistory.firstOrNull()
        // Without the stored start a Chess960 game would be rebuilt on a random back rank.
        if (firstPosition == null && variant == ChessVariant.CHESS960) return null
        val startPos = firstPosition ?: ChessBoardEngine.initialPosition(variant)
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
        for (rawTok in stripped.toString().split(wsRegex)) {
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

        // UCI, including Chess960 king-to-rook castling and Crazyhouse drops.
        legal.firstOrNull { it.uci.equals(cleaned, ignoreCase = true) }?.let { return it }

        val normalized = cleaned.replace('0', 'O')
        if (normalized == "O-O" || normalized == "O-O-O") {
            val isKingside = normalized == "O-O"
            return legal.firstOrNull { it.isCastle && (if (isKingside) it.to.file == 6 else it.to.file == 2) }
        }
        // Accept the abbreviated pawn-drop notation used by some PGN exporters.
        if (cleaned.startsWith('@')) {
            return legal.firstOrNull { it.dropPiece == PieceType.PAWN && it.to.algebraic == cleaned.drop(1) }
        }

        // Parse SAN/long algebraic into constraints instead of generating SAN for
        // every legal move. This avoids repeated full move generation per token.
        // Tolerate a missing capture marker, but never guess among ambiguous moves.
        val match = SAN_PATTERN.matchEntire(cleaned) ?: return null
        val pieceType = match.groupValues[1].firstOrNull()?.let { PieceType.fromChar(it) } ?: PieceType.PAWN
        val disambig = match.groupValues[2]
        val fromFile = disambig.firstOrNull { it in 'a'..'h' }?.minus('a')
        val fromRank = disambig.firstOrNull { it in '1'..'8' }?.minus('1')
        val captureSpecified = match.groupValues[3].equals("x", ignoreCase = true)
        val destSq = Square.fromAlgebraic(match.groupValues[4]) ?: return null
        val promo = match.groupValues[5].firstOrNull()?.let { PieceType.fromChar(it) }
        if (promo == PieceType.KING && pos.variant != ChessVariant.ANTICHESS) return null
        return legal.filter { mv ->
            val piece = if (mv.dropPiece == null && !mv.isCastle) pos.pieceAt(mv.from) else null
            piece?.type == pieceType && mv.to == destSq && mv.promotion == promo &&
                (!captureSpecified || pos.pieceAt(mv.to) != null || mv.isEnPassant) &&
                (fromFile == null || mv.from.file == fromFile) &&
                (fromRank == null || mv.from.rank == fromRank)
        }.singleOrNull()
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

    data class MultiPgnEntry(
        val index: Int,
        val rawPgn: String,
        val whiteName: String,
        val blackName: String,
        val result: String,
        val date: String,
        val event: String,
        val opening: String
    )

    /**
     * Splits a single- or multi-game PGN text/file into individual game chunks while keeping
     * brace comments (`{ ... }`) intact so `[tag]` strings inside annotations never split a game.
     */
    fun splitMultiGamePgn(rawText: String, maxGames: Int = 200): List<MultiPgnEntry> {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isBlank()) return emptyList()

        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        var seenMovetext = false
        var braceDepth = 0

        for (line in normalized.lineSequence()) {
            val trimmed = line.trim()
            val isHeaderLine = braceDepth == 0 && trimmed.startsWith("[") && headerRegex.matches(trimmed)

            if (isHeaderLine && seenMovetext && current.isNotBlank()) {
                chunks.add(current.toString().trim())
                if (chunks.size >= maxGames) {
                    current.setLength(0)
                    break
                }
                current.setLength(0)
                seenMovetext = false
            }

            if (current.isNotEmpty()) current.append('\n')
            current.append(line)

            if (!isHeaderLine && trimmed.isNotEmpty()) {
                for (ch in line) {
                    when (ch) {
                        '{' -> braceDepth++
                        '}' -> if (braceDepth > 0) braceDepth--
                    }
                }
                seenMovetext = true
            }
        }
        if (current.isNotBlank() && chunks.size < maxGames) {
            chunks.add(current.toString().trim())
        }

        return chunks.mapIndexedNotNull { idx, chunk ->
            if (chunk.isBlank()) return@mapIndexedNotNull null
            val headers = mutableMapOf<String, String>()
            val bodyLines = mutableListOf<String>()
            var headerEnded = false
            for (rawLine in chunk.lineSequence()) {
                val trimmedLine = rawLine.trim()
                val match = if (!headerEnded && trimmedLine.startsWith("[")) headerRegex.matchEntire(trimmedLine) else null
                if (match != null) {
                    headers[match.groupValues[1]] = match.groupValues[2]
                } else {
                    if (trimmedLine.isNotEmpty()) headerEnded = true
                    bodyLines.add(rawLine)
                }
            }
            val moveBody = bodyLines.joinToString(" ").trim()
            if (moveBody.isBlank()) return@mapIndexedNotNull null
            MultiPgnEntry(
                index = idx,
                rawPgn = chunk,
                whiteName = headers["White"]?.takeIf { it.isNotBlank() } ?: "White",
                blackName = headers["Black"]?.takeIf { it.isNotBlank() } ?: "Black",
                result = headers["Result"]?.takeIf { it.isNotBlank() } ?: "*",
                date = headers["Date"]?.takeIf { it.isNotBlank() && it != "????.??.??" }.orEmpty(),
                event = headers["Event"]?.takeIf { it.isNotBlank() && it != "?" }.orEmpty(),
                opening = headers["Opening"]?.takeIf { it.isNotBlank() }
                    ?: headers["ECO"]?.takeIf { it.isNotBlank() }.orEmpty()
            )
        }
    }
}

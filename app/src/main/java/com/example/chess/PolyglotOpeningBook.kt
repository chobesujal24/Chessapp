package com.example.chess

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** One opening book suggestion decoded from a Polyglot `.bin` or annotated `.epd` book. */
data class BookMoveEntry(
    val uci: String,
    val san: String,
    val weight: Int,
    val probability: Float,
    val annotation: String = ""
) {
    val badgeText: String
        get() = if (probability > 0f) "${(probability * 100f).roundToInt().coerceIn(1, 100)}%" else "BK"
}

enum class OpeningBookFormat(val label: String) {
    POLYGLOT_BIN("Polyglot .bin"),
    EPD("Annotated .epd")
}

/**
 * Standard Polyglot 64-bit Zobrist hashing + binary `.bin` reader and `.epd` annotated book parser.
 *
 * Uses the canonical 781-entry Polyglot Random64 specification table (compatible with Cerebellum,
 * Perfect, Rodent, Komodo, Lichess, and A.C.A.S. `.bin` opening books).
 */
class PolyglotOpeningBook private constructor(
    val name: String,
    val format: OpeningBookFormat,
    val entryCount: Int,
    private val binBytes: ByteArray?,
    private val epdMap: Map<String, List<RawEpdMove>>
) {
    private data class RawEpdMove(
        val sanOrUci: String,
        val weight: Int,
        val annotation: String
    )

    fun lookup(pos: ChessPosition, maxMoves: Int = 5): List<BookMoveEntry> {
        // Polyglot uses orthodox castling rights; it does not encode Chess960 rook files.
        if (pos.variant != ChessVariant.STANDARD) {
            return emptyList()
        }
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) return emptyList()
        return when (format) {
            OpeningBookFormat.POLYGLOT_BIN -> lookupBin(pos, legal, maxMoves)
            OpeningBookFormat.EPD -> lookupEpd(pos, legal, maxMoves)
        }
    }

    private fun lookupBin(pos: ChessPosition, legal: List<ChessMove>, maxMoves: Int): List<BookMoveEntry> {
        val data = binBytes ?: return emptyList()
        val totalRecords = data.size / RECORD_SIZE
        if (totalRecords == 0) return emptyList()
        val key = zobristHash(pos)
        val firstIdx = lowerBound(data, totalRecords, key)
        if (firstIdx >= totalRecords || readKey(data, firstIdx) != key) return emptyList()

        val legalByUci = legal.associateBy { it.uci.lowercase() }
        // Aggregate as we scan instead of allocating one object for every record.
        // A legal move may occur many times and total weights can exceed Int.MAX_VALUE.
        val grouped = LinkedHashMap<String, Pair<ChessMove, Long>>()
        var i = firstIdx
        while (i < totalRecords && readKey(data, i) == key) {
            val rawMove = readUShort(data, i * RECORD_SIZE + 8)
            val weight = readUShort(data, i * RECORD_SIZE + 10)
            if (weight > 0) {
                val uci = decodePolyglotMove(rawMove, pos)
                val move = legalByUci[uci]
                if (move != null) {
                    val previous = grouped[move.uci]?.second ?: 0L
                    grouped[move.uci] = move to (previous + weight.toLong())
                }
            }
            i++
        }
        if (grouped.isEmpty()) return emptyList()
        val sorted = grouped.values.sortedByDescending { it.second }
        val totalWeight = sorted.sumOf { it.second }.toDouble()
        return sorted.take(maxMoves.coerceIn(1, 12)).map { (move, w) ->
            BookMoveEntry(
                uci = move.uci,
                san = ChessBoardEngine.moveToSan(pos, move),
                weight = w.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                probability = (w / totalWeight).toFloat().coerceIn(0f, 1f)
            )
        }
    }

    private fun lookupEpd(pos: ChessPosition, legal: List<ChessMove>, maxMoves: Int): List<BookMoveEntry> {
        val exactKey = epdKeyFromFen(pos.toFen())
        val rawMoves = epdMap[exactKey]
            ?: if (pos.enPassantSquare != null && !hasPseudoLegalEnPassant(pos)) {
                epdMap[epdKeyWithoutEnPassant(exactKey)]
            } else {
                null
            }
            ?: return emptyList()
        val legalByUci = legal.associateBy { it.uci.lowercase() }
        val legalBySan = legal.associateBy { normalizeSan(ChessBoardEngine.moveToSan(pos, it)) }

        val resolved = mutableListOf<Triple<ChessMove, Int, String>>()
        val seen = HashSet<String>()
        for (rm in rawMoves) {
            val m = legalByUci[rm.sanOrUci.lowercase()]
                ?: legalBySan[normalizeSan(rm.sanOrUci)]
                ?: continue
            if (seen.add(m.uci)) {
                resolved.add(Triple(m, rm.weight.coerceAtLeast(1), rm.annotation))
            }
        }
        if (resolved.isEmpty()) return emptyList()
        val sorted = resolved.sortedByDescending { it.second }
        return sorted.take(maxMoves.coerceIn(1, 12)).map { (move, w, note) ->
            BookMoveEntry(
                uci = move.uci,
                san = ChessBoardEngine.moveToSan(pos, move),
                weight = w,
                // EPD bm/pv order is not a statistical distribution.
                probability = 0f,
                annotation = note
            )
        }
    }

    companion object {
        const val RECORD_SIZE = 16
        const val MAX_BOOK_BYTES = 32 * 1024 * 1024 // 32 MB safety cap
        private const val MAX_EPD_LINES = 100_000
        private const val MAX_EPD_MOVES = 400_000
        private const val MAX_EPD_LINE_CHARS = 8192
        private val COMMENT_REGEX = Regex("\\bc0\\s+\"([^\"]*)\"")
        private val WS_REGEX = Regex("""\s+""")

        fun fromBinBytes(name: String, bytes: ByteArray): Result<PolyglotOpeningBook> = runCatching {
            require(bytes.size >= RECORD_SIZE) { "Polyglot .bin file is empty or too small." }
            require(bytes.size % RECORD_SIZE == 0) { "Invalid Polyglot .bin alignment (size must be a multiple of 16 bytes)." }
            require(bytes.size <= MAX_BOOK_BYTES) { "Opening book exceeds 32 MB limit." }
            val count = bytes.size / RECORD_SIZE
            var sorted = true
            var prev = readKey(bytes, 0)
            for (i in 1 until count) {
                val cur = readKey(bytes, i)
                if (java.lang.Long.compareUnsigned(cur, prev) < 0) {
                    sorted = false
                    break
                }
                prev = cur
            }
            val finalBytes = if (sorted) bytes else sortBinRecords(bytes, count)
            PolyglotOpeningBook(
                name = name.ifBlank { "Polyglot Book" },
                format = OpeningBookFormat.POLYGLOT_BIN,
                entryCount = count,
                binBytes = finalBytes,
                epdMap = emptyMap()
            )
        }

        fun fromEpdText(name: String, text: String): Result<PolyglotOpeningBook> = runCatching {
            val map = HashMap<String, MutableList<RawEpdMove>>()
            val normalizedText = text.removePrefix("\uFEFF")
            require(normalizedText.length <= MAX_BOOK_BYTES) { "Opening book exceeds 32 MB limit." }
            var moveCount = 0
            var lineCount = 0
            for (rawLine in normalizedText.lineSequence()) {
                require(rawLine.length <= MAX_EPD_LINE_CHARS) { "EPD line exceeds 8192 characters." }
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
                require(++lineCount <= MAX_EPD_LINES) { "EPD book exceeds 100,000 positions." }
                val tokens = line.split(WS_REGEX, limit = 5)
                if (tokens.size < 5) continue
                val key = "${tokens[0]} ${tokens[1]} ${tokens[2]} ${tokens[3]}"
                val opsPart = tokens[4]
                val comment = COMMENT_REGEX.find(opsPart)?.groupValues?.get(1).orEmpty()
                val ops = splitEpdOpcodes(opsPart)
                val bucket = map.getOrPut(key) { mutableListOf() }
                for (op in ops) {
                    val cleanOp = op.trim()
                    when {
                        cleanOp.startsWith("bm ") -> {
                            val moves = cleanOp.removePrefix("bm ").trim().split(WS_REGEX)
                            moves.forEachIndexed { idx, tok ->
                                if (tok.isNotBlank()) {
                                    bucket.add(RawEpdMove(tok, (100 - idx * 15).coerceAtLeast(25), comment))
                                    require(++moveCount <= MAX_EPD_MOVES) { "EPD book exceeds 400,000 moves." }
                                }
                            }
                        }
                        cleanOp.startsWith("pm ") -> {
                            val tok = cleanOp.removePrefix("pm ").trim().substringBefore(' ')
                            if (tok.isNotBlank()) {
                                bucket.add(RawEpdMove(tok, 60, comment))
                                require(++moveCount <= MAX_EPD_MOVES) { "EPD book exceeds 400,000 moves." }
                            }
                        }
                        cleanOp.startsWith("pv ") -> {
                            val tok = cleanOp.removePrefix("pv ").trim().substringBefore(' ')
                            if (tok.isNotBlank()) {
                                bucket.add(RawEpdMove(tok, 45, comment))
                                require(++moveCount <= MAX_EPD_MOVES) { "EPD book exceeds 400,000 moves." }
                            }
                        }
                    }
                }
                if (bucket.isEmpty()) map.remove(key)
            }
            require(moveCount > 0) { "No annotated bm/pm/pv moves found in .epd file." }
            PolyglotOpeningBook(
                name = name.ifBlank { "EPD Book" },
                format = OpeningBookFormat.EPD,
                entryCount = map.size,
                binBytes = null,
                epdMap = map
            )
        }

        fun loadFile(file: File): Result<PolyglotOpeningBook> = runCatching {
            require(file.exists() && file.isFile) { "Opening book file not found." }
            require(file.length() <= MAX_BOOK_BYTES) { "Opening book exceeds 32 MB limit." }
            val ext = file.extension.lowercase()
            if (ext == "epd") {
                fromEpdText(file.name, file.readText(Charsets.UTF_8)).getOrThrow()
            } else {
                fromBinBytes(file.name, file.readBytes()).getOrThrow()
            }
        }

        /** Encodes a single 16-byte Polyglot `.bin` record. */
        fun encodeRecord(
            key: Long,
            fromFile: Int,
            fromRank: Int,
            toFile: Int,
            toRank: Int,
            promo: Int = 0,
            weight: Int = 100,
            learn: Int = 0
        ): ByteArray {
            val moveBits = (toFile and 7) or
                ((toRank and 7) shl 3) or
                ((fromFile and 7) shl 6) or
                ((fromRank and 7) shl 9) or
                ((promo and 7) shl 12)
            return ByteBuffer.allocate(RECORD_SIZE).order(ByteOrder.BIG_ENDIAN)
                .putLong(key)
                .putShort(moveBits.toShort())
                .putShort(weight.coerceIn(0, 65535).toShort())
                .putInt(learn)
                .array()
        }

        /** Computes the canonical 64-bit Polyglot Zobrist hash for [pos]. */
        fun zobristHash(pos: ChessPosition): Long {
            var h = 0L
            for (rank in 0..7) {
                for (file in 0..7) {
                    val piece = pos.board[rank * 8 + file] ?: continue
                    val pIdx = polyglotPieceIndex(piece)
                    h = h xor POLYGLOT_RANDOM_64[64 * pIdx + 8 * rank + file]
                }
            }
            val cast = pos.castlingRights
            if ('K' in cast) h = h xor POLYGLOT_RANDOM_64[768]
            if ('Q' in cast) h = h xor POLYGLOT_RANDOM_64[769]
            if ('k' in cast) h = h xor POLYGLOT_RANDOM_64[770]
            if ('q' in cast) h = h xor POLYGLOT_RANDOM_64[771]

            // Canonical Polyglot spec (Fabien Letouzey / Stockfish / python-chess):
            // XOR the en-passant file key iff an adjacent friendly pawn can make a
            // pseudo-legal en-passant capture. Pins are intentionally NOT excluded.
            val ep = pos.enPassantSquare
            if (ep != null && hasPseudoLegalEnPassant(pos)) {
                h = h xor POLYGLOT_RANDOM_64[772 + ep.file]
            }
            if (pos.sideToMove == PieceColor.WHITE) {
                h = h xor POLYGLOT_RANDOM_64[780]
            }
            return h
        }

        /**
         * Returns true when [pos] has a structurally valid en-passant target square with
         * an opposing pawn on the pushed rank and at least one horizontally adjacent friendly
         * pawn (pseudo-legal check; pinned pawns intentionally still return true per Polyglot spec).
         */
        internal fun hasPseudoLegalEnPassant(pos: ChessPosition): Boolean {
            val ep = pos.enPassantSquare ?: return false
            val expectedEpRank = if (pos.sideToMove == PieceColor.WHITE) 5 else 2
            if (ep.rank != expectedEpRank) return false
            if (pos.board[ep.rank * 8 + ep.file] != null) return false
            val adjRank = if (pos.sideToMove == PieceColor.WHITE) 4 else 3
            val pushedPawn = Piece(pos.sideToMove.opposite(), PieceType.PAWN)
            if (pos.board[adjRank * 8 + ep.file] != pushedPawn) return false
            val capturingPawn = Piece(pos.sideToMove, PieceType.PAWN)
            val left = ep.file > 0 && pos.board[adjRank * 8 + (ep.file - 1)] == capturingPawn
            val right = ep.file < 7 && pos.board[adjRank * 8 + (ep.file + 1)] == capturingPawn
            return left || right
        }

        private fun polyglotPieceIndex(piece: Piece): Int {
            val base = when (piece.type) {
                PieceType.PAWN -> 0
                PieceType.KNIGHT -> 2
                PieceType.BISHOP -> 4
                PieceType.ROOK -> 6
                PieceType.QUEEN -> 8
                PieceType.KING -> 10
            }
            return if (piece.color == PieceColor.WHITE) base + 1 else base
        }

        internal fun decodePolyglotMove(rawMove: Int, pos: ChessPosition): String {
            val toFile = rawMove and 7
            val toRank = (rawMove ushr 3) and 7
            val fromFile = (rawMove ushr 6) and 7
            val fromRank = (rawMove ushr 9) and 7
            val promo = (rawMove ushr 12) and 7
            // Reject corrupted promotion codes (5..7) rather than silently treating them as quiet moves.
            val promoChar = when (promo) {
                0 -> ""
                1 -> "n"
                2 -> "b"
                3 -> "r"
                4 -> "q"
                else -> return ""
            }
            val fromSq = "${'a' + fromFile}${fromRank + 1}"
            val toSqRaw = "${'a' + toFile}${toRank + 1}"
            val fromPiece = pos.board[fromRank * 8 + fromFile]
            val toSq = if (fromPiece?.type == PieceType.KING && pos.variant == ChessVariant.STANDARD) {
                when (fromSq + toSqRaw) {
                    "e1h1" -> "g1"
                    "e1a1" -> "c1"
                    "e8h8" -> "g8"
                    "e8a8" -> "c8"
                    else -> toSqRaw
                }
            } else toSqRaw
            return "$fromSq$toSq$promoChar"
        }

        private fun epdKeyFromFen(fen: String): String {
            val parts = fen.trim().split(WS_REGEX)
            return if (parts.size >= 4) "${parts[0]} ${parts[1]} ${parts[2]} ${parts[3]}" else fen.trim()
        }

        private fun epdKeyWithoutEnPassant(epdKey: String): String {
            val parts = epdKey.split(' ')
            return if (parts.size >= 4) "${parts[0]} ${parts[1]} ${parts[2]} -" else epdKey
        }

        /** Splits EPD opcode statements on `;` while ignoring semicolons inside quoted strings. */
        private fun splitEpdOpcodes(opsPart: String): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            var inQuotes = false
            var escaped = false
            for (ch in opsPart) {
                when {
                    escaped -> {
                        cur.append(ch)
                        escaped = false
                    }
                    ch == '\\' && inQuotes -> {
                        cur.append(ch)
                        escaped = true
                    }
                    ch == '"' -> {
                        inQuotes = !inQuotes
                        cur.append(ch)
                    }
                    ch == ';' && !inQuotes -> {
                        out.add(cur.toString())
                        cur.setLength(0)
                    }
                    else -> cur.append(ch)
                }
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
            return out
        }

        private fun normalizeSan(san: String): String =
            san.trim().trimEnd('+', '#', '!', '?').replace("0-0-0", "O-O-O").replace("0-0", "O-O")

        private fun readKey(data: ByteArray, recordIdx: Int): Long {
            val off = recordIdx * RECORD_SIZE
            var v = 0L
            for (b in 0..7) {
                v = (v shl 8) or (data[off + b].toLong() and 0xFFL)
            }
            return v
        }

        private fun readUShort(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

        private fun lowerBound(data: ByteArray, count: Int, target: Long): Int {
            var lo = 0
            var hi = count
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (java.lang.Long.compareUnsigned(readKey(data, mid), target) < 0) {
                    lo = mid + 1
                } else {
                    hi = mid
                }
            }
            return lo
        }

        // In-place heapsort on one byte copy avoids millions of boxed Int indices
        // (and their temporary sort array) for large, unsorted books.
        private fun sortBinRecords(bytes: ByteArray, count: Int): ByteArray {
            val out = bytes.copyOf()
            val temp = ByteArray(RECORD_SIZE)
            fun swap(a: Int, b: Int) {
                if (a == b) return
                val x = a * RECORD_SIZE
                val y = b * RECORD_SIZE
                System.arraycopy(out, x, temp, 0, RECORD_SIZE)
                System.arraycopy(out, y, out, x, RECORD_SIZE)
                System.arraycopy(temp, 0, out, y, RECORD_SIZE)
            }
            fun siftDown(start: Int, end: Int) {
                var root = start
                while (root < end / 2) {
                    var child = root * 2 + 1
                    if (child + 1 < end && java.lang.Long.compareUnsigned(readKey(out, child), readKey(out, child + 1)) < 0) child++
                    if (java.lang.Long.compareUnsigned(readKey(out, root), readKey(out, child)) >= 0) return
                    swap(root, child)
                    root = child
                }
            }
            for (i in count / 2 - 1 downTo 0) siftDown(i, count)
            for (end in count - 1 downTo 1) {
                swap(0, end)
                siftDown(0, end)
            }
            return out
        }

        // Canonical 781-entry Polyglot Random64 specification keys (Fabien Letouzey).
        private val POLYGLOT_RANDOM_64: LongArray = longArrayOf(
        0x9d39247e33776d41UL.toLong(), 0x2af7398005aaa5c7UL.toLong(), 0x44db015024623547UL.toLong(), 0x9c15f73e62a76ae2UL.toLong(),
        0x75834465489c0c89UL.toLong(), 0x3290ac3a203001bfUL.toLong(), 0x0fbbad1f61042279UL.toLong(), 0xe83a908ff2fb60caUL.toLong(),
        0x0d7e765d58755c10UL.toLong(), 0x1a083822ceafe02dUL.toLong(), 0x9605d5f0e25ec3b0UL.toLong(), 0xd021ff5cd13a2ed5UL.toLong(),
        0x40bdf15d4a672e32UL.toLong(), 0x011355146fd56395UL.toLong(), 0x5db4832046f3d9e5UL.toLong(), 0x239f8b2d7ff719ccUL.toLong(),
        0x05d1a1ae85b49aa1UL.toLong(), 0x679f848f6e8fc971UL.toLong(), 0x7449bbff801fed0bUL.toLong(), 0x7d11cdb1c3b7adf0UL.toLong(),
        0x82c7709e781eb7ccUL.toLong(), 0xf3218f1c9510786cUL.toLong(), 0x331478f3af51bbe6UL.toLong(), 0x4bb38de5e7219443UL.toLong(),
        0xaa649c6ebcfd50fcUL.toLong(), 0x8dbd98a352afd40bUL.toLong(), 0x87d2074b81d79217UL.toLong(), 0x19f3c751d3e92ae1UL.toLong(),
        0xb4ab30f062b19abfUL.toLong(), 0x7b0500ac42047ac4UL.toLong(), 0xc9452ca81a09d85dUL.toLong(), 0x24aa6c514da27500UL.toLong(),
        0x4c9f34427501b447UL.toLong(), 0x14a68fd73c910841UL.toLong(), 0xa71b9b83461cbd93UL.toLong(), 0x03488b95b0f1850fUL.toLong(),
        0x637b2b34ff93c040UL.toLong(), 0x09d1bc9a3dd90a94UL.toLong(), 0x3575668334a1dd3bUL.toLong(), 0x735e2b97a4c45a23UL.toLong(),
        0x18727070f1bd400bUL.toLong(), 0x1fcbacd259bf02e7UL.toLong(), 0xd310a7c2ce9b6555UL.toLong(), 0xbf983fe0fe5d8244UL.toLong(),
        0x9f74d14f7454a824UL.toLong(), 0x51ebdc4ab9ba3035UL.toLong(), 0x5c82c505db9ab0faUL.toLong(), 0xfcf7fe8a3430b241UL.toLong(),
        0x3253a729b9ba3ddeUL.toLong(), 0x8c74c368081b3075UL.toLong(), 0xb9bc6c87167c33e7UL.toLong(), 0x7ef48f2b83024e20UL.toLong(),
        0x11d505d4c351bd7fUL.toLong(), 0x6568fca92c76a243UL.toLong(), 0x4de0b0f40f32a7b8UL.toLong(), 0x96d693460cc37e5dUL.toLong(),
        0x42e240cb63689f2fUL.toLong(), 0x6d2bdcdae2919661UL.toLong(), 0x42880b0236e4d951UL.toLong(), 0x5f0f4a5898171bb6UL.toLong(),
        0x39f890f579f92f88UL.toLong(), 0x93c5b5f47356388bUL.toLong(), 0x63dc359d8d231b78UL.toLong(), 0xec16ca8aea98ad76UL.toLong(),
        0x5355f900c2a82dc7UL.toLong(), 0x07fb9f855a997142UL.toLong(), 0x5093417aa8a7ed5eUL.toLong(), 0x7bcbc38da25a7f3cUL.toLong(),
        0x19fc8a768cf4b6d4UL.toLong(), 0x637a7780decfc0d9UL.toLong(), 0x8249a47aee0e41f7UL.toLong(), 0x79ad695501e7d1e8UL.toLong(),
        0x14acbaf4777d5776UL.toLong(), 0xf145b6beccdea195UL.toLong(), 0xdabf2ac8201752fcUL.toLong(), 0x24c3c94df9c8d3f6UL.toLong(),
        0xbb6e2924f03912eaUL.toLong(), 0x0ce26c0b95c980d9UL.toLong(), 0xa49cd132bfbf7cc4UL.toLong(), 0xe99d662af4243939UL.toLong(),
        0x27e6ad7891165c3fUL.toLong(), 0x8535f040b9744ff1UL.toLong(), 0x54b3f4fa5f40d873UL.toLong(), 0x72b12c32127fed2bUL.toLong(),
        0xee954d3c7b411f47UL.toLong(), 0x9a85ac909a24eaa1UL.toLong(), 0x70ac4cd9f04f21f5UL.toLong(), 0xf9b89d3e99a075c2UL.toLong(),
        0x87b3e2b2b5c907b1UL.toLong(), 0xa366e5b8c54f48b8UL.toLong(), 0xae4a9346cc3f7cf2UL.toLong(), 0x1920c04d47267bbdUL.toLong(),
        0x87bf02c6b49e2ae9UL.toLong(), 0x092237ac237f3859UL.toLong(), 0xff07f64ef8ed14d0UL.toLong(), 0x8de8dca9f03cc54eUL.toLong(),
        0x9c1633264db49c89UL.toLong(), 0xb3f22c3d0b0b38edUL.toLong(), 0x390e5fb44d01144bUL.toLong(), 0x5bfea5b4712768e9UL.toLong(),
        0x1e1032911fa78984UL.toLong(), 0x9a74acb964e78cb3UL.toLong(), 0x4f80f7a035dafb04UL.toLong(), 0x6304d09a0b3738c4UL.toLong(),
        0x2171e64683023a08UL.toLong(), 0x5b9b63eb9ceff80cUL.toLong(), 0x506aacf489889342UL.toLong(), 0x1881afc9a3a701d6UL.toLong(),
        0x6503080440750644UL.toLong(), 0xdfd395339cdbf4a7UL.toLong(), 0xef927dbcf00c20f2UL.toLong(), 0x7b32f7d1e03680ecUL.toLong(),
        0xb9fd7620e7316243UL.toLong(), 0x05a7e8a57db91b77UL.toLong(), 0xb5889c6e15630a75UL.toLong(), 0x4a750a09ce9573f7UL.toLong(),
        0xcf464cec899a2f8aUL.toLong(), 0xf538639ce705b824UL.toLong(), 0x3c79a0ff5580ef7fUL.toLong(), 0xede6c87f8477609dUL.toLong(),
        0x799e81f05bc93f31UL.toLong(), 0x86536b8cf3428a8cUL.toLong(), 0x97d7374c60087b73UL.toLong(), 0xa246637cff328532UL.toLong(),
        0x043fcae60cc0eba0UL.toLong(), 0x920e449535dd359eUL.toLong(), 0x70eb093b15b290ccUL.toLong(), 0x73a1921916591cbdUL.toLong(),
        0x56436c9fe1a1aa8dUL.toLong(), 0xefac4b70633b8f81UL.toLong(), 0xbb215798d45df7afUL.toLong(), 0x45f20042f24f1768UL.toLong(),
        0x930f80f4e8eb7462UL.toLong(), 0xff6712ffcfd75ea1UL.toLong(), 0xae623fd67468aa70UL.toLong(), 0xdd2c5bc84bc8d8fcUL.toLong(),
        0x7eed120d54cf2dd9UL.toLong(), 0x22fe545401165f1cUL.toLong(), 0xc91800e98fb99929UL.toLong(), 0x808bd68e6ac10365UL.toLong(),
        0xdec468145b7605f6UL.toLong(), 0x1bede3a3aef53302UL.toLong(), 0x43539603d6c55602UL.toLong(), 0xaa969b5c691ccb7aUL.toLong(),
        0xa87832d392efee56UL.toLong(), 0x65942c7b3c7e11aeUL.toLong(), 0xded2d633cad004f6UL.toLong(), 0x21f08570f420e565UL.toLong(),
        0xb415938d7da94e3cUL.toLong(), 0x91b859e59ecb6350UL.toLong(), 0x10cff333e0ed804aUL.toLong(), 0x28aed140be0bb7ddUL.toLong(),
        0xc5cc1d89724fa456UL.toLong(), 0x5648f680f11a2741UL.toLong(), 0x2d255069f0b7dab3UL.toLong(), 0x9bc5a38ef729abd4UL.toLong(),
        0xef2f054308f6a2bcUL.toLong(), 0xaf2042f5cc5c2858UL.toLong(), 0x480412bab7f5be2aUL.toLong(), 0xaef3af4a563dfe43UL.toLong(),
        0x19afe59ae451497fUL.toLong(), 0x52593803dff1e840UL.toLong(), 0xf4f076e65f2ce6f0UL.toLong(), 0x11379625747d5af3UL.toLong(),
        0xbce5d2248682c115UL.toLong(), 0x9da4243de836994fUL.toLong(), 0x066f70b33fe09017UL.toLong(), 0x4dc4de189b671a1cUL.toLong(),
        0x51039ab7712457c3UL.toLong(), 0xc07a3f80c31fb4b4UL.toLong(), 0xb46ee9c5e64a6e7cUL.toLong(), 0xb3819a42abe61c87UL.toLong(),
        0x21a007933a522a20UL.toLong(), 0x2df16f761598aa4fUL.toLong(), 0x763c4a1371b368fdUL.toLong(), 0xf793c46702e086a0UL.toLong(),
        0xd7288e012aeb8d31UL.toLong(), 0xde336a2a4bc1c44bUL.toLong(), 0x0bf692b38d079f23UL.toLong(), 0x2c604a7a177326b3UL.toLong(),
        0x4850e73e03eb6064UL.toLong(), 0xcfc447f1e53c8e1bUL.toLong(), 0xb05ca3f564268d99UL.toLong(), 0x9ae182c8bc9474e8UL.toLong(),
        0xa4fc4bd4fc5558caUL.toLong(), 0xe755178d58fc4e76UL.toLong(), 0x69b97db1a4c03dfeUL.toLong(), 0xf9b5b7c4acc67c96UL.toLong(),
        0xfc6a82d64b8655fbUL.toLong(), 0x9c684cb6c4d24417UL.toLong(), 0x8ec97d2917456ed0UL.toLong(), 0x6703df9d2924e97eUL.toLong(),
        0xc547f57e42a7444eUL.toLong(), 0x78e37644e7cad29eUL.toLong(), 0xfe9a44e9362f05faUL.toLong(), 0x08bd35cc38336615UL.toLong(),
        0x9315e5eb3a129aceUL.toLong(), 0x94061b871e04df75UL.toLong(), 0xdf1d9f9d784ba010UL.toLong(), 0x3bba57b68871b59dUL.toLong(),
        0xd2b7adeeded1f73fUL.toLong(), 0xf7a255d83bc373f8UL.toLong(), 0xd7f4f2448c0ceb81UL.toLong(), 0xd95be88cd210ffa7UL.toLong(),
        0x336f52f8ff4728e7UL.toLong(), 0xa74049dac312ac71UL.toLong(), 0xa2f61bb6e437fdb5UL.toLong(), 0x4f2a5cb07f6a35b3UL.toLong(),
        0x87d380bda5bf7859UL.toLong(), 0x16b9f7e06c453a21UL.toLong(), 0x7ba2484c8a0fd54eUL.toLong(), 0xf3a678cad9a2e38cUL.toLong(),
        0x39b0bf7dde437ba2UL.toLong(), 0xfcaf55c1bf8a4424UL.toLong(), 0x18fcf680573fa594UL.toLong(), 0x4c0563b89f495ac3UL.toLong(),
        0x40e087931a00930dUL.toLong(), 0x8cffa9412eb642c1UL.toLong(), 0x68ca39053261169fUL.toLong(), 0x7a1ee967d27579e2UL.toLong(),
        0x9d1d60e5076f5b6fUL.toLong(), 0x3810e399b6f65ba2UL.toLong(), 0x32095b6d4ab5f9b1UL.toLong(), 0x35cab62109dd038aUL.toLong(),
        0xa90b24499fcfafb1UL.toLong(), 0x77a225a07cc2c6bdUL.toLong(), 0x513e5e634c70e331UL.toLong(), 0x4361c0ca3f692f12UL.toLong(),
        0xd941aca44b20a45bUL.toLong(), 0x528f7c8602c5807bUL.toLong(), 0x52ab92beb9613989UL.toLong(), 0x9d1dfa2efc557f73UL.toLong(),
        0x722ff175f572c348UL.toLong(), 0x1d1260a51107fe97UL.toLong(), 0x7a249a57ec0c9ba2UL.toLong(), 0x04208fe9e8f7f2d6UL.toLong(),
        0x5a110c6058b920a0UL.toLong(), 0x0cd9a497658a5698UL.toLong(), 0x56fd23c8f9715a4cUL.toLong(), 0x284c847b9d887aaeUL.toLong(),
        0x04feabfbbdb619cbUL.toLong(), 0x742e1e651c60ba83UL.toLong(), 0x9a9632e65904ad3cUL.toLong(), 0x881b82a13b51b9e2UL.toLong(),
        0x506e6744cd974924UL.toLong(), 0xb0183db56ffc6a79UL.toLong(), 0x0ed9b915c66ed37eUL.toLong(), 0x5e11e86d5873d484UL.toLong(),
        0xf678647e3519ac6eUL.toLong(), 0x1b85d488d0f20cc5UL.toLong(), 0xdab9fe6525d89021UL.toLong(), 0x0d151d86adb73615UL.toLong(),
        0xa865a54edcc0f019UL.toLong(), 0x93c42566aef98ffbUL.toLong(), 0x99e7afeabe000731UL.toLong(), 0x48cbff086ddf285aUL.toLong(),
        0x7f9b6af1ebf78bafUL.toLong(), 0x58627e1a149bba21UL.toLong(), 0x2cd16e2abd791e33UL.toLong(), 0xd363eff5f0977996UL.toLong(),
        0x0ce2a38c344a6eedUL.toLong(), 0x1a804aadb9cfa741UL.toLong(), 0x907f30421d78c5deUL.toLong(), 0x501f65edb3034d07UL.toLong(),
        0x37624ae5a48fa6e9UL.toLong(), 0x957baf61700cff4eUL.toLong(), 0x3a6c27934e31188aUL.toLong(), 0xd49503536abca345UL.toLong(),
        0x088e049589c432e0UL.toLong(), 0xf943aee7febf21b8UL.toLong(), 0x6c3b8e3e336139d3UL.toLong(), 0x364f6ffa464ee52eUL.toLong(),
        0xd60f6dcedc314222UL.toLong(), 0x56963b0dca418fc0UL.toLong(), 0x16f50edf91e513afUL.toLong(), 0xef1955914b609f93UL.toLong(),
        0x565601c0364e3228UL.toLong(), 0xecb53939887e8175UL.toLong(), 0xbac7a9a18531294bUL.toLong(), 0xb344c470397bba52UL.toLong(),
        0x65d34954daf3cebdUL.toLong(), 0xb4b81b3fa97511e2UL.toLong(), 0xb422061193d6f6a7UL.toLong(), 0x071582401c38434dUL.toLong(),
        0x7a13f18bbedc4ff5UL.toLong(), 0xbc4097b116c524d2UL.toLong(), 0x59b97885e2f2ea28UL.toLong(), 0x99170a5dc3115544UL.toLong(),
        0x6f423357e7c6a9f9UL.toLong(), 0x325928ee6e6f8794UL.toLong(), 0xd0e4366228b03343UL.toLong(), 0x565c31f7de89ea27UL.toLong(),
        0x30f5611484119414UL.toLong(), 0xd873db391292ed4fUL.toLong(), 0x7bd94e1d8e17debcUL.toLong(), 0xc7d9f16864a76e94UL.toLong(),
        0x947ae053ee56e63cUL.toLong(), 0xc8c93882f9475f5fUL.toLong(), 0x3a9bf55ba91f81caUL.toLong(), 0xd9a11fbb3d9808e4UL.toLong(),
        0x0fd22063edc29fcaUL.toLong(), 0xb3f256d8aca0b0b9UL.toLong(), 0xb03031a8b4516e84UL.toLong(), 0x35dd37d5871448afUL.toLong(),
        0xe9f6082b05542e4eUL.toLong(), 0xebfafa33d7254b59UL.toLong(), 0x9255abb50d532280UL.toLong(), 0xb9ab4ce57f2d34f3UL.toLong(),
        0x693501d628297551UL.toLong(), 0xc62c58f97dd949bfUL.toLong(), 0xcd454f8f19c5126aUL.toLong(), 0xbbe83f4ecc2bdecbUL.toLong(),
        0xdc842b7e2819e230UL.toLong(), 0xba89142e007503b8UL.toLong(), 0xa3bc941d0a5061cbUL.toLong(), 0xe9f6760e32cd8021UL.toLong(),
        0x09c7e552bc76492fUL.toLong(), 0x852f54934da55cc9UL.toLong(), 0x8107fccf064fcf56UL.toLong(), 0x098954d51fff6580UL.toLong(),
        0x23b70edb1955c4bfUL.toLong(), 0xc330de426430f69dUL.toLong(), 0x4715ed43e8a45c0aUL.toLong(), 0xa8d7e4dab780a08dUL.toLong(),
        0x0572b974f03ce0bbUL.toLong(), 0xb57d2e985e1419c7UL.toLong(), 0xe8d9ecbe2cf3d73fUL.toLong(), 0x2fe4b17170e59750UL.toLong(),
        0x11317ba87905e790UL.toLong(), 0x7fbf21ec8a1f45ecUL.toLong(), 0x1725cabfcb045b00UL.toLong(), 0x964e915cd5e2b207UL.toLong(),
        0x3e2b8bcbf016d66dUL.toLong(), 0xbe7444e39328a0acUL.toLong(), 0xf85b2b4fbcde44b7UL.toLong(), 0x49353fea39ba63b1UL.toLong(),
        0x1dd01aafcd53486aUL.toLong(), 0x1fca8a92fd719f85UL.toLong(), 0xfc7c95d827357afaUL.toLong(), 0x18a6a990c8b35ebdUL.toLong(),
        0xcccb7005c6b9c28dUL.toLong(), 0x3bdbb92c43b17f26UL.toLong(), 0xaa70b5b4f89695a2UL.toLong(), 0xe94c39a54a98307fUL.toLong(),
        0xb7a0b174cff6f36eUL.toLong(), 0xd4dba84729af48adUL.toLong(), 0x2e18bc1ad9704a68UL.toLong(), 0x2de0966daf2f8b1cUL.toLong(),
        0xb9c11d5b1e43a07eUL.toLong(), 0x64972d68dee33360UL.toLong(), 0x94628d38d0c20584UL.toLong(), 0xdbc0d2b6ab90a559UL.toLong(),
        0xd2733c4335c6a72fUL.toLong(), 0x7e75d99d94a70f4dUL.toLong(), 0x6ced1983376fa72bUL.toLong(), 0x97fcaacbf030bc24UL.toLong(),
        0x7b77497b32503b12UL.toLong(), 0x8547eddfb81ccb94UL.toLong(), 0x79999cdff70902cbUL.toLong(), 0xcffe1939438e9b24UL.toLong(),
        0x829626e3892d95d7UL.toLong(), 0x92fae24291f2b3f1UL.toLong(), 0x63e22c147b9c3403UL.toLong(), 0xc678b6d860284a1cUL.toLong(),
        0x5873888850659ae7UL.toLong(), 0x0981dcd296a8736dUL.toLong(), 0x9f65789a6509a440UL.toLong(), 0x9ff38fed72e9052fUL.toLong(),
        0xe479ee5b9930578cUL.toLong(), 0xe7f28ecd2d49eecdUL.toLong(), 0x56c074a581ea17feUL.toLong(), 0x5544f7d774b14aefUL.toLong(),
        0x7b3f0195fc6f290fUL.toLong(), 0x12153635b2c0cf57UL.toLong(), 0x7f5126dbba5e0ca7UL.toLong(), 0x7a76956c3eafb413UL.toLong(),
        0x3d5774a11d31ab39UL.toLong(), 0x8a1b083821f40cb4UL.toLong(), 0x7b4a38e32537df62UL.toLong(), 0x950113646d1d6e03UL.toLong(),
        0x4da8979a0041e8a9UL.toLong(), 0x3bc36e078f7515d7UL.toLong(), 0x5d0a12f27ad310d1UL.toLong(), 0x7f9d1a2e1ebe1327UL.toLong(),
        0xda3a361b1c5157b1UL.toLong(), 0xdcdd7d20903d0c25UL.toLong(), 0x36833336d068f707UL.toLong(), 0xce68341f79893389UL.toLong(),
        0xab9090168dd05f34UL.toLong(), 0x43954b3252dc25e5UL.toLong(), 0xb438c2b67f98e5e9UL.toLong(), 0x10dcd78e3851a492UL.toLong(),
        0xdbc27ab5447822bfUL.toLong(), 0x9b3cdb65f82ca382UL.toLong(), 0xb67b7896167b4c84UL.toLong(), 0xbfced1b0048eac50UL.toLong(),
        0xa9119b60369ffebdUL.toLong(), 0x1fff7ac80904bf45UL.toLong(), 0xac12fb171817eee7UL.toLong(), 0xaf08da9177dda93dUL.toLong(),
        0x1b0cab936e65c744UL.toLong(), 0xb559eb1d04e5e932UL.toLong(), 0xc37b45b3f8d6f2baUL.toLong(), 0xc3a9dc228caac9e9UL.toLong(),
        0xf3b8b6675a6507ffUL.toLong(), 0x9fc477de4ed681daUL.toLong(), 0x67378d8eccef96cbUL.toLong(), 0x6dd856d94d259236UL.toLong(),
        0xa319ce15b0b4db31UL.toLong(), 0x073973751f12dd5eUL.toLong(), 0x8a8e849eb32781a5UL.toLong(), 0xe1925c71285279f5UL.toLong(),
        0x74c04bf1790c0efeUL.toLong(), 0x4dda48153c94938aUL.toLong(), 0x9d266d6a1cc0542cUL.toLong(), 0x7440fb816508c4feUL.toLong(),
        0x13328503df48229fUL.toLong(), 0xd6bf7baee43cac40UL.toLong(), 0x4838d65f6ef6748fUL.toLong(), 0x1e152328f3318deaUL.toLong(),
        0x8f8419a348f296bfUL.toLong(), 0x72c8834a5957b511UL.toLong(), 0xd7a023a73260b45cUL.toLong(), 0x94ebc8abcfb56daeUL.toLong(),
        0x9fc10d0f989993e0UL.toLong(), 0xde68a2355b93cae6UL.toLong(), 0xa44cfe79ae538bbeUL.toLong(), 0x9d1d84fcce371425UL.toLong(),
        0x51d2b1ab2ddfb636UL.toLong(), 0x2fd7e4b9e72cd38cUL.toLong(), 0x65ca5b96b7552210UL.toLong(), 0xdd69a0d8ab3b546dUL.toLong(),
        0x604d51b25fbf70e2UL.toLong(), 0x73aa8a564fb7ac9eUL.toLong(), 0x1a8c1e992b941148UL.toLong(), 0xaac40a2703d9bea0UL.toLong(),
        0x764dbeae7fa4f3a6UL.toLong(), 0x1e99b96e70a9be8bUL.toLong(), 0x2c5e9deb57ef4743UL.toLong(), 0x3a938fee32d29981UL.toLong(),
        0x26e6db8ffdf5adfeUL.toLong(), 0x469356c504ec9f9dUL.toLong(), 0xc8763c5b08d1908cUL.toLong(), 0x3f6c6af859d80055UL.toLong(),
        0x7f7cc39420a3a545UL.toLong(), 0x9bfb227ebdf4c5ceUL.toLong(), 0x89039d79d6fc5c5cUL.toLong(), 0x8fe88b57305e2ab6UL.toLong(),
        0xa09e8c8c35ab96deUL.toLong(), 0xfa7e393983325753UL.toLong(), 0xd6b6d0ecc617c699UL.toLong(), 0xdfea21ea9e7557e3UL.toLong(),
        0xb67c1fa481680af8UL.toLong(), 0xca1e3785a9e724e5UL.toLong(), 0x1cfc8bed0d681639UL.toLong(), 0xd18d8549d140caeaUL.toLong(),
        0x4ed0fe7e9dc91335UL.toLong(), 0xe4dbf0634473f5d2UL.toLong(), 0x1761f93a44d5aefeUL.toLong(), 0x53898e4c3910da55UL.toLong(),
        0x734de8181f6ec39aUL.toLong(), 0x2680b122baa28d97UL.toLong(), 0x298af231c85bafabUL.toLong(), 0x7983eed3740847d5UL.toLong(),
        0x66c1a2a1a60cd889UL.toLong(), 0x9e17e49642a3e4c1UL.toLong(), 0xedb454e7badc0805UL.toLong(), 0x50b704cab602c329UL.toLong(),
        0x4cc317fb9cddd023UL.toLong(), 0x66b4835d9eafea22UL.toLong(), 0x219b97e26ffc81bdUL.toLong(), 0x261e4e4c0a333a9dUL.toLong(),
        0x1fe2cca76517db90UL.toLong(), 0xd7504dfa8816edbbUL.toLong(), 0xb9571fa04dc089c8UL.toLong(), 0x1ddc0325259b27deUL.toLong(),
        0xcf3f4688801eb9aaUL.toLong(), 0xf4f5d05c10cab243UL.toLong(), 0x38b6525c21a42b0eUL.toLong(), 0x36f60e2ba4fa6800UL.toLong(),
        0xeb3593803173e0ceUL.toLong(), 0x9c4cd6257c5a3603UL.toLong(), 0xaf0c317d32adaa8aUL.toLong(), 0x258e5a80c7204c4bUL.toLong(),
        0x8b889d624d44885dUL.toLong(), 0xf4d14597e660f855UL.toLong(), 0xd4347f66ec8941c3UL.toLong(), 0xe699ed85b0dfb40dUL.toLong(),
        0x2472f6207c2d0484UL.toLong(), 0xc2a1e7b5b459aeb5UL.toLong(), 0xab4f6451cc1d45ecUL.toLong(), 0x63767572ae3d6174UL.toLong(),
        0xa59e0bd101731a28UL.toLong(), 0x116d0016cb948f09UL.toLong(), 0x2cf9c8ca052f6e9fUL.toLong(), 0x0b090a7560a968e3UL.toLong(),
        0xabeeddb2dde06ff1UL.toLong(), 0x58efc10b06a2068dUL.toLong(), 0xc6e57a78fbd986e0UL.toLong(), 0x2eab8ca63ce802d7UL.toLong(),
        0x14a195640116f336UL.toLong(), 0x7c0828dd624ec390UL.toLong(), 0xd74bbe77e6116ac7UL.toLong(), 0x804456af10f5fb53UL.toLong(),
        0xebe9ea2adf4321c7UL.toLong(), 0x03219a39ee587a30UL.toLong(), 0x49787fef17af9924UL.toLong(), 0xa1e9300cd8520548UL.toLong(),
        0x5b45e522e4b1b4efUL.toLong(), 0xb49c3b3995091a36UL.toLong(), 0xd4490ad526f14431UL.toLong(), 0x12a8f216af9418c2UL.toLong(),
        0x001f837cc7350524UL.toLong(), 0x1877b51e57a764d5UL.toLong(), 0xa2853b80f17f58eeUL.toLong(), 0x993e1de72d36d310UL.toLong(),
        0xb3598080ce64a656UL.toLong(), 0x252f59cf0d9f04bbUL.toLong(), 0xd23c8e176d113600UL.toLong(), 0x1bda0492e7e4586eUL.toLong(),
        0x21e0bd5026c619bfUL.toLong(), 0x3b097adaf088f94eUL.toLong(), 0x8d14dedb30be846eUL.toLong(), 0xf95cffa23af5f6f4UL.toLong(),
        0x3871700761b3f743UL.toLong(), 0xca672b91e9e4fa16UL.toLong(), 0x64c8e531bff53b55UL.toLong(), 0x241260ed4ad1e87dUL.toLong(),
        0x106c09b972d2e822UL.toLong(), 0x7fba195410e5ca30UL.toLong(), 0x7884d9bc6cb569d8UL.toLong(), 0x0647dfedcd894a29UL.toLong(),
        0x63573ff03e224774UL.toLong(), 0x4fc8e9560f91b123UL.toLong(), 0x1db956e450275779UL.toLong(), 0xb8d91274b9e9d4fbUL.toLong(),
        0xa2ebee47e2fbfce1UL.toLong(), 0xd9f1f30ccd97fb09UL.toLong(), 0xefed53d75fd64e6bUL.toLong(), 0x2e6d02c36017f67fUL.toLong(),
        0xa9aa4d20db084e9bUL.toLong(), 0xb64be8d8b25396c1UL.toLong(), 0x70cb6af7c2d5bcf0UL.toLong(), 0x98f076a4f7a2322eUL.toLong(),
        0xbf84470805e69b5fUL.toLong(), 0x94c3251f06f90cf3UL.toLong(), 0x3e003e616a6591e9UL.toLong(), 0xb925a6cd0421aff3UL.toLong(),
        0x61bdd1307c66e300UL.toLong(), 0xbf8d5108e27e0d48UL.toLong(), 0x240ab57a8b888b20UL.toLong(), 0xfc87614baf287e07UL.toLong(),
        0xef02cdd06ffdb432UL.toLong(), 0xa1082c0466df6c0aUL.toLong(), 0x8215e577001332c8UL.toLong(), 0xd39bb9c3a48db6cfUL.toLong(),
        0x2738259634305c14UL.toLong(), 0x61cf4f94c97df93dUL.toLong(), 0x1b6baca2ae4e125bUL.toLong(), 0x758f450c88572e0bUL.toLong(),
        0x959f587d507a8359UL.toLong(), 0xb063e962e045f54dUL.toLong(), 0x60e8ed72c0dff5d1UL.toLong(), 0x7b64978555326f9fUL.toLong(),
        0xfd080d236da814baUL.toLong(), 0x8c90fd9b083f4558UL.toLong(), 0x106f72fe81e2c590UL.toLong(), 0x7976033a39f7d952UL.toLong(),
        0xa4ec0132764ca04bUL.toLong(), 0x733ea705fae4fa77UL.toLong(), 0xb4d8f77bc3e56167UL.toLong(), 0x9e21f4f903b33fd9UL.toLong(),
        0x9d765e419fb69f6dUL.toLong(), 0xd30c088ba61ea5efUL.toLong(), 0x5d94337fbfaf7f5bUL.toLong(), 0x1a4e4822eb4d7a59UL.toLong(),
        0x6ffe73e81b637fb3UL.toLong(), 0xddf957bc36d8b9caUL.toLong(), 0x64d0e29eea8838b3UL.toLong(), 0x08dd9bdfd96b9f63UL.toLong(),
        0x087e79e5a57d1d13UL.toLong(), 0xe328e230e3e2b3fbUL.toLong(), 0x1c2559e30f0946beUL.toLong(), 0x720bf5f26f4d2eaaUL.toLong(),
        0xb0774d261cc609dbUL.toLong(), 0x443f64ec5a371195UL.toLong(), 0x4112cf68649a260eUL.toLong(), 0xd813f2fab7f5c5caUL.toLong(),
        0x660d3257380841eeUL.toLong(), 0x59ac2c7873f910a3UL.toLong(), 0xe846963877671a17UL.toLong(), 0x93b633abfa3469f8UL.toLong(),
        0xc0c0f5a60ef4cdcfUL.toLong(), 0xcaf21ecd4377b28cUL.toLong(), 0x57277707199b8175UL.toLong(), 0x506c11b9d90e8b1dUL.toLong(),
        0xd83cc2687a19255fUL.toLong(), 0x4a29c6465a314cd1UL.toLong(), 0xed2df21216235097UL.toLong(), 0xb5635c95ff7296e2UL.toLong(),
        0x22af003ab672e811UL.toLong(), 0x52e762596bf68235UL.toLong(), 0x9aeba33ac6ecc6b0UL.toLong(), 0x944f6de09134dfb6UL.toLong(),
        0x6c47bec883a7de39UL.toLong(), 0x6ad047c430a12104UL.toLong(), 0xa5b1cfdba0ab4067UL.toLong(), 0x7c45d833aff07862UL.toLong(),
        0x5092ef950a16da0bUL.toLong(), 0x9338e69c052b8e7bUL.toLong(), 0x455a4b4cfe30e3f5UL.toLong(), 0x6b02e63195ad0cf8UL.toLong(),
        0x6b17b224bad6bf27UL.toLong(), 0xd1e0ccd25bb9c169UL.toLong(), 0xde0c89a556b9ae70UL.toLong(), 0x50065e535a213cf6UL.toLong(),
        0x9c1169fa2777b874UL.toLong(), 0x78edefd694af1eedUL.toLong(), 0x6dc93d9526a50e68UL.toLong(), 0xee97f453f06791edUL.toLong(),
        0x32ab0edb696703d3UL.toLong(), 0x3a6853c7e70757a7UL.toLong(), 0x31865ced6120f37dUL.toLong(), 0x67fef95d92607890UL.toLong(),
        0x1f2b1d1f15f6dc9cUL.toLong(), 0xb69e38a8965c6b65UL.toLong(), 0xaa9119ff184cccf4UL.toLong(), 0xf43c732873f24c13UL.toLong(),
        0xfb4a3d794a9a80d2UL.toLong(), 0x3550c2321fd6109cUL.toLong(), 0x371f77e76bb8417eUL.toLong(), 0x6bfa9aae5ec05779UL.toLong(),
        0xcd04f3ff001a4778UL.toLong(), 0xe3273522064480caUL.toLong(), 0x9f91508bffcfc14aUL.toLong(), 0x049a7f41061a9e60UL.toLong(),
        0xfcb6be43a9f2fe9bUL.toLong(), 0x08de8a1c7797da9bUL.toLong(), 0x8f9887e6078735a1UL.toLong(), 0xb5b4071dbfc73a66UL.toLong(),
        0x230e343dfba08d33UL.toLong(), 0x43ed7f5a0fae657dUL.toLong(), 0x3a88a0fbbcb05c63UL.toLong(), 0x21874b8b4d2dbc4fUL.toLong(),
        0x1bdea12e35f6a8c9UL.toLong(), 0x53c065c6c8e63528UL.toLong(), 0xe34a1d250e7a8d6bUL.toLong(), 0xd6b04d3b7651dd7eUL.toLong(),
        0x5e90277e7cb39e2dUL.toLong(), 0x2c046f22062dc67dUL.toLong(), 0xb10bb459132d0a26UL.toLong(), 0x3fa9ddfb67e2f199UL.toLong(),
        0x0e09b88e1914f7afUL.toLong(), 0x10e8b35af3eeab37UL.toLong(), 0x9eedeca8e272b933UL.toLong(), 0xd4c718bc4ae8ae5fUL.toLong(),
        0x81536d601170fc20UL.toLong(), 0x91b534f885818a06UL.toLong(), 0xec8177f83f900978UL.toLong(), 0x190e714fada5156eUL.toLong(),
        0xb592bf39b0364963UL.toLong(), 0x89c350c893ae7dc1UL.toLong(), 0xac042e70f8b383f2UL.toLong(), 0xb49b52e587a1ee60UL.toLong(),
        0xfb152fe3ff26da89UL.toLong(), 0x3e666e6f69ae2c15UL.toLong(), 0x3b544ebe544c19f9UL.toLong(), 0xe805a1e290cf2456UL.toLong(),
        0x24b33c9d7ed25117UL.toLong(), 0xe74733427b72f0c1UL.toLong(), 0x0a804d18b7097475UL.toLong(), 0x57e3306d881edb4fUL.toLong(),
        0x4ae7d6a36eb5dbcbUL.toLong(), 0x2d8d5432157064c8UL.toLong(), 0xd1e649de1e7f268bUL.toLong(), 0x8a328a1cedfe552cUL.toLong(),
        0x07a3aec79624c7daUL.toLong(), 0x84547ddc3e203c94UL.toLong(), 0x990a98fd5071d263UL.toLong(), 0x1a4ff12616eefc89UL.toLong(),
        0xf6f7fd1431714200UL.toLong(), 0x30c05b1ba332f41cUL.toLong(), 0x8d2636b81555a786UL.toLong(), 0x46c9feb55d120902UL.toLong(),
        0xccec0a73b49c9921UL.toLong(), 0x4e9d2827355fc492UL.toLong(), 0x19ebb029435dcb0fUL.toLong(), 0x4659d2b743848a2cUL.toLong(),
        0x963ef2c96b33be31UL.toLong(), 0x74f85198b05a2e7dUL.toLong(), 0x5a0f544dd2b1fb18UL.toLong(), 0x03727073c2e134b1UL.toLong(),
        0xc7f6aa2de59aea61UL.toLong(), 0x352787baa0d7c22fUL.toLong(), 0x9853eab63b5e0b35UL.toLong(), 0xabbdcdd7ed5c0860UL.toLong(),
        0xcf05daf5ac8d77b0UL.toLong(), 0x49cad48cebf4a71eUL.toLong(), 0x7a4c10ec2158c4a6UL.toLong(), 0xd9e92aa246bf719eUL.toLong(),
        0x13ae978d09fe5557UL.toLong(), 0x730499af921549ffUL.toLong(), 0x4e4b705b92903ba4UL.toLong(), 0xff577222c14f0a3aUL.toLong(),
        0x55b6344cf97aafaeUL.toLong(), 0xb862225b055b6960UL.toLong(), 0xcac09afbddd2cdb4UL.toLong(), 0xdaf8e9829fe96b5fUL.toLong(),
        0xb5fdfc5d3132c498UL.toLong(), 0x310cb380db6f7503UL.toLong(), 0xe87fbb46217a360eUL.toLong(), 0x2102ae466ebb1148UL.toLong(),
        0xf8549e1a3aa5e00dUL.toLong(), 0x07a69afdcc42261aUL.toLong(), 0xc4c118bfe78feaaeUL.toLong(), 0xf9f4892ed96bd438UL.toLong(),
        0x1af3dbe25d8f45daUL.toLong(), 0xf5b4b0b0d2deeeb4UL.toLong(), 0x962aceefa82e1c84UL.toLong(), 0x046e3ecaaf453ce9UL.toLong(),
        0xf05d129681949a4cUL.toLong(), 0x964781ce734b3c84UL.toLong(), 0x9c2ed44081ce5fbdUL.toLong(), 0x522e23f3925e319eUL.toLong(),
        0x177e00f9fc32f791UL.toLong(), 0x2bc60a63a6f3b3f2UL.toLong(), 0x222bbfae61725606UL.toLong(), 0x486289ddcc3d6780UL.toLong(),
        0x7dc7785b8efdfc80UL.toLong(), 0x8af38731c02ba980UL.toLong(), 0x1fab64ea29a2ddf7UL.toLong(), 0xe4d9429322cd065aUL.toLong(),
        0x9da058c67844f20cUL.toLong(), 0x24c0e332b70019b0UL.toLong(), 0x233003b5a6cfe6adUL.toLong(), 0xd586bd01c5c217f6UL.toLong(),
        0x5e5637885f29bc2bUL.toLong(), 0x7eba726d8c94094bUL.toLong(), 0x0a56a5f0bfe39272UL.toLong(), 0xd79476a84ee20d06UL.toLong(),
        0x9e4c1269baa4bf37UL.toLong(), 0x17efee45b0dee640UL.toLong(), 0x1d95b0a5fcf90bc6UL.toLong(), 0x93cbe0b699c2585dUL.toLong(),
        0x65fa4f227a2b6d79UL.toLong(), 0xd5f9e858292504d5UL.toLong(), 0xc2b5a03f71471a6fUL.toLong(), 0x59300222b4561e00UL.toLong(),
        0xce2f8642ca0712dcUL.toLong(), 0x7ca9723fbb2e8988UL.toLong(), 0x2785338347f2ba08UL.toLong(), 0xc61bb3a141e50e8cUL.toLong(),
        0x150f361dab9dec26UL.toLong(), 0x9f6a419d382595f4UL.toLong(), 0x64a53dc924fe7ac9UL.toLong(), 0x142de49fff7a7c3dUL.toLong(),
        0x0c335248857fa9e7UL.toLong(), 0x0a9c32d5eae45305UL.toLong(), 0xe6c42178c4bbb92eUL.toLong(), 0x71f1ce2490d20b07UL.toLong(),
        0xf1bcc3d275afe51aUL.toLong(), 0xe728e8c83c334074UL.toLong(), 0x96fbf83a12884624UL.toLong(), 0x81a1549fd6573da5UL.toLong(),
        0x5fa7867caf35e149UL.toLong(), 0x56986e2ef3ed091bUL.toLong(), 0x917f1dd5f8886c61UL.toLong(), 0xd20d8c88c8ffe65fUL.toLong(),
        0x31d71dce64b2c310UL.toLong(), 0xf165b587df898190UL.toLong(), 0xa57e6339dd2cf3a0UL.toLong(), 0x1ef6e6dbb1961ec9UL.toLong(),
        0x70cc73d90bc26e24UL.toLong(), 0xe21a6b35df0c3ad7UL.toLong(), 0x003a93d8b2806962UL.toLong(), 0x1c99ded33cb890a1UL.toLong(),
        0xcf3145de0add4289UL.toLong(), 0xd0e4427a5514fb72UL.toLong(), 0x77c621cc9fb3a483UL.toLong(), 0x67a34dac4356550bUL.toLong(),
        0xf8d626aaaf278509UL.toLong()
        )
    }
}

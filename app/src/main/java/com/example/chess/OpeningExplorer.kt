package com.example.chess

import android.content.Context
import com.example.net.readUtf8Limited
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream

data class OpeningContinuation(
    val uci: String,
    val san: String,
    val name: String
)

data class OpeningRecognition(
    val eco: String,
    val name: String,
    val continuations: List<OpeningContinuation>
)

/**
 * Local ECO Opening Explorer backed by ~3,865 official CC0-1.0 Lichess ECO opening lines
 * (`assets/openings/eco_openings.tsv.bin`), with O(1) book-prefix & ply-matched FEN transposition
 * lookup for Chess.com-style Book move badges, plus Tier-1 OTA hot-patch reload.
 */
object OpeningExplorer {

    /**
     * Stored with a `.bin` suffix (rather than `.gz`) because Android's native `AssetManager`
     * strips/auto-inflates `.gz` asset filenames, causing `FileNotFoundException` or `Not in GZIP format`.
     */
    internal const val BUNDLED_ASSET_PATH = "openings/eco_openings.tsv.bin"
    @Volatile internal var lastLoadError: String? = null
        private set

    private data class EcoEntry(
        val prefix: List<String>,
        val eco: String,
        val name: String,
        val bookEligible: Boolean = true
    )

    private class BookIndex(
        val entries: List<EcoEntry>,
        val bookPrefixKeys: Set<String>,
        val bookPositionPlyKeys: Set<String>,
        val fenTranspositionMap: Map<String, EcoEntry>,
        val exactPrefixMap: Map<String, EcoEntry>,
        val childContinuations: Map<String, List<Pair<String, String>>>
    )

    private val baseEcoBook = listOf(
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6"), "B90", "Sicilian Defense: Najdorf"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "g7g6"), "B70", "Sicilian Defense: Dragon"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "b8c6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "e7e5"), "B33", "Sicilian Defense: Sveshnikov"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "e7e6", "d2d4", "c5d4", "f3d4", "a7a6"), "B41", "Sicilian Defense: Kan"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "e7e6", "d2d4", "c5d4", "f3d4", "b8c6"), "B45", "Sicilian Defense: Taimanov"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "b8c6", "f1b5"), "B30", "Sicilian Defense: Rossolimo"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "d7d6", "f1b5"), "B51", "Sicilian Defense: Moscow"),
        EcoEntry(listOf("e2e4", "c7c5", "d2d4", "c5d4", "c2c3"), "B21", "Sicilian Defense: Smith-Morra Gambit"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3", "b8c6", "d2d4", "c5d4", "f3d4"), "B32", "Sicilian Defense: Open"),
        EcoEntry(listOf("e2e4", "c7c5", "b1c3"), "B23", "Sicilian Defense: Closed"),
        EcoEntry(listOf("e2e4", "c7c5", "c2c3"), "B22", "Sicilian Defense: Alapin"),
        EcoEntry(listOf("e2e4", "c7c5", "g1f3"), "B27", "Sicilian Defense"),
        EcoEntry(listOf("e2e4", "c7c5"), "B20", "Sicilian Defense"),

        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6", "e1g1", "f8e7"), "C84", "Ruy Lopez: Closed"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "g8f6"), "C65", "Ruy Lopez: Berlin Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5c6"), "C68", "Ruy Lopez: Exchange"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6"), "C70", "Ruy Lopez: Morphy Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5"), "C60", "Ruy Lopez"),

        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "b2b4"), "C51", "Italian Game: Evans Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "c2c3", "g8f6", "d2d3"), "C54", "Italian Game: Giuoco Piano"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "d2d3"), "C50", "Italian Game: Giuoco Pianissimo"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "f3g5"), "C57", "Italian Game: Two Knights (Fried Liver)"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6"), "C55", "Italian Game: Two Knights Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5"), "C50", "Italian Game: Giuoco Piano"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4"), "C50", "Italian Game"),

        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "d2d4", "e5d4", "f3d4"), "C45", "Scotch Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "d2d4"), "C44", "Scotch Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "b1c3", "g8f6"), "C47", "Four Knights Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "c2c3"), "C44", "Ponziani Opening"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "g8f6", "f3e5"), "C42", "Petrov's Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "g8f6"), "C42", "Petrov's Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "d7d6"), "C41", "Philidor Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "b1c3", "g8f6", "f2f4"), "C29", "Vienna Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "b1c3"), "C25", "Vienna Game"),
        EcoEntry(listOf("e2e4", "e7e5", "f1c4"), "C23", "Bishop's Opening"),
        EcoEntry(listOf("e2e4", "e7e5", "f2f4", "e5f4"), "C33", "King's Gambit Accepted"),
        EcoEntry(listOf("e2e4", "e7e5", "f2f4"), "C30", "King's Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6"), "C44", "King's Knight Opening"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3"), "C40", "King's Knight Opening"),
        EcoEntry(listOf("e2e4", "e7e5"), "C20", "King's Pawn Game"),

        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1c3", "f8b4"), "C15", "French Defense: Winawer"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1c3", "g8f6"), "C11", "French Defense: Classical"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1d2"), "C03", "French Defense: Tarrasch"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "e4e5"), "C02", "French Defense: Advance"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "e4d5", "e6d5"), "C01", "French Defense: Exchange"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5"), "C00", "French Defense"),
        EcoEntry(listOf("e2e4", "e7e6"), "C00", "French Defense"),

        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4e5", "c8f5"), "B12", "Caro-Kann Defense: Advance"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "b1c3", "d5e4", "c3e4", "c8f5"), "B18", "Caro-Kann Defense: Classical"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4d5", "c6d5", "c2c4"), "B13", "Caro-Kann Defense: Panov Attack"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4d5", "c6d5"), "B13", "Caro-Kann Defense: Exchange"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5"), "B12", "Caro-Kann Defense"),
        EcoEntry(listOf("e2e4", "c7c6"), "B10", "Caro-Kann Defense"),

        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "e7e6", "b1c3", "g8f6", "c1g5"), "D53", "Queen's Gambit Declined"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "e7e6"), "D30", "Queen's Gambit Declined"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "c7c6", "g1f3", "g8f6", "b1c3", "e7e6"), "D43", "Semi-Slav Defense"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "c7c6"), "D10", "Slav Defense"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "d5c4"), "D20", "Queen's Gambit Accepted"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4"), "D06", "Queen's Gambit"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3", "c7c5", "c2c3", "b8c6", "b1d2", "e7e6", "g1f3", "f8d6", "f4g3", "e8g8"), "D00", "London System: Main Line"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3", "e7e6", "g1f3", "c7c5", "c2c3", "b8c6", "b1d2", "f8d6", "f4g3"), "D00", "London System: Classical"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3", "c8f5", "c2c4", "e7e6", "b1c3"), "D00", "London System: 3...Bf5"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4", "c7c5", "e2e3", "b8c6", "c2c3", "g8f6", "b1d2"), "D00", "London System: 2...c5"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3"), "D00", "London System"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4"), "D00", "London System"),
        EcoEntry(listOf("d2d4", "d7d5", "b1c3", "g8f6", "c1f4", "c7c5", "e2e3"), "D01", "Jobava London System"),
        EcoEntry(listOf("d2d4", "d7d5", "b1c3", "g8f6", "c1f4"), "D01", "Jobava London System"),
        EcoEntry(listOf("d2d4", "g8f6", "c1f4", "d7d5", "e2e3", "c7c5", "c2c3", "b8c6", "b1d2"), "A45", "London System"),
        EcoEntry(listOf("d2d4", "g8f6", "c1f4"), "A45", "London System"),
        EcoEntry(listOf("d2d4", "d7d5", "g1f3", "g8f6", "e2e3"), "D05", "Colle System"),
        EcoEntry(listOf("d2d4", "d7d5"), "D00", "Queen's Pawn Game"),

        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "g7g6", "b1c3", "d7d5"), "D80", "Grünfeld Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "g7g6", "b1c3", "f8g7", "e2e4", "d7d6"), "E60", "King's Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "b1c3", "f8b4"), "E20", "Nimzo-Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "g1f3", "b7b6"), "E12", "Queen's Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "g2g3"), "E01", "Catalan Opening"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "c7c5", "d4d5", "b7b5"), "A57", "Benko Gambit"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "c7c5", "d4d5"), "A60", "Benoni Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e5"), "A51", "Budapest Gambit"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4"), "A50", "Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c1g5"), "A45", "Trompowsky Attack"),
        EcoEntry(listOf("d2d4", "g8f6"), "A45", "Indian Defense"),
        EcoEntry(listOf("d2d4", "f7f5"), "A80", "Dutch Defense"),
        EcoEntry(listOf("d2d4", "e7e6"), "A40", "Horwitz Defense"),

        EcoEntry(listOf("e2e4", "d7d5", "e4d5", "d8d5"), "B01", "Scandinavian Defense"),
        EcoEntry(listOf("e2e4", "d7d5"), "B01", "Scandinavian Defense"),
        EcoEntry(listOf("e2e4", "g8f6"), "B02", "Alekhine's Defense"),
        EcoEntry(listOf("e2e4", "d7d6", "d2d4", "g8f6", "b1c3", "g7g6"), "B07", "Pirc Defense"),
        EcoEntry(listOf("e2e4", "g7g6"), "B06", "Modern Defense"),

        EcoEntry(listOf("c2c4", "c7c5"), "A30", "English Opening: Symmetrical"),
        EcoEntry(listOf("c2c4", "e7e5"), "A20", "English Opening: Reversed Sicilian"),
        EcoEntry(listOf("c2c4", "g8f6"), "A15", "English Opening: Anglo-Indian"),
        EcoEntry(listOf("c2c4"), "A10", "English Opening"),
        EcoEntry(listOf("f2f4"), "A02", "Bird's Opening"),
        EcoEntry(listOf("b2b3"), "A01", "Nimzo-Larsen Attack"),
        EcoEntry(listOf("g1f3", "d7d5"), "A06", "Réti Opening"),
        EcoEntry(listOf("g1f3", "g8f6"), "A05", "Réti Opening"),
        EcoEntry(listOf("g1f3"), "A04", "Réti Opening"),
        EcoEntry(listOf("e2e4"), "B00", "King's Pawn Opening"),
        EcoEntry(listOf("d2d4"), "A40", "Queen's Pawn Opening")
    ).sortedByDescending { it.prefix.size }

    private val loadLock = Any()
    @Volatile private var bundledLoaded = false
    @Volatile private var bundledEntries: List<EcoEntry> = emptyList()
    @Volatile private var otaEntries: List<EcoEntry> = emptyList()
    @Volatile private var index: BookIndex = buildIndex(baseEcoBook)

    private val continuationTree: Map<List<String>, List<OpeningContinuation>> = mapOf(
        emptyList<String>() to listOf(
            OpeningContinuation("e2e4", "e4", "King's Pawn"),
            OpeningContinuation("d2d4", "d4", "Queen's Pawn"),
            OpeningContinuation("g1f3", "Nf3", "Réti System"),
            OpeningContinuation("c2c4", "c4", "English Opening")
        ),
        listOf("e2e4") to listOf(
            OpeningContinuation("c7c5", "c5", "Sicilian Defense"),
            OpeningContinuation("e7e5", "e5", "Open Game"),
            OpeningContinuation("e7e6", "e6", "French Defense"),
            OpeningContinuation("c7c6", "c6", "Caro-Kann")
        ),
        listOf("e2e4", "e7e5") to listOf(
            OpeningContinuation("g1f3", "Nf3", "King's Knight"),
            OpeningContinuation("b1c3", "Nc3", "Vienna Game"),
            OpeningContinuation("f2f4", "f4", "King's Gambit")
        ),
        listOf("e2e4", "e7e5", "g1f3") to listOf(
            OpeningContinuation("b8c6", "Nc6", "Main Line"),
            OpeningContinuation("g8f6", "Nf6", "Petrov's Defense")
        ),
        listOf("e2e4", "c7c5") to listOf(
            OpeningContinuation("g1f3", "Nf3", "Open Sicilian"),
            OpeningContinuation("b1c3", "Nc3", "Closed Sicilian"),
            OpeningContinuation("c2c3", "c3", "Alapin Sicilian")
        ),
        listOf("d2d4") to listOf(
            OpeningContinuation("g8f6", "Nf6", "Indian Defenses"),
            OpeningContinuation("d7d5", "d5", "Classical d5"),
            OpeningContinuation("f7f5", "f5", "Dutch Defense")
        ),
        listOf("d2d4", "d7d5") to listOf(
            OpeningContinuation("c2c4", "c4", "Queen's Gambit"),
            OpeningContinuation("c1f4", "Bf4", "London System"),
            OpeningContinuation("g1f3", "Nf3", "Zukertort")
        ),
        listOf("d2d4", "d7d5", "c2c4") to listOf(
            OpeningContinuation("e7e6", "e6", "Queen's Gambit Declined"),
            OpeningContinuation("c7c6", "c6", "Slav Defense"),
            OpeningContinuation("d5c4", "dxc4", "Queen's Gambit Accepted")
        ),
        listOf("d2d4", "g8f6") to listOf(
            OpeningContinuation("c2c4", "c4", "Main Line c4"),
            OpeningContinuation("c1f4", "Bf4", "London System"),
            OpeningContinuation("g1f3", "Nf3", "Torre / Colle")
        )
    )

    private const val START_BOARD_KEY = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w"
    private const val MAX_OTA_OPENINGS_BYTES = 8L * 1024 * 1024 // 8 MB
    internal const val MAX_INDEXED_BOOK_PLY = 24

    val totalEntryCount: Int
        get() = index.entries.size

    val bookPrefixCount: Int
        get() = index.bookPrefixKeys.size

    /**
     * Loads the bundled CC0 Lichess ECO opening book (~3,865 lines) from app assets once.
     * Safe to call repeatedly from IO threads; no-op after first successful load.
     */
    fun ensureBundledLoaded(context: Context): Boolean {
        if (bundledLoaded) return true
        return synchronized(loadLock) {
            if (bundledLoaded) return@synchronized true
            val appCtx = context.applicationContext ?: context
            runCatching {
                appCtx.assets.open(BUNDLED_ASSET_PATH).use { raw ->
                    loadBundledFromGzipStreamLocked(raw)
                }
            }.onFailure { err ->
                lastLoadError = "${err.javaClass.simpleName}: ${err.message}"
                runCatching { android.util.Log.w("OpeningExplorer", "Failed loading $BUNDLED_ASSET_PATH", err) }
            }.getOrDefault(false)
        }
    }

    internal fun loadBundledFromGzipStream(stream: InputStream): Boolean = synchronized(loadLock) {
        loadBundledFromGzipStreamLocked(stream)
    }

    private fun openPossiblyGzipped(stream: InputStream): InputStream {
        val pb = PushbackInputStream(stream.buffered(), 2)
        val header = ByteArray(2)
        val read = pb.read(header)
        if (read > 0) pb.unread(header, 0, read)
        val isGzip = read == 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte()
        return if (isGzip) GZIPInputStream(pb) else pb
    }

    private fun loadBundledFromGzipStreamLocked(stream: InputStream): Boolean {
        val parsed = ArrayList<EcoEntry>(4000)
        openPossiblyGzipped(stream).use { decoded ->
            BufferedReader(InputStreamReader(decoded, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val parts = line.split('\t')
                    if (parts.size < 3) continue
                    val eco = parts[0].trim()
                    val name = parts[1].trim()
                    val ucis = parts[2].trim().split(' ').filter { it.isNotEmpty() }
                    val eligible = parts.getOrNull(3)?.trim() != "0"
                    if (eco.isNotEmpty() && name.isNotEmpty() && ucis.isNotEmpty()) {
                        parsed.add(EcoEntry(ucis, eco, name, bookEligible = eligible))
                    }
                }
            }
        }
        if (parsed.isEmpty()) return false
        bundledEntries = parsed
        bundledLoaded = true
        rebuildIndexLocked()
        return true
    }

    private fun rebuildIndexLocked() {
        val seenKeys = HashSet<String>(otaEntries.size + bundledEntries.size + baseEcoBook.size)
        val merged = ArrayList<EcoEntry>(otaEntries.size + bundledEntries.size + baseEcoBook.size)
        for (source in listOf(otaEntries, bundledEntries, baseEcoBook)) {
            for (entry in source) {
                val key = entry.prefix.joinToString(" ")
                if (seenKeys.add(key)) merged.add(entry)
            }
        }
        merged.sortByDescending { it.prefix.size }
        index = buildIndex(merged)
    }

    private fun fenBoardKey(pos: ChessPosition): String {
        val sb = StringBuilder(76)
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = pos.pieceAt(Square(file, rank))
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
        sb.append(' ')
        sb.append(if (pos.sideToMove == PieceColor.WHITE) 'w' else 'b')
        return sb.toString()
    }

    private fun buildIndex(entries: List<EcoEntry>): BookIndex {
        val bookPrefixKeys = HashSet<String>(entries.size * 4)
        val bookPosPlyKeys = HashSet<String>(entries.size * 4)
        val fenMap = LinkedHashMap<String, EcoEntry>(entries.size * 2)
        val exactPrefixMap = HashMap<String, EcoEntry>(entries.size * 2)
        val children = HashMap<String, LinkedHashMap<String, String>>(entries.size)
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)

        // Cached prefix -> resulting board state so shared opening trunks aren't replayed repeatedly.
        val posCache = HashMap<String, ChessPosition>(entries.size * 3)
        posCache[""] = start

        val prefixSb = StringBuilder(96)
        for (entry in entries) {
            val fullKey = entry.prefix.joinToString(" ")
            exactPrefixMap.putIfAbsent(fullKey, entry)

            var cur = start
            var ok = true
            prefixSb.setLength(0)
            for (i in entry.prefix.indices) {
                val uci = entry.prefix[i]
                val parentKey = prefixSb.toString()
                if (i > 0) prefixSb.append(' ')
                prefixSb.append(uci)
                val stepKey = prefixSb.toString()

                if (entry.bookEligible && i < MAX_INDEXED_BOOK_PLY) {
                    bookPrefixKeys.add(stepKey)
                    val childMap = children.getOrPut(parentKey) { LinkedHashMap(4) }
                    if (uci !in childMap && childMap.size < 4) {
                        childMap[uci] = entry.name
                    }
                }

                val cached = posCache[stepKey]
                if (cached != null) {
                    cur = cached
                } else {
                    val mv = ChessMove.fromUci(uci)
                    val nxt = if (mv != null) ChessBoardEngine.applyMove(cur, mv) else null
                    if (nxt == null) {
                        ok = false
                        break
                    }
                    posCache[stepKey] = nxt
                    cur = nxt
                }

                if (entry.bookEligible && i < MAX_INDEXED_BOOK_PLY) {
                    bookPosPlyKeys.add("${i + 1}|${fenBoardKey(cur)}")
                }
            }
            if (ok) {
                val key = fenBoardKey(cur)
                if (key !in fenMap) fenMap[key] = entry
            }
        }

        val compactChildren = HashMap<String, List<Pair<String, String>>>(children.size)
        for ((k, v) in children) {
            compactChildren[k] = v.entries.map { it.key to it.value }
        }
        return BookIndex(
            entries = entries,
            bookPrefixKeys = bookPrefixKeys,
            bookPositionPlyKeys = bookPosPlyKeys,
            fenTranspositionMap = fenMap,
            exactPrefixMap = exactPrefixMap,
            childContinuations = compactChildren
        )
    }

    fun reloadFromOtaFile(file: File): Boolean = runCatching {
        if (!file.exists() || !file.isFile || file.length() !in 8L..MAX_OTA_OPENINGS_BYTES) return false
        val arr = JSONArray(file.readUtf8Limited(MAX_OTA_OPENINGS_BYTES))
        val extra = mutableListOf<EcoEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val eco = obj.optString("eco").trim()
            val name = obj.optString("name").trim()
            val movesArr = obj.optJSONArray("uci") ?: continue
            val eligible = obj.optBoolean("bookEligible", true)
            val moves = buildList {
                for (m in 0 until movesArr.length()) {
                    movesArr.optString(m).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
            if (eco.isNotEmpty() && name.isNotEmpty() && moves.isNotEmpty()) {
                extra.add(EcoEntry(moves, eco, name, bookEligible = eligible))
            }
        }
        if (extra.isEmpty()) return false
        synchronized(loadLock) {
            otaEntries = extra
            rebuildIndexLocked()
        }
        true
    }.getOrDefault(false)

    /** Returns true while [playedUcis] follows an established book-eligible opening line. */
    fun isKnownBookPrefix(playedUcis: List<String>): Boolean {
        if (playedUcis.isEmpty() || playedUcis.size > MAX_INDEXED_BOOK_PLY) return false
        val key = playedUcis.joinToString(" ") { it.lowercase() }
        return key in index.bookPrefixKeys
    }

    /**
     * Chess.com-style book theory check for a single opening ply assuming the game was already
     * in book at [posBefore]. Matches:
     * 1. Exact book-eligible ECO line prefix (O(1)).
     * 2. Same-ply transposition into a known book-eligible ECO position (e.g. `1. d4 e6 2. c4 d5` -> QGD).
     * 3. Optional user-imported Polyglot (`.bin`) or EPD repertoire opening book.
     */
    fun isKnownBookContinuation(
        playedUcis: List<String>,
        posAfter: ChessPosition,
        posBefore: ChessPosition? = null,
        customBook: PolyglotOpeningBook? = null
    ): Boolean {
        if (playedUcis.isEmpty() || playedUcis.size > MAX_INDEXED_BOOK_PLY) return false
        if (posAfter.variant != ChessVariant.STANDARD) return false
        val current = index
        val key = playedUcis.joinToString(" ") { it.lowercase() }
        if (key in current.bookPrefixKeys) return true
        if ("${playedUcis.size}|${fenBoardKey(posAfter)}" in current.bookPositionPlyKeys) return true
        if (customBook != null && posBefore != null) {
            val moveUci = playedUcis.last()
            if (customBook.lookup(posBefore).any { it.uci.equals(moveUci, ignoreCase = true) }) {
                return true
            }
        }
        return false
    }

    fun recognize(playedUcis: List<String>, pos: ChessPosition): OpeningRecognition? {
        if (pos.variant != ChessVariant.STANDARD) return null
        val current = index
        val boardKey = fenBoardKey(pos)
        var matched: EcoEntry? = current.fenTranspositionMap[boardKey]
        if (matched == null && playedUcis.isNotEmpty()) {
            // Walk longest-to-shortest prefix in O(plies) instead of scanning all 3,865 entries.
            for (len in minOf(playedUcis.size, 40) downTo 1) {
                val key = playedUcis.subList(0, len).joinToString(" ") { it.lowercase() }
                val hit = current.exactPrefixMap[key]
                if (hit != null) {
                    matched = hit
                    break
                }
            }
        }

        val legalMoves = ChessBoardEngine.generateLegalMoves(pos)
        val legalByUci = legalMoves.associateBy { it.uci }
        val curated = continuationTree[playedUcis]?.filter { it.uci in legalByUci }.orEmpty()
        val continuations = if (curated.isNotEmpty()) {
            curated
        } else {
            val prefixKey = playedUcis.joinToString(" ") { it.lowercase() }
            current.childContinuations[prefixKey].orEmpty()
                .mapNotNull { (uci, lineName) ->
                    val mv = legalByUci[uci] ?: return@mapNotNull null
                    val shortName = lineName.substringAfter(": ", lineName)
                    OpeningContinuation(uci, ChessBoardEngine.moveToSan(pos, mv), shortName)
                }
                .take(4)
        }

        val isStartPos = boardKey == START_BOARD_KEY && playedUcis.isEmpty()
        return OpeningRecognition(
            eco = matched?.eco ?: if (isStartPos) "A00" else "—",
            name = matched?.name ?: if (isStartPos) "Starting Position" else "Custom / Middlegame",
            continuations = continuations
        )
    }
}

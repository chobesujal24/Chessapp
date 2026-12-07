package com.example.chess

import org.json.JSONArray
import java.io.File

data class OpeningContinuation(
    val uci: String,
    val san: String,
    val name: String,
    val whiteWinPct: Int,
    val drawPct: Int,
    val blackWinPct: Int
)

data class OpeningRecognition(
    val eco: String,
    val name: String,
    val continuations: List<OpeningContinuation>
)

/**
 * Local ECO Opening Explorer with transposition-aware FEN indexing and Tier-1 OTA hot-patch reload.
 */
object OpeningExplorer {

    private data class EcoEntry(
        val prefix: List<String>,
        val eco: String,
        val name: String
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

        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6"), "C78", "Ruy Lopez: Morphy Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "g8f6"), "C65", "Ruy Lopez: Berlin Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5"), "C60", "Ruy Lopez (Spanish)"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "b2b4"), "C51", "Italian Game: Evans Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5"), "C50", "Italian Game: Giuoco Piano"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6"), "C55", "Italian Game: Two Knights"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4"), "C50", "Italian Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "b1c3", "g8f6"), "C47", "Four Knights Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "c2c3"), "C44", "Ponziani Opening"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "d7d6"), "C41", "Philidor Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "f1c4"), "C23", "Bishop's Opening"),
        EcoEntry(listOf("e2e4", "e7e5", "d2d4", "e5d4", "c2c3"), "C21", "Danish Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "b8c6", "d2d4"), "C44", "Scotch Game"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3", "g8f6"), "C42", "Petrov's Defense"),
        EcoEntry(listOf("e2e4", "e7e5", "b1c3"), "C25", "Vienna Game"),
        EcoEntry(listOf("e2e4", "e7e5", "f2f4"), "C30", "King's Gambit"),
        EcoEntry(listOf("e2e4", "e7e5", "g1f3"), "C40", "King's Knight Opening"),
        EcoEntry(listOf("e2e4", "e7e5"), "C20", "King's Pawn Game"),

        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1c3", "f8b4"), "C15", "French Defense: Winawer"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1d2"), "C03", "French Defense: Tarrasch"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "e4d5", "e6d5"), "C01", "French Defense: Exchange"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "b1c3"), "C11", "French Defense: Classical"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5", "e4e5"), "C02", "French Defense: Advance"),
        EcoEntry(listOf("e2e4", "e7e6", "d2d4", "d7d5"), "C00", "French Defense"),
        EcoEntry(listOf("e2e4", "e7e6"), "C00", "French Defense"),

        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4d5", "c6d5", "c2c4"), "B13", "Caro-Kann: Panov Attack"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4d5", "c6d5"), "B13", "Caro-Kann: Exchange"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "b1c3"), "B18", "Caro-Kann: Classical"),
        EcoEntry(listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4e5"), "B12", "Caro-Kann: Advance"),
        EcoEntry(listOf("e2e4", "c7c6"), "B10", "Caro-Kann Defense"),

        EcoEntry(listOf("e2e4", "d7d5", "e4d5", "d8d5"), "B01", "Scandinavian Defense"),
        EcoEntry(listOf("e2e4", "d7d5"), "B01", "Scandinavian Defense"),
        EcoEntry(listOf("e2e4", "d7d6", "d2d4", "g8f6"), "B07", "Pirc Defense"),
        EcoEntry(listOf("e2e4", "g8f6"), "B02", "Alekhine's Defense"),

        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "e7e6", "b1c3", "g8f6"), "D37", "Queen's Gambit Declined"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "e7e6"), "D30", "Queen's Gambit Declined"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "c7c6", "g1f3", "g8f6", "b1c3", "e7e6"), "D43", "Semi-Slav Defense"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "c7c6"), "D10", "Slav Defense"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4", "d5c4"), "D20", "Queen's Gambit Accepted"),
        EcoEntry(listOf("d2d4", "d7d5", "c2c4"), "D06", "Queen's Gambit"),
        EcoEntry(listOf("d2d4", "d7d5", "b1c3", "g8f6", "c1f4"), "D00", "Jobava London System"),
        EcoEntry(listOf("d2d4", "d7d5", "c1f4"), "D02", "London System"),
        EcoEntry(listOf("d2d4", "g8f6", "c1g5"), "A45", "Trompowsky Attack"),
        EcoEntry(listOf("d2d4", "g8f6", "c1f4"), "A45", "London System"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "g2g3"), "E01", "Catalan Opening"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "g1f3", "b7b6"), "E12", "Queen's Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "g1f3", "f8b4"), "E11", "Bogo-Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "c7c5", "d4d5"), "A60", "Benoni Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e5"), "A51", "Budapest Gambit"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "g7g6", "b1c3", "f8g7", "e2e4", "d7d6", "f2f3"), "E80", "King's Indian: Sämisch"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "g7g6", "b1c3", "f8g7"), "E60", "King's Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "e7e6", "b1c3", "f8b4"), "E20", "Nimzo-Indian Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4", "g7g6", "b1c3", "d7d5"), "D80", "Grünfeld Defense"),
        EcoEntry(listOf("d2d4", "g8f6", "c2c4"), "A50", "Indian Defense"),
        EcoEntry(listOf("d2d4", "d7d5"), "D00", "Queen's Pawn Game"),
        EcoEntry(listOf("d2d4", "f7f5"), "A80", "Dutch Defense"),
        EcoEntry(listOf("e2e4", "g7g6"), "B06", "Modern Defense"),

        EcoEntry(listOf("c2c4", "c7c5"), "A30", "English Opening: Symmetrical"),
        EcoEntry(listOf("c2c4", "e7e5"), "A20", "English Opening: Reversed Sicilian"),
        EcoEntry(listOf("c2c4"), "A10", "English Opening"),
        EcoEntry(listOf("f2f4"), "A02", "Bird's Opening"),
        EcoEntry(listOf("b2b3"), "A01", "Nimzo-Larsen Attack"),
        EcoEntry(listOf("g1f3", "d7d5"), "A06", "Réti Opening"),
        EcoEntry(listOf("g1f3"), "A04", "Réti Opening"),
        EcoEntry(listOf("e2e4"), "B00", "King's Pawn Opening"),
        EcoEntry(listOf("d2d4"), "A40", "Queen's Pawn Opening")
    ).sortedByDescending { it.prefix.size }

    @Volatile
    private var ecoBook: List<EcoEntry> = baseEcoBook

    @Volatile
    private var fenTranspositionMap: Map<String, EcoEntry> = buildFenMap(baseEcoBook)

    private val continuationTree: Map<List<String>, List<OpeningContinuation>> = mapOf(
        emptyList<String>() to listOf(
            OpeningContinuation("e2e4", "e4", "King's Pawn", 38, 32, 30),
            OpeningContinuation("d2d4", "d4", "Queen's Pawn", 40, 34, 26),
            OpeningContinuation("g1f3", "Nf3", "Réti System", 39, 36, 25),
            OpeningContinuation("c2c4", "c4", "English Opening", 39, 34, 27)
        ),
        listOf("e2e4") to listOf(
            OpeningContinuation("c7c5", "c5", "Sicilian Defense", 36, 32, 32),
            OpeningContinuation("e7e5", "e5", "Open Game", 38, 35, 27),
            OpeningContinuation("e7e6", "e6", "French Defense", 39, 33, 28),
            OpeningContinuation("c7c6", "c6", "Caro-Kann", 37, 36, 27)
        ),
        listOf("e2e4", "e7e5") to listOf(
            OpeningContinuation("g1f3", "Nf3", "King's Knight", 39, 35, 26),
            OpeningContinuation("b1c3", "Nc3", "Vienna Game", 37, 32, 31),
            OpeningContinuation("f2f4", "f4", "King's Gambit", 41, 22, 37)
        ),
        listOf("e2e4", "e7e5", "g1f3") to listOf(
            OpeningContinuation("b8c6", "Nc6", "Main Line", 38, 36, 26),
            OpeningContinuation("g8f6", "Nf6", "Petrov's Defense", 34, 44, 22)
        ),
        listOf("e2e4", "e7e5", "g1f3", "b8c6") to listOf(
            OpeningContinuation("f1b5", "Bb5", "Ruy Lopez", 40, 36, 24),
            OpeningContinuation("f1c4", "Bc4", "Italian Game", 39, 34, 27),
            OpeningContinuation("d2d4", "d4", "Scotch Game", 38, 35, 27)
        ),
        listOf("e2e4", "c7c5") to listOf(
            OpeningContinuation("g1f3", "Nf3", "Open Sicilian", 38, 32, 30),
            OpeningContinuation("b1c3", "Nc3", "Closed Sicilian", 36, 33, 31),
            OpeningContinuation("c2c3", "c3", "Alapin Sicilian", 37, 34, 29)
        ),
        listOf("d2d4") to listOf(
            OpeningContinuation("g8f6", "Nf6", "Indian Defenses", 38, 36, 26),
            OpeningContinuation("d7d5", "d5", "Classical d5", 39, 36, 25),
            OpeningContinuation("f7f5", "f5", "Dutch Defense", 43, 28, 29)
        ),
        listOf("d2d4", "d7d5") to listOf(
            OpeningContinuation("c2c4", "c4", "Queen's Gambit", 41, 36, 23),
            OpeningContinuation("c1f4", "Bf4", "London System", 38, 35, 27),
            OpeningContinuation("g1f3", "Nf3", "Zukertort", 38, 36, 26)
        ),
        listOf("d2d4", "d7d5", "c2c4") to listOf(
            OpeningContinuation("e7e6", "e6", "Queen's Gambit Declined", 39, 39, 22),
            OpeningContinuation("c7c6", "c6", "Slav Defense", 38, 38, 24),
            OpeningContinuation("d5c4", "dxc4", "Queen's Gambit Accepted", 42, 34, 24)
        ),
        listOf("d2d4", "g8f6") to listOf(
            OpeningContinuation("c2c4", "c4", "Main Line c4", 40, 35, 25),
            OpeningContinuation("c1f4", "Bf4", "London System", 37, 36, 27),
            OpeningContinuation("g1f3", "Nf3", "Torre / Colle", 38, 37, 25)
        )
    )

    private fun fenBoardKey(pos: ChessPosition): String {
        val parts = pos.toFen().split(' ')
        return if (parts.size >= 2) "${parts[0]} ${parts[1]}" else pos.toFen()
    }

    private fun buildFenMap(entries: List<EcoEntry>): Map<String, EcoEntry> {
        val map = LinkedHashMap<String, EcoEntry>(entries.size * 2)
        for (entry in entries) {
            var cur = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            var ok = true
            for (uci in entry.prefix) {
                val mv = ChessMove.fromUci(uci) ?: run { ok = false; break }
                val nxt = ChessBoardEngine.applyMove(cur, mv) ?: run { ok = false; break }
                cur = nxt
            }
            if (ok) {
                val key = fenBoardKey(cur)
                if (key !in map) map[key] = entry
            }
        }
        return map
    }

    fun reloadFromOtaFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 8L) return false
        val arr = JSONArray(file.readText())
        val extra = mutableListOf<EcoEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val eco = obj.optString("eco").trim()
            val name = obj.optString("name").trim()
            val movesArr = obj.optJSONArray("uci") ?: continue
            val moves = buildList {
                for (m in 0 until movesArr.length()) {
                    movesArr.optString(m).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
            if (eco.isNotEmpty() && name.isNotEmpty() && moves.isNotEmpty()) {
                extra.add(EcoEntry(moves, eco, name))
            }
        }
        if (extra.isEmpty()) return false
        val merged = (extra + baseEcoBook).sortedByDescending { it.prefix.size }
        ecoBook = merged
        fenTranspositionMap = buildFenMap(merged)
        true
    }.getOrDefault(false)

    /** A move is book only while the entire line follows an explicitly known opening. */
    fun isKnownBookPrefix(playedUcis: List<String>): Boolean = playedUcis.isNotEmpty() &&
        ecoBook.any { entry -> entry.prefix.size >= playedUcis.size &&
            playedUcis.indices.all { entry.prefix[it] == playedUcis[it] } }

    fun recognize(playedUcis: List<String>, pos: ChessPosition): OpeningRecognition? {
        if (pos.variant != ChessVariant.STANDARD) return null
        val boardKey = fenBoardKey(pos)
        val matched = fenTranspositionMap[boardKey] ?: ecoBook.firstOrNull { entry ->
            playedUcis.size >= entry.prefix.size &&
                entry.prefix.indices.all { playedUcis[it] == entry.prefix[it] }
        }
        val legalUcis = ChessBoardEngine.generateLegalMoves(pos).map { it.uci }.toSet()
        val continuations = (continuationTree[playedUcis] ?: emptyList())
            .filter { it.uci in legalUcis }

        return OpeningRecognition(
            eco = matched?.eco ?: if (playedUcis.isEmpty()) "A00" else "—",
            name = matched?.name ?: if (playedUcis.isEmpty()) "Starting Position" else "Custom / Middlegame",
            continuations = continuations
        )
    }
}

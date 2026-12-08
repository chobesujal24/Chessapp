package com.example.data

import com.example.chess.ChessBoardEngine
import com.example.chess.MaiaPersonalityConfig
import kotlinx.coroutines.flow.Flow

class AcasLocalRepository(private val dao: AcasDao) {
    val archivedGames: Flow<List<ArchivedGameEntity>> = dao.observeArchivedGames()
    val eloEyeSessions: Flow<List<EloEyeSessionEntity>> = dao.observeEloEyeSessions()
    val doppelMaiaProfiles: Flow<List<DoppelMaiaProfileEntity>> = dao.observeDoppelMaiaProfiles()
    val bookSmithEntries: Flow<List<BookSmithEntryEntity>> = dao.observeBookSmithEntries()
    val puzzleRecords: Flow<List<DailyPuzzleRecordEntity>> = dao.observePuzzleRecords()

    suspend fun ensureDefaultsSeeded(
        alreadySeeded: Boolean = false,
        onSeeded: suspend () -> Unit = {}
    ) {
        if (alreadySeeded) return
        if (dao.countDoppelProfiles() == 0) {
            dao.insertDoppelMaiaProfile(
                DoppelMaiaProfileEntity(
                    name = "Heuristic 1500 Club Tactician",
                    targetElo = 1500,
                    aggression = 0.62f,
                    tacticalSharpness = 0.68f,
                    riskAppetite = 0.50f,
                    blunderRealism = 0.35f,
                    openingStyle = "Open Tactical",
                    isActive = true
                )
            )
            dao.insertDoppelMaiaProfile(
                DoppelMaiaProfileEntity(
                    name = "Heuristic 1900 Positional Grinder",
                    targetElo = 1900,
                    aggression = 0.42f,
                    tacticalSharpness = 0.85f,
                    riskAppetite = 0.30f,
                    blunderRealism = 0.15f,
                    openingStyle = "Solid Classical",
                    isActive = false
                )
            )
            dao.insertDoppelMaiaProfile(
                DoppelMaiaProfileEntity(
                    name = "Heuristic 1100 Rapid Gambiteer",
                    targetElo = 1100,
                    aggression = 0.84f,
                    tacticalSharpness = 0.45f,
                    riskAppetite = 0.80f,
                    blunderRealism = 0.65f,
                    openingStyle = "Aggressive Gambit",
                    isActive = false
                )
            )
        }
        if (dao.countBookEntries() == 0) {
            val startKey = fenKeyOf(ChessBoardEngine.STANDARD_START_FEN)
            dao.insertBookSmithEntry(
                BookSmithEntryEntity(
                    bookName = "A.C.A.S Core Repertoire",
                    fenKey = startKey,
                    uciMove = "e2e4",
                    sanMove = "e4",
                    weight = 100,
                    commentary = "King's Pawn — immediate central claim and fast diagonal development."
                )
            )
            dao.insertBookSmithEntry(
                BookSmithEntryEntity(
                    bookName = "A.C.A.S Core Repertoire",
                    fenKey = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq",
                    uciMove = "c7c5",
                    sanMove = "c5",
                    weight = 95,
                    commentary = "Sicilian Defense — asymmetrical fight for d4 control."
                )
            )
            dao.insertBookSmithEntry(
                BookSmithEntryEntity(
                    bookName = "A.C.A.S Core Repertoire",
                    fenKey = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq",
                    uciMove = "g1f3",
                    sanMove = "Nf3",
                    weight = 92,
                    commentary = "Open Sicilian preparation preparing d4."
                )
            )
        }
        onSeeded()
    }

    suspend fun saveGame(game: ArchivedGameEntity) = dao.insertArchivedGame(game)
    suspend fun deleteGame(id: Long) = dao.deleteArchivedGame(id)

    suspend fun recordEloEyeSession(session: EloEyeSessionEntity) = dao.insertEloEyeSession(session)

    suspend fun saveDoppelMaia(profile: DoppelMaiaProfileEntity) =
        dao.saveDoppelMaiaAtomic(profile)

    suspend fun activateDoppelMaia(id: Long) =
        dao.activateDoppelMaiaAtomic(id)

    suspend fun deleteDoppelMaia(id: Long) =
        dao.deleteDoppelMaiaWithFallback(id)

    suspend fun saveBookEntry(entry: BookSmithEntryEntity) = dao.insertBookSmithEntry(entry)
    suspend fun deleteBookEntry(id: Long) = dao.deleteBookSmithEntry(id)

    suspend fun lookupBookMoveUci(fullFen: String): String? {
        val exact = dao.findBestBookMove(fenKeyOf(fullFen))?.uciMove
        if (exact != null) return exact
        // Backwards-compatible fallback for v1 rows stored without castling rights
        val parts = fullFen.trim().split(Regex("\\s+"))
        if (parts.size >= 2) {
            return dao.findBestBookMove("${parts[0]} ${parts[1]}")?.uciMove
        }
        return null
    }

    suspend fun findCachedDailyPuzzle(dateKey: String, source: String): DailyPuzzleRecordEntity? =
        dao.findPuzzleByDateAndSource(dateKey, source)

    suspend fun findPuzzleById(puzzleId: String): DailyPuzzleRecordEntity? =
        dao.findPuzzleById(puzzleId)

    suspend fun upsertPuzzleRecord(record: DailyPuzzleRecordEntity) =
        dao.upsertPuzzleRecord(record)

    suspend fun countSolvedPuzzles(): Int = dao.countSolvedPuzzles()

    suspend fun getSolvedPuzzleIds(): Set<String> = dao.getSolvedPuzzleIds().toHashSet()

    suspend fun getSolvedDateKeys(): List<String> = dao.getSolvedDateKeys()

    companion object {
        fun fenKeyOf(fullFen: String): String {
            val parts = fullFen.trim().split(Regex("\\s+"))
            return when {
                parts.size >= 3 -> "${parts[0]} ${parts[1]} ${parts[2]}"
                parts.size >= 2 -> "${parts[0]} ${parts[1]}"
                else -> fullFen.trim()
            }
        }

        fun DoppelMaiaProfileEntity.toMaiaConfig(): MaiaPersonalityConfig = MaiaPersonalityConfig(
            targetElo = targetElo,
            aggression = aggression,
            tacticalSharpness = tacticalSharpness,
            riskAppetite = riskAppetite,
            blunderRealism = blunderRealism,
            openingStyle = openingStyle
        )
    }
}

package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "archived_games",
    indices = [Index(value = ["timestampMs"])]
)
data class ArchivedGameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val source: String,
    val variantId: String,
    val result: String,
    val accuracyPct: Int,
    val pgn: String,
    val finalFen: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "elo_eye_sessions",
    indices = [Index(value = ["timestampMs"])]
)
data class EloEyeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val estimatedElo: Int,
    val benchmarkTierElo: Int,
    val accuracyPct: Int,
    val movesTested: Int,
    val brilliantCount: Int,
    val blunderCount: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "doppel_maia_profiles")
data class DoppelMaiaProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetElo: Int,
    val aggression: Float,
    val tacticalSharpness: Float,
    val riskAppetite: Float,
    val blunderRealism: Float,
    val openingStyle: String,
    val isActive: Boolean = false
)

@Entity(
    tableName = "book_smith_entries",
    indices = [
        Index(value = ["fenKey"]),
        Index(value = ["bookName", "fenKey", "uciMove"], unique = true)
    ]
)
data class BookSmithEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookName: String,
    val fenKey: String,
    val uciMove: String,
    val sanMove: String,
    val weight: Int = 100,
    val commentary: String = ""
)

@Entity(
    tableName = "daily_puzzle_records",
    indices = [
        Index(value = ["dateKey", "source"]),
        Index(value = ["solvedAtMs"])
    ]
)
data class DailyPuzzleRecordEntity(
    @PrimaryKey val puzzleId: String,
    val source: String,
    val dateKey: String,
    val title: String,
    val rating: Int,
    val themesCsv: String,
    val startFen: String,
    val setupMoveUci: String,
    val solutionUciCsv: String,
    val sourceUrl: String,
    val solved: Boolean = false,
    val failed: Boolean = false,
    val hintsUsed: Int = 0,
    val attempts: Int = 0,
    val solvedAtMs: Long = 0L
)

@Dao
interface AcasDao {
    @Query("SELECT * FROM archived_games ORDER BY timestampMs DESC")
    fun observeArchivedGames(): Flow<List<ArchivedGameEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArchivedGame(game: ArchivedGameEntity): Long

    @Query("DELETE FROM archived_games WHERE id = :id")
    suspend fun deleteArchivedGame(id: Long)

    @Query("SELECT * FROM elo_eye_sessions ORDER BY timestampMs DESC")
    fun observeEloEyeSessions(): Flow<List<EloEyeSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEloEyeSession(session: EloEyeSessionEntity): Long

    @Query("SELECT * FROM doppel_maia_profiles ORDER BY isActive DESC, id ASC")
    fun observeDoppelMaiaProfiles(): Flow<List<DoppelMaiaProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDoppelMaiaProfile(profile: DoppelMaiaProfileEntity): Long

    @Query("UPDATE doppel_maia_profiles SET isActive = 0")
    suspend fun clearActiveDoppelMaia()

    @Query("UPDATE doppel_maia_profiles SET isActive = 1 WHERE id = :id")
    suspend fun activateDoppelMaia(id: Long)

    @Query("SELECT id FROM doppel_maia_profiles ORDER BY id ASC LIMIT 1")
    suspend fun findFirstDoppelMaiaId(): Long?

    @Query("SELECT COUNT(*) FROM doppel_maia_profiles WHERE isActive = 1")
    suspend fun countActiveDoppelMaia(): Int

    @Query("DELETE FROM doppel_maia_profiles WHERE id = :id")
    suspend fun deleteDoppelMaia(id: Long)

    @Transaction
    suspend fun saveDoppelMaiaAtomic(profile: DoppelMaiaProfileEntity) {
        val insertedId = insertDoppelMaiaProfile(profile)
        if (profile.isActive) {
            clearActiveDoppelMaia()
            activateDoppelMaia(if (profile.id != 0L) profile.id else insertedId)
        }
    }

    @Transaction
    suspend fun activateDoppelMaiaAtomic(id: Long) {
        clearActiveDoppelMaia()
        activateDoppelMaia(id)
    }

    @Transaction
    suspend fun deleteDoppelMaiaWithFallback(id: Long) {
        deleteDoppelMaia(id)
        if (countActiveDoppelMaia() == 0) {
            findFirstDoppelMaiaId()?.let { activateDoppelMaia(it) }
        }
    }

    @Query("SELECT * FROM book_smith_entries ORDER BY bookName ASC, weight DESC")
    fun observeBookSmithEntries(): Flow<List<BookSmithEntryEntity>>

    @Query("SELECT * FROM book_smith_entries WHERE fenKey = :fenKey ORDER BY weight DESC LIMIT 1")
    suspend fun findBestBookMove(fenKey: String): BookSmithEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookSmithEntry(entry: BookSmithEntryEntity): Long

    @Query("DELETE FROM book_smith_entries WHERE id = :id")
    suspend fun deleteBookSmithEntry(id: Long)

    @Query("SELECT COUNT(*) FROM book_smith_entries")
    suspend fun countBookEntries(): Int

    @Query("SELECT COUNT(*) FROM doppel_maia_profiles")
    suspend fun countDoppelProfiles(): Int

    // Daily Tactical Puzzles Cache & History
    @Query("SELECT * FROM daily_puzzle_records ORDER BY solvedAtMs DESC, dateKey DESC")
    fun observePuzzleRecords(): Flow<List<DailyPuzzleRecordEntity>>

    @Query("SELECT * FROM daily_puzzle_records WHERE dateKey = :dateKey AND source = :source LIMIT 1")
    suspend fun findPuzzleByDateAndSource(dateKey: String, source: String): DailyPuzzleRecordEntity?

    @Query("SELECT * FROM daily_puzzle_records WHERE puzzleId = :puzzleId LIMIT 1")
    suspend fun findPuzzleById(puzzleId: String): DailyPuzzleRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPuzzleRecord(record: DailyPuzzleRecordEntity)

    @Query("SELECT COUNT(*) FROM daily_puzzle_records WHERE solved = 1")
    suspend fun countSolvedPuzzles(): Int

    @Query("SELECT DISTINCT dateKey FROM daily_puzzle_records WHERE solved = 1 ORDER BY dateKey DESC")
    suspend fun getSolvedDateKeys(): List<String>

    @Query("SELECT * FROM daily_puzzle_records ORDER BY solvedAtMs DESC, dateKey DESC")
    suspend fun getAllPuzzleRecords(): List<DailyPuzzleRecordEntity>

    @Query("SELECT puzzleId FROM daily_puzzle_records WHERE solved = 1")
    suspend fun getSolvedPuzzleIds(): List<String>

    @Query("UPDATE daily_puzzle_records SET solved = 0, failed = 0, solvedAtMs = 0")
    suspend fun clearSolvedPuzzleFlags()
}

@Database(
    entities = [
        ArchivedGameEntity::class,
        EloEyeSessionEntity::class,
        DoppelMaiaProfileEntity::class,
        BookSmithEntryEntity::class,
        DailyPuzzleRecordEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AcasDatabase : RoomDatabase() {
    abstract fun acasDao(): AcasDao

    companion object {
        @Volatile
        private var INSTANCE: AcasDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Deduplicate any duplicate book entries before creating the unique index
                db.execSQL(
                    """
                    DELETE FROM book_smith_entries
                    WHERE id NOT IN (
                        SELECT MAX(id) FROM book_smith_entries GROUP BY bookName, fenKey, uciMove
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_archived_games_timestampMs ON archived_games(timestampMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_elo_eye_sessions_timestampMs ON elo_eye_sessions(timestampMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_book_smith_entries_fenKey ON book_smith_entries(fenKey)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_book_smith_entries_bookName_fenKey_uciMove " +
                        "ON book_smith_entries(bookName, fenKey, uciMove)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_puzzle_records (
                        puzzleId TEXT NOT NULL PRIMARY KEY,
                        source TEXT NOT NULL,
                        dateKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        rating INTEGER NOT NULL,
                        themesCsv TEXT NOT NULL,
                        startFen TEXT NOT NULL,
                        setupMoveUci TEXT NOT NULL,
                        solutionUciCsv TEXT NOT NULL,
                        sourceUrl TEXT NOT NULL,
                        solved INTEGER NOT NULL,
                        failed INTEGER NOT NULL,
                        hintsUsed INTEGER NOT NULL,
                        attempts INTEGER NOT NULL,
                        solvedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_puzzle_records_dateKey_source ON daily_puzzle_records(dateKey, source)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_puzzle_records_solvedAtMs ON daily_puzzle_records(solvedAtMs)")
            }
        }

        fun getInstance(context: Context): AcasDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AcasDatabase::class.java,
                    "acas_mobile_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

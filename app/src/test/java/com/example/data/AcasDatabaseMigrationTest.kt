package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Regression coverage for [AcasDatabase.MIGRATION_1_2].
 *
 * Each test materialises a v1 database using the exact DDL Room generated for schema version 1
 * ([V1_SCHEMA]), stamps `PRAGMA user_version = 1`, and then opens it through Room. Room applies
 * [AcasDatabase.MIGRATION_1_2] and validates the resulting tables, columns and indices against the
 * compiled v2 entities, so any drift between the migration SQL and [AcasDatabase] fails here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AcasDatabaseMigrationTest {

    private lateinit var context: Context
    private val createdDbs = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        createdDbs.forEach { context.deleteDatabase(it) }
        createdDbs.clear()
    }

    @Test
    fun migrate1To2_preservesRowsDeduplicatesBookEntriesAndCreatesIndices() = runBlocking {
        val dbName = trackDb("acas_migration_1_2_full.db")
        createV1Database(dbName) { db ->
            db.execSQL(
                """
                INSERT INTO archived_games
                    (id, title, source, variantId, result, accuracyPct, pgn, finalFen, timestampMs)
                VALUES
                    (10, 'Kasparov Immortal', 'live', 'standard', '1-0', 94, '1. e4 d6 2. d4 Nf6',
                     'rnbqkb1r/ppp1pppp/3p1n2/8/3PP3/8/PPP2PPP/RNBQKBNR w KQkq - 1 3', 1700000000100)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO elo_eye_sessions
                    (id, estimatedElo, benchmarkTierElo, accuracyPct, movesTested, brilliantCount,
                     blunderCount, timestampMs)
                VALUES
                    (20, 1920, 1900, 89, 30, 3, 1, 1700000000200)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO doppel_maia_profiles
                    (id, name, targetElo, aggression, tacticalSharpness, riskAppetite,
                     blunderRealism, openingStyle, isActive)
                VALUES
                    (30, 'Sharp Tactician', 2050, 0.85, 0.90, 0.72, 0.25, 'Sicilian Najdorf', 1)
                """.trimIndent()
            )
            // Triple duplicate (bookName, fenKey, uciMove): only MAX(id) = 3 may survive.
            db.execSQL(
                """
                INSERT INTO book_smith_entries
                    (id, bookName, fenKey, uciMove, sanMove, weight, commentary)
                VALUES
                    (1, 'Main Repertoire', '$START_FEN', 'e2e4', 'e4', 50, 'older-1'),
                    (2, 'Main Repertoire', '$START_FEN', 'e2e4', 'e4', 80, 'older-2'),
                    (3, 'Main Repertoire', '$START_FEN', 'e2e4', 'e4', 120, 'newest-e4'),
                    (4, 'Main Repertoire', '$START_FEN', 'd2d4', 'd4', 95, 'unique-d4'),
                    (5, 'Blitz Book', '$START_FEN', 'e2e4', 'e4', 60, 'blitz-old'),
                    (6, 'Blitz Book', '$START_FEN', 'e2e4', 'e4', 110, 'blitz-newest')
                """.trimIndent()
            )
        }

        withRoomDb(dbName) { roomDb ->
            val dao = roomDb.acasDao()

            // Room validated the migrated schema against AcasDatabase while opening; verify the
            // indices (including the unique one) landed exactly once.
            nonAutoIndices(roomDb.openHelper.readableDatabase).let { actualIndices ->
                assertTrue(
                    "Missing indices. Expected $EXPECTED_INDICES, found $actualIndices",
                    actualIndices.containsAll(EXPECTED_INDICES)
                )
            }
            assertTrue(
                isIndexUnique(
                    roomDb.openHelper.readableDatabase,
                    "book_smith_entries",
                    "index_book_smith_entries_bookName_fenKey_uciMove"
                )
            )
            assertFalse(
                isIndexUnique(
                    roomDb.openHelper.readableDatabase,
                    "book_smith_entries",
                    "index_book_smith_entries_fenKey"
                )
            )

            val games = dao.observeArchivedGames().first()
            assertEquals(1, games.size)
            assertEquals(10L, games.single().id)
            assertEquals("Kasparov Immortal", games.single().title)
            assertEquals("live", games.single().source)
            assertEquals("standard", games.single().variantId)
            assertEquals("1-0", games.single().result)
            assertEquals(94, games.single().accuracyPct)
            assertEquals(1700000000100L, games.single().timestampMs)

            val sessions = dao.observeEloEyeSessions().first()
            assertEquals(1, sessions.size)
            assertEquals(20L, sessions.single().id)
            assertEquals(1920, sessions.single().estimatedElo)
            assertEquals(1900, sessions.single().benchmarkTierElo)
            assertEquals(89, sessions.single().accuracyPct)
            assertEquals(30, sessions.single().movesTested)
            assertEquals(3, sessions.single().brilliantCount)
            assertEquals(1, sessions.single().blunderCount)

            val profiles = dao.observeDoppelMaiaProfiles().first()
            assertEquals(1, profiles.size)
            assertEquals(30L, profiles.single().id)
            assertEquals("Sharp Tactician", profiles.single().name)
            assertEquals(2050, profiles.single().targetElo)
            assertEquals(0.85f, profiles.single().aggression, 0.0001f)
            assertEquals(0.90f, profiles.single().tacticalSharpness, 0.0001f)
            assertEquals(0.72f, profiles.single().riskAppetite, 0.0001f)
            assertEquals(0.25f, profiles.single().blunderRealism, 0.0001f)
            assertEquals("Sicilian Najdorf", profiles.single().openingStyle)
            assertTrue(profiles.single().isActive)
            assertEquals(1, dao.countDoppelProfiles())

            // ORDER BY bookName ASC, weight DESC
            val books = dao.observeBookSmithEntries().first()
            assertEquals(3, books.size)
            assertEquals(3, dao.countBookEntries())
            assertEquals(listOf(6L, 3L, 4L), books.map { it.id })
            assertEquals("newest-e4", books.single { it.id == 3L }.commentary)
            assertEquals(120, books.single { it.id == 3L }.weight)
            assertEquals("unique-d4", books.single { it.id == 4L }.commentary)
            assertEquals("blitz-newest", books.single { it.id == 6L }.commentary)

            val bestMove = dao.findBestBookMove(START_FEN)
            assertNotNull(bestMove)
            assertEquals(3L, bestMove!!.id)

            // The unique index must reject duplicates that v1 data could hold.
            try {
                roomDb.openHelper.writableDatabase.execSQL(
                    """
                    INSERT INTO book_smith_entries
                        (bookName, fenKey, uciMove, sanMove, weight, commentary)
                    VALUES
                        ('Main Repertoire', '$START_FEN', 'e2e4', 'e4', 10, 'duplicate')
                    """.trimIndent()
                )
                fail("Unique index must reject duplicate (bookName, fenKey, uciMove)")
            } catch (_: SQLiteConstraintException) {
                // Expected.
            }

            // daily_puzzle_records is created empty by the migration and is writable afterwards.
            assertTrue(dao.observePuzzleRecords().first().isEmpty())
            val puzzle = DailyPuzzleRecordEntity(
                puzzleId = "lichess-test-001",
                source = "lichess",
                dateKey = "2026-12-07",
                title = "Back-Rank Mate",
                rating = 1650,
                themesCsv = "mate,mateIn2,backRankMate",
                startFen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
                setupMoveUci = "g8h8",
                solutionUciCsv = "d1d8",
                sourceUrl = "https://lichess.org/training/test001",
                solved = true,
                failed = false,
                hintsUsed = 0,
                attempts = 1,
                solvedAtMs = 1700000000999L
            )
            dao.upsertPuzzleRecord(puzzle)
            assertEquals(puzzle, dao.findPuzzleById("lichess-test-001"))
            assertEquals(puzzle, dao.findPuzzleByDateAndSource("2026-12-07", "lichess"))
            assertEquals(1, dao.countSolvedPuzzles())
            assertEquals(listOf("2026-12-07"), dao.getSolvedDateKeys())
            assertEquals(listOf("lichess-test-001"), dao.getSolvedPuzzleIds())
            assertEquals(listOf(puzzle), dao.getAllPuzzleRecords())

            dao.clearSolvedPuzzleFlags()
            assertEquals(0, dao.countSolvedPuzzles())
            assertTrue(dao.getSolvedPuzzleIds().isEmpty())
        }
    }

    @Test
    fun migrate1To2_emptyDatabase_succeedsAndOpensWithRoom() = runBlocking {
        val dbName = trackDb("acas_migration_1_2_empty.db")
        createV1Database(dbName)

        withRoomDb(dbName) { roomDb ->
            val dao = roomDb.acasDao()
            assertEquals(0, dao.countBookEntries())
            assertEquals(0, dao.countDoppelProfiles())
            assertEquals(0, dao.countSolvedPuzzles())
            assertTrue(dao.observeArchivedGames().first().isEmpty())
            assertTrue(dao.observeEloEyeSessions().first().isEmpty())
            assertTrue(dao.observeDoppelMaiaProfiles().first().isEmpty())
            assertTrue(dao.observePuzzleRecords().first().isEmpty())
        }
    }

    @Test
    fun migrate1To2_reentryIsIdempotent() = runBlocking {
        val dbName = trackDb("acas_migration_1_2_idempotent.db")
        createV1Database(dbName) { db ->
            db.execSQL(
                """
                INSERT INTO book_smith_entries
                    (id, bookName, fenKey, uciMove, sanMove, weight, commentary)
                VALUES
                    (1, 'Main', 'fen-1', 'e2e4', 'e4', 50, 'old'),
                    (2, 'Main', 'fen-1', 'e2e4', 'e4', 100, 'keep')
                """.trimIndent()
            )
        }

        withRoomDb(dbName) { roomDb ->
            // Re-running the migration on an already-migrated database must be a no-op.
            AcasDatabase.MIGRATION_1_2.migrate(roomDb.openHelper.writableDatabase)
            roomDb.openHelper.readableDatabase.query(
                "SELECT id, commentary FROM book_smith_entries"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2L, cursor.getLong(0))
                assertEquals("keep", cursor.getString(1))
                assertFalse(cursor.moveToNext())
            }
            assertEquals(1, roomDb.acasDao().countBookEntries())
            assertEquals(
                EXPECTED_INDICES.size,
                nonAutoIndices(roomDb.openHelper.readableDatabase)
                    .count { it.startsWith("index_") }
            )
        }
    }

    /**
     * Guards the committed exports under `app/schemas/com.example.data.AcasDatabase`. Skipped until
     * the first KSP export is committed, and CI regenerates them to catch drift.
     */
    @Test
    fun exportedSchemas_matchCompiledDatabase() = runBlocking {
        assumeTrue("Exported Room schemas have not been committed yet", schemaDir() != null)
        val dir = requireNotNull(schemaDir())
        val schema1 = readDatabase(dir, "1.json")
        val schema2 = readDatabase(dir, "2.json")

        assertEquals(1, schema1.getInt("version"))
        assertEquals(2, schema2.getInt("version"))
        assertEquals(V1_TABLES, tableNames(schema1))
        assertEquals(V2_TABLES, tableNames(schema2))
        assertEquals(15, columnNames(schema2, "daily_puzzle_records").size)
        assertTrue(
            "v1 book_smith_entries has no indices; MIGRATION_1_2 adds them",
            indicesOf(schema1, "book_smith_entries").isEmpty()
        )
        assertEquals(2, indicesOf(schema2, "book_smith_entries").size)

        val hash1 = schema1.getString("identityHash")
        val hash2 = schema2.getString("identityHash")
        assertTrue("v1 identityHash must be 32-char lowercase hex", hash1.matches(HEX_32))
        assertTrue("v2 identityHash must be 32-char lowercase hex", hash2.matches(HEX_32))
        assertFalse("v1 and v2 must not share an identityHash", hash1 == hash2)

        // The compiled AcasDatabase_Impl must publish exactly the hash recorded in 2.json, or Room
        // would reject a migrated database at runtime.
        val dbName = trackDb("acas_identity_check.db")
        withRoomDb(dbName) { roomDb ->
            val runtimeHash = roomDb.openHelper.readableDatabase
                .query("SELECT identity_hash FROM room_master_table WHERE id = 42")
                .use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    cursor.getString(0)
                }
            assertEquals("KSP identity hash drifted from app/schemas/2.json", hash2, runtimeHash)
        }
    }

    /**
     * Creates a v1 database from the DDL Room generated for schema version 1 and stamps
     * `user_version = 1` so that opening it through Room exercises [AcasDatabase.MIGRATION_1_2].
     */
    private fun createV1Database(name: String, populate: (SQLiteDatabase) -> Unit = {}) {
        context.deleteDatabase(name)
        createdDbs += name
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            db.beginTransaction()
            try {
                V1_SCHEMA.forEach { db.execSQL(it) }
                populate(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            db.version = 1
        } finally {
            db.close()
        }
    }

    /** Opens the database through Room (applying [AcasDatabase.MIGRATION_1_2]) and closes it. */
    private suspend fun <T> withRoomDb(name: String, block: suspend (AcasDatabase) -> T): T {
        val roomDb = Room.databaseBuilder(context, AcasDatabase::class.java, name)
            .addMigrations(AcasDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        return try {
            block(roomDb)
        } finally {
            roomDb.close()
        }
    }

    private fun trackDb(name: String): String {
        context.deleteDatabase(name)
        createdDbs += name
        return name
    }

    private fun schemaDir(): File? = listOf(
        File("schemas/com.example.data.AcasDatabase"),
        File("app/schemas/com.example.data.AcasDatabase")
    ).firstOrNull { File(it, "1.json").isFile && File(it, "2.json").isFile }

    private fun readDatabase(dir: File, fileName: String): JSONObject =
        JSONObject(File(dir, fileName).readText()).getJSONObject("database")

    private fun entity(schema: JSONObject, table: String): JSONObject {
        val entities = schema.getJSONArray("entities")
        for (index in 0 until entities.length()) {
            val candidate = entities.getJSONObject(index)
            if (candidate.getString("tableName") == table) return candidate
        }
        throw AssertionError("Table $table not found in exported schema")
    }

    private fun tableNames(schema: JSONObject): List<String> {
        val entities = schema.getJSONArray("entities")
        return (0 until entities.length())
            .map { entities.getJSONObject(it).getString("tableName") }
            .sorted()
    }

    private fun columnNames(schema: JSONObject, table: String): List<String> {
        val fields = entity(schema, table).getJSONArray("fields")
        return (0 until fields.length()).map { fields.getJSONObject(it).getString("columnName") }
    }

    private fun indicesOf(schema: JSONObject, table: String): List<String> {
        val indices = entity(schema, table).optJSONArray("indices") ?: return emptyList()
        return (0 until indices.length()).map { indices.getJSONObject(it).getString("name") }
    }

    private fun nonAutoIndices(db: SupportSQLiteDatabase): Set<String> {
        val names = mutableSetOf<String>()
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite_autoindex_%'"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                names += cursor.getString(0)
            }
        }
        return names
    }

    private fun isIndexUnique(db: SupportSQLiteDatabase, table: String, indexName: String): Boolean {
        db.query("PRAGMA index_list(`$table`)").use { cursor ->
            val nameCol = cursor.getColumnIndexOrThrow("name")
            val uniqueCol = cursor.getColumnIndexOrThrow("unique")
            while (cursor.moveToNext()) {
                if (cursor.getString(nameCol) == indexName) {
                    return cursor.getInt(uniqueCol) == 1
                }
            }
        }
        return false
    }

    private companion object {
        private const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"
        private val HEX_32 = Regex("[0-9a-f]{32}")

        /** Room-generated schema version 1: four tables, no indices, no puzzle cache. */
        private val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `archived_games` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`source` TEXT NOT NULL, " +
                "`variantId` TEXT NOT NULL, " +
                "`result` TEXT NOT NULL, " +
                "`accuracyPct` INTEGER NOT NULL, " +
                "`pgn` TEXT NOT NULL, " +
                "`finalFen` TEXT NOT NULL, " +
                "`timestampMs` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `elo_eye_sessions` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`estimatedElo` INTEGER NOT NULL, " +
                "`benchmarkTierElo` INTEGER NOT NULL, " +
                "`accuracyPct` INTEGER NOT NULL, " +
                "`movesTested` INTEGER NOT NULL, " +
                "`brilliantCount` INTEGER NOT NULL, " +
                "`blunderCount` INTEGER NOT NULL, " +
                "`timestampMs` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `doppel_maia_profiles` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`targetElo` INTEGER NOT NULL, " +
                "`aggression` REAL NOT NULL, " +
                "`tacticalSharpness` REAL NOT NULL, " +
                "`riskAppetite` REAL NOT NULL, " +
                "`blunderRealism` REAL NOT NULL, " +
                "`openingStyle` TEXT NOT NULL, " +
                "`isActive` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `book_smith_entries` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bookName` TEXT NOT NULL, " +
                "`fenKey` TEXT NOT NULL, " +
                "`uciMove` TEXT NOT NULL, " +
                "`sanMove` TEXT NOT NULL, " +
                "`weight` INTEGER NOT NULL, " +
                "`commentary` TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"
        )

        private val V1_TABLES = listOf(
            "archived_games",
            "book_smith_entries",
            "doppel_maia_profiles",
            "elo_eye_sessions"
        )
        private val V2_TABLES = (V1_TABLES + "daily_puzzle_records").sorted()
        private val EXPECTED_INDICES = setOf(
            "index_archived_games_timestampMs",
            "index_elo_eye_sessions_timestampMs",
            "index_book_smith_entries_fenKey",
            "index_book_smith_entries_bookName_fenKey_uciMove",
            "index_daily_puzzle_records_dateKey_source",
            "index_daily_puzzle_records_solvedAtMs"
        )
    }
}

package com.example.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** A simulated v1 installation must migrate without deleting saved games. */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationDeviceTest {
    @Test fun legacyDatabaseMigratesAndPreservesGames() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-device-test.db"
        context.deleteDatabase(name)
        val old = context.openOrCreateDatabase(name, 0, null)
        try {
            old.execSQL("CREATE TABLE archived_games (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, source TEXT NOT NULL, variantId TEXT NOT NULL, result TEXT NOT NULL, accuracyPct INTEGER NOT NULL, pgn TEXT NOT NULL, finalFen TEXT NOT NULL, timestampMs INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE elo_eye_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, estimatedElo INTEGER NOT NULL, benchmarkTierElo INTEGER NOT NULL, accuracyPct INTEGER NOT NULL, movesTested INTEGER NOT NULL, brilliantCount INTEGER NOT NULL, blunderCount INTEGER NOT NULL, timestampMs INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE doppel_maia_profiles (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, targetElo INTEGER NOT NULL, aggression REAL NOT NULL, tacticalSharpness REAL NOT NULL, riskAppetite REAL NOT NULL, blunderRealism REAL NOT NULL, openingStyle TEXT NOT NULL, isActive INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE book_smith_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookName TEXT NOT NULL, fenKey TEXT NOT NULL, uciMove TEXT NOT NULL, sanMove TEXT NOT NULL, weight INTEGER NOT NULL, commentary TEXT NOT NULL)")
            old.execSQL("INSERT INTO archived_games(title,source,variantId,result,accuracyPct,pgn,finalFen,timestampMs) VALUES('Saved game','local','standard','*',0,'1. e4 *','fen',1)")
            old.execSQL("INSERT INTO book_smith_entries(bookName,fenKey,uciMove,sanMove,weight,commentary) VALUES('book','fen','e2e4','e4',1,'old'),('book','fen','e2e4','e4',2,'new')")
            old.version = 1
        } finally { old.close() }
        val db = Room.databaseBuilder(context, AcasDatabase::class.java, name)
            .addMigrations(AcasDatabase.MIGRATION_1_2).build()
        try {
            val saved = db.acasDao().observeArchivedGames().first()
            assertEquals(1, saved.size)
            assertEquals("Saved game", saved.single().title)
            val books = db.acasDao().observeBookSmithEntries().first()
            assertEquals(1, books.size)
            assertEquals("new", books.single().commentary)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}

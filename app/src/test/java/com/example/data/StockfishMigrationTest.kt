package com.example.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.chess.EngineKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StockfishMigrationTest {
    @Test fun bulletPresetRestoresSavedProfilesAndLiveControls() = runBlocking {
        val store = AcasPreferencesStore(ApplicationProvider.getApplicationContext<Context>())
        val initial = store.settingsFlow.first()
        val custom = initial.copy(moveDisplayDelayMs = 500, onlyCalculateOwnTurn = false,
            liveOnlyTopMoves = true, movesOnDemand = true, liveAlwaysMyTurn = true,
            liveFutureMoveCount = 3, maxPvArrows = 2,
            engineProfiles = initial.engineProfiles.map { if (it.id == "stockfish_19_lite") it.copy(moveTimeMs = 25, searchNodes = 1234) else it })
        store.saveBulletPreset(custom)
        store.setMoveDisplayDelayMs(0)
        store.setLiveOnlyTopMoves(false)
        store.setMovesOnDemand(false)
        store.applyLowLatencyPreset()
        val restored = store.settingsFlow.first()
        assertTrue(restored.hasCustomBulletPreset)
        assertEquals(500, restored.moveDisplayDelayMs)
        assertTrue(restored.liveOnlyTopMoves)
        assertTrue(restored.movesOnDemand)
        assertTrue(restored.liveAlwaysMyTurn)
        assertEquals(3, restored.liveFutureMoveCount)
        assertEquals(25, restored.engineProfiles.single { it.id == "stockfish_19_lite" }.moveTimeMs)
        assertEquals(1234L, restored.engineProfiles.single { it.id == "stockfish_19_lite" }.searchNodes)
        store.resetBulletPreset()
        assertFalse(store.settingsFlow.first().hasCustomBulletPreset)
    }
    @Test fun oldProfileMigratesAndSelectionIsExclusive() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AcasPreferencesStore(context)
        val old = AcasSettings.defaultEngineProfiles().first { it.id == "stockfish_arm64" }
            .copy(name = "Stockfish 18 (local)", depth = 19, enabled = false)
        store.saveEngineProfiles(listOf(old))
        val migrated = store.settingsFlow.first().engineProfiles
        val full = migrated.single { it.id == "stockfish_arm64" }
        val lite = migrated.single { it.id == "stockfish_19_lite" }
        assertEquals("Stockfish 19 Full (local)", full.name)
        assertEquals(19, full.depth)
        assertFalse(full.enabled)
        assertFalse(lite.enabled)
        store.updateEngineProfile(full.copy(enabled = true))
        store.updateEngineProfile(lite.copy(enabled = true))
        val selected = store.settingsFlow.first().engineProfiles.filter { it.kind == EngineKind.NATIVE_STOCKFISH_UCI && it.enabled }
        assertEquals(1, selected.size)
        assertTrue(selected.single().id == "stockfish_19_lite")
    }
}

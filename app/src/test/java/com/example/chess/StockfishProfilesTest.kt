package com.example.chess

import com.example.data.AcasSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockfishProfilesTest {
    @Test fun defaultProfilesOfferBothActualFlavoursWithoutEnablingBoth() {
        val profiles = AcasSettings.defaultEngineProfiles()
        val full = profiles.single { it.id == StockfishProfiles.FULL_ID }
        val lite = profiles.single { it.id == StockfishProfiles.LITE_ID }
        assertTrue(full.enabled)
        assertFalse(lite.enabled)
        assertFalse(StockfishProfiles.isLite(full))
        assertTrue(StockfishProfiles.isLite(lite))
        assertEquals("Stockfish 19 Lite (local)", StockfishProfiles.name(lite))
    }
}

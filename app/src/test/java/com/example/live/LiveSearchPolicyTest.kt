package com.example.live

import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSearchPolicyTest {
    @Test fun barSharingNeverMisrepresentsRemoteMaiaOrFusionAsNative() {
        val native = EngineProfile(id = "native", name = "Native", kind = EngineKind.NATIVE_STOCKFISH_UCI)
        val remote = native.copy(id = "remote", kind = EngineKind.EXTERNAL_WS)
        assertTrue(mayShareNativeBar(true, listOf(native), false, false, false))
        assertFalse(mayShareNativeBar(false, listOf(native), false, false, false))
        assertFalse(mayShareNativeBar(true, listOf(native, remote), false, false, false))
        assertFalse(mayShareNativeBar(true, listOf(native), true, false, false))
        assertFalse(mayShareNativeBar(true, listOf(native), false, true, false))
        assertFalse(mayShareNativeBar(true, listOf(native), false, false, true))
        assertFalse(mayShareNativeBar(true, listOf(native.copy(enabled = false)), false, false, false))
    }

    @Test fun lowLatencyPresetOnlyChangesEnabledNativeProfiles() {
        val native = EngineProfile(id = "native", name = "Native", kind = EngineKind.NATIVE_STOCKFISH_UCI)
        val fast = lowLatencyNativeProfile(native)
        assertEquals(1, fast.threads)
        assertEquals(32, fast.hashMb)
        assertEquals(1, fast.multiPv)
        assertEquals(8, fast.depth)
        assertEquals(50_000L, fast.searchNodes)
        assertEquals(300, fast.moveTimeMs)
        val disabled = native.copy(enabled = false)
        assertEquals(disabled, lowLatencyNativeProfile(disabled))
        val remote = native.copy(kind = EngineKind.EXTERNAL_WS)
        assertEquals(remote, lowLatencyNativeProfile(remote))
    }

    @Test fun finalOnlySuppressesIntermediateUpdatesWithoutReducingMultiPv() {
        assertTrue(shouldPublishLiveEngineUpdate(false, false))
        assertTrue(shouldPublishLiveEngineUpdate(false, true))
        assertFalse(shouldPublishLiveEngineUpdate(true, false))
        assertTrue(shouldPublishLiveEngineUpdate(true, true))
    }

    @Test fun pauseCombinesIndependentReasons() {
        assertFalse(shouldPauseLive(false, true, false))
        assertTrue(shouldPauseLive(true, true, false))
        assertTrue(shouldPauseLive(false, false, false))
        assertTrue(shouldPauseLive(false, true, true))
        assertTrue(shouldPauseLive(true, true, true))
    }

    @Test fun ownTurnPolicyAllowsExplicitOpponentFeatures() {
        assertTrue(shouldSearchLiveTurn(false, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, true, false, false))
        assertFalse(shouldSearchLiveTurn(true, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, false, true, false))
        assertTrue(shouldSearchLiveTurn(true, false, false, true))
    }
}

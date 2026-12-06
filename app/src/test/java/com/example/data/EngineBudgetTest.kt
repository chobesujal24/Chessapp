package com.example.data

import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineBudgetTest {
    @Test fun lowRamDeviceStaysSmall() {
        val budget = EngineBudget.compute(totalRamMb = 2_000, memoryClassMb = 128, lowRamDevice = true, cpuCount = 8)
        assertEquals(1, budget.stockfishThreads)
        assertEquals(32, budget.stockfishHashMb)
        assertEquals(32, budget.liteHashMb)
        assertTrue(budget.stockfishMoveTimeMs <= 1800)
    }

    @Test fun fourGigabytePhoneGetsTwoThreadsAnd64Megabytes() {
        val budget = EngineBudget.compute(totalRamMb = 3_800, memoryClassMb = 192, lowRamDevice = false, cpuCount = 8)
        // Always leave a core for the UI/WebView, but never drop below two threads
        // when the phone has the cores for it.
        assertEquals(2, budget.stockfishThreads)
        assertEquals(64, budget.stockfishHashMb)
        assertEquals(1, budget.liteThreads)
        val twoCores = EngineBudget.compute(totalRamMb = 3_800, memoryClassMb = 192, lowRamDevice = false, cpuCount = 2)
        assertEquals(1, twoCores.stockfishThreads)
    }

    @Test fun unknownTotalRamFallsBackToHeapClass() {
        val small = EngineBudget.compute(totalRamMb = 0, memoryClassMb = 128, lowRamDevice = false, cpuCount = 4)
        assertEquals(1, small.stockfishThreads)
        val large = EngineBudget.compute(totalRamMb = 0, memoryClassMb = 512, lowRamDevice = false, cpuCount = 8)
        assertTrue(large.stockfishThreads >= 2)
    }

    @Test fun flagshipNeverAsksForMoreThanEightThreads() {
        val budget = EngineBudget.compute(totalRamMb = 16_000, memoryClassMb = 512, lowRamDevice = false, cpuCount = 16)
        assertEquals(EngineBudget.MAX_THREADS, budget.stockfishThreads)
        assertEquals(256, budget.stockfishHashMb)
        assertTrue(budget.kotlinThreads <= 4)
    }

    @Test fun singleCoreDeviceGetsOneThread() {
        val budget = EngineBudget.compute(totalRamMb = 3_000, memoryClassMb = 192, lowRamDevice = false, cpuCount = 1)
        assertEquals(1, budget.stockfishThreads)
        assertEquals(1, budget.kotlinThreads)
    }

    @Test fun defaultProfilesUseTheDeviceBudget() {
        val budget = EngineBudget.compute(totalRamMb = 3_800, memoryClassMb = 192, lowRamDevice = false, cpuCount = 8)
        val profiles = AcasSettings.defaultEngineProfiles(budget)
        val full = profiles.single { it.id == "stockfish_arm64" }
        val lite = profiles.single { it.id == "stockfish_19_lite" }
        assertEquals(budget.stockfishThreads, full.threads)
        assertEquals(budget.stockfishHashMb, full.hashMb)
        assertEquals(budget.liteThreads, lite.threads)
        assertEquals(budget.liteHashMb, lite.hashMb)
    }

    @Test fun rebaseReplacesOnlyUntouchedProfiles() {
        val budget = EngineBudget.compute(totalRamMb = 3_800, memoryClassMb = 192, lowRamDevice = false, cpuCount = 8)
        val untouched = EngineProfile(
            id = "stockfish_arm64", name = "Stockfish 19 Full (local)",
            kind = EngineKind.NATIVE_STOCKFISH_UCI, threads = 4, hashMb = 256
        )
        val tuned = EngineProfile(
            id = "stockfish_19_lite", name = "Stockfish 19 Lite (local)",
            kind = EngineKind.NATIVE_STOCKFISH_UCI, threads = 6, hashMb = 400
        )
        val result = budget.rebase(listOf(untouched, tuned))
        assertEquals(budget.stockfishThreads, result[0].threads)
        assertEquals(budget.stockfishHashMb, result[0].hashMb)
        assertEquals(6, result[1].threads)
        assertEquals(400, result[1].hashMb)
    }

    @Test fun forcedRebaseOverridesTunedProfiles() {
        val budget = EngineBudget.compute(totalRamMb = 3_800, memoryClassMb = 192, lowRamDevice = false, cpuCount = 8)
        val tuned = EngineProfile(
            id = "stockfish_arm64", name = "Stockfish 19 Full (local)",
            kind = EngineKind.NATIVE_STOCKFISH_UCI, threads = 6, hashMb = 400
        )
        val result = budget.rebase(listOf(tuned), force = true)
        assertEquals(budget.stockfishThreads, result.single().threads)
    }

    @Test fun highRamLowCoreDeviceDoesNotOversubscribe() {
        val oneCore = EngineBudget.compute(totalRamMb = 8_000, memoryClassMb = 512, lowRamDevice = false, cpuCount = 1)
        assertEquals(1, oneCore.stockfishThreads)
        val twoCores = EngineBudget.compute(totalRamMb = 8_000, memoryClassMb = 512, lowRamDevice = false, cpuCount = 2)
        assertEquals(1, twoCores.stockfishThreads)
    }

    @Test fun rebaseChecksEachProfileAgainstItsOwnHistoricalDefault() {
        val budget = EngineBudget.compute(totalRamMb = 12_000, memoryClassMb = 512, lowRamDevice = false, cpuCount = 8)
        // User manually lowered Stockfish Full to 2 threads / 64 MB (which happened to be Lite's old default).
        val loweredFull = EngineProfile(
            id = "stockfish_arm64", name = "Stockfish 19 Full (local)",
            kind = EngineKind.NATIVE_STOCKFISH_UCI, threads = 2, hashMb = 64
        )
        val untouchedLite = EngineProfile(
            id = "stockfish_19_lite", name = "Stockfish 19 Lite (local)",
            kind = EngineKind.NATIVE_STOCKFISH_UCI, threads = 2, hashMb = 64
        )
        val result = budget.rebase(listOf(loweredFull, untouchedLite))
        assertEquals(2, result[0].threads)
        assertEquals(64, result[0].hashMb)
        assertEquals(budget.liteThreads, result[1].threads)
        assertEquals(budget.liteHashMb, result[1].hashMb)
    }

    @Test fun rebaseIsIdempotentOnFreshDefaultProfiles() {
        val budget = EngineBudget.compute(totalRamMb = 12_000, memoryClassMb = 512, lowRamDevice = false, cpuCount = 8)
        val defaults = AcasSettings.defaultEngineProfiles(budget)
        assertEquals(defaults, budget.rebase(defaults))
        val fallback = defaults.single { it.id == "wasm_lozza" }
        assertEquals(1, fallback.threads)
        assertEquals(budget.liteHashMb, fallback.hashMb)
    }
}

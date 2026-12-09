package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UciWsConnectBackoffTest {
    @Test fun delaysGrowExponentiallyAndCap() {
        val backoff = UciWsConnectBackoff(baseMs = 1_000L, maxMs = 30_000L)
        assertEquals(0L, backoff.delayFor(0))
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..7).map(backoff::delayFor))
        assertEquals(30_000L, backoff.delayFor(1_000))
    }

    @Test fun failureBlocksUntilDelayPassesAndSuccessClears() {
        val backoff = UciWsConnectBackoff()
        val url = "ws://192.168.1.5:8080"
        assertFalse(backoff.isBlocked(url, 0L))
        assertEquals(1_000L, backoff.recordFailure(url, 0L))
        assertTrue(backoff.isBlocked(url, 999L))
        assertFalse(backoff.isBlocked(url, 1_000L))
        assertEquals(2_000L, backoff.recordFailure(url, 1_000L))
        assertTrue(backoff.isBlocked(url, 2_500L))
        backoff.recordSuccess(url)
        assertFalse(backoff.isBlocked(url, 2_500L))
        assertEquals(1_000L, backoff.recordFailure(url, 3_000L))
    }

    @Test fun changingUrlResetsBackoff() {
        val backoff = UciWsConnectBackoff()
        backoff.recordFailure("ws://old:1", 0L)
        backoff.recordFailure("ws://old:1", 0L)
        assertFalse(backoff.isBlocked("wss://new.example", 10L))
        assertEquals(1_000L, backoff.recordFailure("wss://new.example", 10L))
    }
}

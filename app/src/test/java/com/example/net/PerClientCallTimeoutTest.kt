package com.example.net

import com.example.chess.TacticalPuzzleClient
import com.example.live.ChessComPubApiClient
import com.example.live.LichessSyncClient
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bounded JSON clients must carry a whole-call timeout (audit P2-12): readTimeout alone resets
 * on every trickled byte, so a hostile server could keep a sync alive indefinitely.
 * Download clients (APK/model/sprite), the UCI WebSocket client, and the streaming LLM client
 * intentionally carry no callTimeout and are out of scope here.
 */
class PerClientCallTimeoutTest {
    private fun callTimeoutMillisOf(target: Any): Long {
        val field = target::class.java.getDeclaredField("httpClient")
        field.isAccessible = true
        // OkHttp exposes the millisecond timeout as Int; widen for the Long-declared helper.
        return (field.get(target) as OkHttpClient).callTimeoutMillis.toLong()
    }

    @Test fun chessComPubApiClientBoundsTheWholeCall() {
        assertTrue(callTimeoutMillisOf(ChessComPubApiClient()) > 0L)
    }

    @Test fun lichessSyncClientBoundsTheWholeCall() {
        assertTrue(callTimeoutMillisOf(LichessSyncClient()) > 0L)
    }

    @Test fun tacticalPuzzleClientBoundsTheWholeCall() {
        assertTrue(callTimeoutMillisOf(TacticalPuzzleClient()) > 0L)
    }
}

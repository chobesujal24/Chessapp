package com.example.maia

import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PublicGameRequestTest {
    private fun route(query: String) = PublicGameRequest.target(Uri.parse("https://appassets.androidplatform.net/maia/games.download?$query"))
    @Test fun constructsOnlyFixedPublicHosts() {
        assertEquals("https://api.chess.com/pub/player/abc/games/archives", route("site=chesscom&user=AbC&path=archives"))
        assertEquals("https://api.chess.com/pub/player/abc/games/2025/02", route("site=chesscom&user=abc&path=month&year=2025&month=02"))
        val lichess = Uri.parse(route("site=lichess&user=abc&path=games&max=20&category=rapid&since=1700000000000"))
        assertEquals("lichess.org", lichess.host)
        assertEquals("/api/games/user/abc", lichess.path)
        assertEquals("rapid", lichess.getQueryParameter("perfType"))
        assertEquals("true", lichess.getQueryParameter("pgnInJson"))
    }
    @Test fun rejectsInvalidOrHostileOptions() {
        assertNull(route("site=chesscom&user=%2e%2e%2fadmin&path=archives"))
        assertNull(route("site=chesscom&user=abc&path=month&year=2025&month=99"))
        assertNull(route("site=lichess&user=abc&path=games&max=5001&category=all"))
        assertNull(route("site=lichess&user=abc&path=games&max=10&category=all&since=2&until=1"))
        assertNull(route("site=other&user=abc&path=archives"))
    }
}

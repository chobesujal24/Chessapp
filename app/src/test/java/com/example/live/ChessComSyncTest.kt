package com.example.live

import org.junit.Assert.*
import org.junit.Test

class ChessComSyncTest {
    @Test fun acceptsOnlyTheRequestedAccountsOfficialArchives() {
        val check = ChessComPubApiClient.Companion::isArchiveUrlForUser
        assertTrue(check("https://api.chess.com/pub/player/alice/games/2026/01", "alice"))
        assertFalse(check("https://example.com/pub/player/alice/games/2026/01", "alice"))
        assertFalse(check("https://api.chess.com.evil.test/pub/player/alice/games/2026/01", "alice"))
        assertFalse(check("https://api.chess.com/pub/player/bob/games/2026/01", "alice"))
        assertFalse(check("https://api.chess.com/pub/player/alice/games/2026/13", "alice"))
        assertFalse(check("https://api.chess.com/pub/player/alice/games/2026/01?x=y", "alice"))
    }
}

package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class UciSearchSettingsTest {
    @Test fun nodesOverrideDepthAndTimeCanBeShortOrUncapped() {
        assertEquals("go nodes 50000 movetime 50", UciSearchSettings.goCommand(8, 50, 50_000))
        assertEquals("go nodes 1", UciSearchSettings.goCommand(8, 0, 1))
        assertEquals("go depth 8 searchmoves e2e4 e2e3", UciSearchSettings.goCommand(8, 0, 0,
            listOf("e2e4", "e2e3", "e2e4", "e2e4\nquit")))
        assertEquals("go nodes 50000", UciSearchSettings.goCommand(8, 0, 50_000))
        assertEquals("go depth 8", UciSearchSettings.goCommand(8, 0, 0))
        assertEquals("go depth 100", UciSearchSettings.goCommand(0, 0, 0))
        assertEquals("go movetime 25 depth 8", UciSearchSettings.goCommand(8, 25, 0))
    }

    @Test fun uncappedMeansNoDepthArgumentButKeepsTimeLimit() {
        assertNull(UciSearchSettings.depthLimit(0))
        assertEquals("go movetime 5000", UciSearchSettings.goCommand(0, 5000))
        assertEquals("go movetime 5000 depth 80", UciSearchSettings.goCommand(80, 5000))
        assertEquals(128, UciSearchSettings.depthLimit(999))
    }
}

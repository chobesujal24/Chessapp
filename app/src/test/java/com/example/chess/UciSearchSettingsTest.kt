package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class UciSearchSettingsTest {
    @Test fun uncappedMeansNoDepthArgumentButKeepsTimeLimit() {
        assertNull(UciSearchSettings.depthLimit(0))
        assertEquals("go movetime 5000", UciSearchSettings.goCommand(0, 5000))
        assertEquals("go movetime 5000 depth 80", UciSearchSettings.goCommand(80, 5000))
        assertEquals(128, UciSearchSettings.depthLimit(999))
    }
}

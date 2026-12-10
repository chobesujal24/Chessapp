package com.example.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LiveDisconnectTest {
    @Test fun disconnectClearsStaleFenAndVisibleAnalysis() {
        val state = LiveArenaUiState(boardDetected = true, detectedFen = "old position", isEvaluating = true,
            playerColorWhite = true, liveOpeningLabel = "old opening")
        val cleared = state.clearedForDisconnect()
        assertFalse(cleared.boardDetected)
        assertEquals("", cleared.detectedFen)
        assertFalse(cleared.isEvaluating)
        assertNull(cleared.playerColorWhite)
        assertNull(cleared.evaluation)
        assertNull(cleared.barEvaluation)
        assertEquals("", cleared.liveOpeningLabel)
    }
}

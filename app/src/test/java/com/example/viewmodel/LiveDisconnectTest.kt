package com.example.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDisconnectTest {
    @Test fun pausePreservesBoardButClearsAnalysisAndStatus() {
        val state = LiveArenaUiState(boardDetected = true, detectedFen = "current position", isEvaluating = true,
            playerColorWhite = true, liveOpeningLabel = "old opening", maiaStatusLine = "old error")
        val paused = state.clearedForAnalysisPause()
        assertEquals("current position", paused.detectedFen)
        assertTrue(paused.boardDetected)
        assertTrue(paused.playerColorWhite == true)
        assertFalse(paused.isEvaluating)
        assertNull(paused.evaluation)
        assertNull(paused.barEvaluation)
        assertNull(paused.maiaStatusLine)
        assertEquals("", paused.liveOpeningLabel)
    }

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

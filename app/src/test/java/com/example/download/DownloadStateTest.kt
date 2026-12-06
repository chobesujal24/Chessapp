package com.example.download

import com.example.coach.ModelDownloadState
import com.example.coach.Lfm3ChessCoach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStateTest {
    @Test fun progressIsBoundedAndUnknownLengthIsNotReportedAsComplete() {
        assertEquals(0f, ModelDownloadState("x", downloadedBytes = 50, totalBytes = 0).progressFraction, 0f)
        assertEquals(0.5f, ModelDownloadState("x", downloadedBytes = 50, totalBytes = 100).progressFraction, 0f)
        assertEquals(1f, ModelDownloadState("x", downloadedBytes = 150, totalBytes = 100).progressFraction, 0f)
    }

    @Test fun allCoachPersonasHaveDistinctIllustrations() {
        val personas = Lfm3ChessCoach().personas
        assertEquals(6, personas.size)
        assertEquals(personas.size, personas.map { it.avatarRes }.distinct().size)
        assertTrue(personas.all { it.name.isNotBlank() })
    }
}

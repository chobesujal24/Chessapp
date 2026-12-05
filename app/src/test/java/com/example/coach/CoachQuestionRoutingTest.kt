package com.example.coach

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachQuestionRoutingTest {
    @Test fun hybridUsesInstalledLocalModelFirst() {
        assertTrue(shouldUseLocalForCoachQuestion("hybrid_auto", customApiSelected = false, hasLocalModel = true))
        assertFalse(shouldUseLocalForCoachQuestion("hybrid_auto", customApiSelected = false, hasLocalModel = false))
    }

    @Test fun explicitBackendChoicesAreRespected() {
        assertTrue(shouldUseLocalForCoachQuestion("local_lfm3", customApiSelected = false, hasLocalModel = true))
        assertFalse(shouldUseLocalForCoachQuestion("gemini_cloud", customApiSelected = false, hasLocalModel = true))
        assertFalse(shouldUseLocalForCoachQuestion("hybrid_auto", customApiSelected = true, hasLocalModel = true))
    }
}

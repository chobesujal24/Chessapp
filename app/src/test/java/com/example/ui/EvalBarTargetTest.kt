package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EvalBarTargetTest {
    @Test fun waitingForNewEvaluationKeepsLastCommittedValue() {
        val target = EvalBarTarget()
        assertEquals(0.5f, target.target(false, 0f), 0f)
        assertEquals(0.8f, target.target(true, 0.8f), 0f)
        target.commit(true, 0.8f)
        target.commit(false, 0.1f)
        assertEquals(0.8f, target.target(false, 0.1f), 0f)
        assertEquals(0.2f, target.target(true, 0.2f), 0f)
        target.commit(true, 0.2f)
        assertEquals(0.2f, target.target(false, 0f), 0f)
    }

    @Test fun invalidOrOutOfRangeValuesAreSafe() {
        val target = EvalBarTarget()
        target.commit(true, Float.NaN)
        assertEquals(0.5f, target.target(true, Float.NaN), 0f)
        target.commit(true, 2f)
        assertEquals(0.96f, target.target(false, 0f), 0f)
    }
}

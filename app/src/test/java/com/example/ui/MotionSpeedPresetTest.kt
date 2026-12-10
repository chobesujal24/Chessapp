package com.example.ui

import com.example.ui.theme.MotionSpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionSpeedPresetTest {
    @Test fun pieceAnimationsAreBoundedAndFollowSpeedSetting() {
        val presets = MotionSpeedPreset.entries
        assertEquals(0, MotionSpeedPreset.INSTANT.pieceDurationMs)
        assertTrue(MotionSpeedPreset.SNAPPY.pieceDurationMs < MotionSpeedPreset.SMOOTH.pieceDurationMs)
        assertTrue(MotionSpeedPreset.SMOOTH.pieceDurationMs < MotionSpeedPreset.FLUID.pieceDurationMs)
        assertTrue(presets.all { it.pieceDurationMs in 0..250 })
        assertEquals(MotionSpeedPreset.SMOOTH, MotionSpeedPreset.fromId("unknown"))
    }
}

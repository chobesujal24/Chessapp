package com.example.chess

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchSelectionGuardsTest {
    @Test fun selectedOptionsDoNotResetTheMatch() {
        assertFalse(MatchSelectionGuards.modeChanges(StudioPlayMode.PLAY_BOT, StudioPlayMode.PLAY_BOT))
        assertFalse(MatchSelectionGuards.colorChanges(true, true))
        val clock = BotTimeControl.entries.first()
        assertFalse(MatchSelectionGuards.timeControlChanges(clock, clock))
        assertFalse(MatchSelectionGuards.botChanges("bot", "bot", StudioPlayMode.PLAY_COACH, false))
    }

    @Test fun changedOptionsAndAnalyzeToPlayStillStartNewMatches() {
        assertTrue(MatchSelectionGuards.modeChanges(StudioPlayMode.PLAY_BOT, StudioPlayMode.PLAY_COACH))
        assertTrue(MatchSelectionGuards.colorChanges(true, false))
        assertTrue(MatchSelectionGuards.timeControlChanges(BotTimeControl.entries.first(), BotTimeControl.entries.last()))
        assertTrue(MatchSelectionGuards.botChanges("a", "b", StudioPlayMode.PLAY_BOT, false))
        assertTrue(MatchSelectionGuards.botChanges("a", "a", StudioPlayMode.ANALYZE, false))
        assertTrue(MatchSelectionGuards.botChanges("a", "a", StudioPlayMode.PLAY_BOT, true))
    }
}

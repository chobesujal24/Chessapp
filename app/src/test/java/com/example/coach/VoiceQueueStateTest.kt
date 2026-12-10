package com.example.coach

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQueueStateTest {
    @Test fun focusRemainsWhileEitherBackendHasQueuedSpeech() {
        assertTrue(voiceQueueIsIdle(0, 0))
        assertFalse(voiceQueueIsIdle(1, 0))
        assertFalse(voiceQueueIsIdle(0, 1))
        assertFalse(voiceQueueIsIdle(2, 3))
    }
}

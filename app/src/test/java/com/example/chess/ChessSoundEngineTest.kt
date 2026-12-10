package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class ChessSoundEngineTest {

    @Test
    fun playbackRateAndVolumeAreStableBetweenMoves() {
        for (event in ChessSoundEvent.entries) {
            assertEquals(1f, soundPlaybackRate(event), 0f)
            val volume = soundPlaybackVolume(event)
            assertTrue(volume in 0f..1f)
            repeat(10) { assertEquals(volume, soundPlaybackVolume(event), 0f) }
        }
    }

    @Test
    fun allWoodenPacksSynthesizeValid44100HzWavBuffers() {
        val engine = ChessSoundEngine(context = null)
        try {
            val activePacks = listOf(
                SoundPackPreset.WOOD_CLASSIC,
                SoundPackPreset.TOURNAMENT_CRISP,
                SoundPackPreset.SOFT_STUDIO
            )
            for (pack in activePacks) {
                for (event in ChessSoundEvent.entries) {
                    val samples = engine.synthesize(event, pack)
                    assertTrue("Samples empty for $pack / $event", samples.size >= 2000)

                    val peak = samples.maxOf { abs(it.toInt()) }
                    assertTrue("Peak too quiet ($peak) for $pack / $event", peak > 8000)

                    val wav = engine.buildWavBytes(event, pack)
                    assertEquals(44 + samples.size * 2, wav.size)
                    assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
                    assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
                    val sampleRate = ByteBuffer.wrap(wav, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    assertEquals(44100, sampleRate)
                }
            }
        } finally {
            engine.shutdown()
        }
    }
}

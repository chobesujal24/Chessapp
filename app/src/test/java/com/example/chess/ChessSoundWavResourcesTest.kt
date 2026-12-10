package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Every shipped Chess.com-style sound resource (scripts/generate_move_sounds.py)
 * must parse as 44.1 kHz mono 16-bit PCM, be audible, and cover the full
 * pack x event matrix so `ChessSoundEngine` never falls back to synthesis for
 * an audible pack.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ChessSoundWavResourcesTest {

    private val context = RuntimeEnvironment.getApplication()

    private val audiblePacks = listOf(
        SoundPackPreset.WOOD_CLASSIC,
        SoundPackPreset.TOURNAMENT_CRISP,
        SoundPackPreset.SOFT_STUDIO
    )

    @Test
    fun everyAudiblePackEventHasAShippedWavResource() {
        for (pack in audiblePacks) {
            for (event in ChessSoundEvent.entries) {
                val name = "${pack.id}_${event.name.lowercase()}"
                val resId = context.resources.getIdentifier(name, "raw", context.packageName)
                assertTrue("missing res/raw/$name.wav", resId != 0)
            }
        }
    }

    @Test
    fun shippedWavsAre44100HzMono16BitAndAudible() {
        for (pack in audiblePacks) {
            for (event in ChessSoundEvent.entries) {
                val name = "${pack.id}_${event.name.lowercase()}"
                val resId = context.resources.getIdentifier(name, "raw", context.packageName)
                assertTrue(resId != 0)
                val bytes = context.resources.openRawResource(resId).use { it.readBytes() }

                assertTrue("$name: truncated (${bytes.size}B)", bytes.size > 64)
                assertEquals("$name: RIFF magic", "RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
                assertEquals("$name: WAVE magic", "WAVE", String(bytes, 8, 4, Charsets.US_ASCII))

                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                // Standard PCM WAV header: channels@22, sampleRate@24, bits@34.
                val channels = bb.getShort(22).toInt()
                val sampleRate = bb.getInt(24)
                val bitsPerSample = bb.getShort(34).toInt()
                assertEquals("$name: mono", 1, channels)
                assertEquals("$name: 44100 Hz", 44100, sampleRate)
                assertEquals("$name: 16-bit", 16, bitsPerSample)

                val decoded = decodeChessPcmWav(bytes)
                assertTrue("$name: fallback decoder rejected the shipped sound", decoded != null && decoded.isNotEmpty())
                val dataSize = bytes.size - 44
                assertEquals("$name: first-hit audio differs from the shipped sound", bb.getShort(44), decoded!![0])
                assertEquals("$name: last-hit audio differs from the shipped sound", bb.getShort(bytes.size - 2), decoded.last())
                val frames = dataSize / 2
                val durationMs = frames * 1000L / sampleRate
                assertTrue("$name: too short (${durationMs}ms)", durationMs >= 30)
                assertTrue("$name: too long (${durationMs}ms)", durationMs <= 600)

                var peak = 0
                var i = 44
                while (i + 1 < bytes.size) {
                    val s = bb.getShort(i).toInt()
                    val a = abs(s)
                    if (a > peak) peak = a
                    i += 2
                }
                assertTrue("$name: silent (peak=$peak)", peak > 8000)
            }
        }
    }

    @Test
    fun fallbackDecoderRejectsInvalidOrTruncatedData() {
        assertTrue(decodeChessPcmWav(byteArrayOf()) == null)
        val id = context.resources.getIdentifier("wood_classic_move", "raw", context.packageName)
        val bytes = context.resources.openRawResource(id).use { it.readBytes() }
        assertTrue(decodeChessPcmWav(bytes.copyOf(bytes.size - 1)) == null)
        assertTrue(decodeChessPcmWav(bytes, expectedSampleRate = 48000) == null)
    }

    @Test
    fun silentPackShipsNoResources() {
        for (event in ChessSoundEvent.entries) {
            val name = "${SoundPackPreset.SILENT.id}_${event.name.lowercase()}"
            val resId = context.resources.getIdentifier(name, "raw", context.packageName)
            assertEquals("$name must not exist for the silent pack", 0, resId)
        }
    }
}

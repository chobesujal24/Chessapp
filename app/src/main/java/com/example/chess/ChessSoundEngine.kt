package com.example.chess

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

enum class SoundPackPreset(val id: String, val displayName: String) {
    // Lichess sound sets by Enigmahack, AGPLv3+ (lila COPYING.md "Exceptions (free)").
    // The `castle` cue reuses each set's Move sample — the source sets ship no Castles file.
    LICHESS_SFX("sfx", "Lichess SFX"),
    LICHESS_NES("nes", "Lichess 8-Bit"),
    LICHESS_PIANO("piano", "Lichess Piano"),
    LICHESS_FUTURISTIC("futuristic", "Lichess Sci-Fi"),
    // Kenney CC0 renders (scripts/generate_move_sounds.py).
    WOOD_CLASSIC("wood_classic", "Wood Classic"),
    TOURNAMENT_CRISP("tournament_crisp", "Tournament Crisp"),
    SOFT_STUDIO("soft_studio", "Soft Studio"),
    SILENT("silent", "Silent");

    companion object {
        fun fromId(id: String): SoundPackPreset = entries.firstOrNull { it.id == id } ?: LICHESS_SFX
    }
}

enum class ChessSoundEvent {
    MOVE,
    CAPTURE,
    CASTLE,
    CHECK,
    PROMOTION,
    GAME_END,
    BRILLIANT,
    ILLEGAL
}

/**
 * Plays shipped 44.1 kHz recorded chess cues through low-latency SoundPool.
 * Physical-model synthesis remains a fallback if a resource is unavailable.
 * Shipped samples play at a fixed rate so their pitch does not vary between moves.
 */
class ChessSoundEngine(private val context: Context? = null) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sampleRate = 44100
    private val pcmCache = ConcurrentHashMap<Pair<ChessSoundEvent, SoundPackPreset>, ShortArray>()
    private val soundIdMap = ConcurrentHashMap<Pair<ChessSoundEvent, SoundPackPreset>, Int>()
    private val loadedSoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val preloadedPacks = ConcurrentHashMap.newKeySet<SoundPackPreset>()

    @Volatile
    private var isShutdown = false

    @Volatile
    private var soundPool: SoundPool? = null

    init {
        if (context != null) {
            initSoundPool()
            preloadPack(SoundPackPreset.WOOD_CLASSIC.id)
        }
    }

    private fun initSoundPool() {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedSoundIds.add(sampleId)
                }
            }
            soundPool = pool
        }
    }

    fun preloadPack(packId: String) {
        if (isShutdown || context == null) return
        val pack = SoundPackPreset.fromId(packId)
        if (pack == SoundPackPreset.SILENT || !preloadedPacks.add(pack)) return
        scope.launch {
            ChessSoundEvent.entries.forEach { event ->
                if (isShutdown) return@launch
                ensureSoundPoolLoaded(event, pack)
            }
        }
    }

    fun play(event: ChessSoundEvent, packId: String) {
        if (isShutdown) return
        val pack = SoundPackPreset.fromId(packId)
        if (pack == SoundPackPreset.SILENT) return

        // Fast-path zero-latency SoundPool playback on caller thread
        val pool = soundPool
        val existingId = soundIdMap[event to pack]
        if (pool != null && existingId != null && loadedSoundIds.contains(existingId)) {
            val rate = soundPlaybackRate(event)
            val vol = soundPlaybackVolume(event)
            pool.play(existingId, vol, vol, 1, 0, rate)
            return
        }

        // First-hit fallback: ensure WAV is loaded into SoundPool for all future hits,
        // and immediately play the same 44.1kHz wooden PCM buffer via AudioTrack so it is never silent.
        scope.launch {
            runCatching {
                preloadPack(pack.id)
                val samples = pcmCache.getOrPut(event to pack) {
                    loadShippedSamples(event, pack) ?: synthesize(event, pack)
                }
                ensureSoundPoolLoaded(event, pack)
                playPcmFallback(samples, soundPlaybackVolume(event))
            }
        }
    }

    fun shutdown() {
        isShutdown = true
        scope.cancel()
        runCatching { soundPool?.release() }
        soundPool = null
        soundIdMap.clear()
        loadedSoundIds.clear()
        preloadedPacks.clear()
        pcmCache.clear()
    }

    @Synchronized
    private fun ensureSoundPoolLoaded(event: ChessSoundEvent, pack: SoundPackPreset) {
        val ctx = context ?: return
        val pool = soundPool ?: return
        val key = event to pack
        if (soundIdMap.containsKey(key)) return

        // Shipped recorded sounds win over the on-device physical-model synthesis:
        // real Lichess sets (Ogg Vorbis, Enigmahack AGPLv3+) and the Kenney-derived
        // WAV packs (scripts/generate_move_sounds.py). The synthesized file below
        // stays as the fallback for packs/events without a pre-rendered resource.
        val resourceName = "${pack.id}_${event.name.lowercase()}"
        val resId = ctx.resources.getIdentifier(resourceName, "raw", ctx.packageName)
        if (resId != 0) {
            runCatching {
                ctx.resources.openRawResourceFd(resId)?.use { afd ->
                    val sid = pool.load(afd, 1)
                    if (sid > 0) {
                        soundIdMap[key] = sid
                    }
                }
            }
        }
        if (soundIdMap.containsKey(key)) return

        runCatching {
            val dir = File(ctx.cacheDir, AUDIO_CACHE_DIR).apply { mkdirs() }
            val wavFile = File(dir, "$resourceName.wav")
            if (!wavFile.exists() || wavFile.length() < 128L) {
                val wavBytes = buildWavBytes(event, pack)
                wavFile.writeBytes(wavBytes)
            }
            val sid = pool.load(wavFile.absolutePath, 1)
            if (sid > 0) {
                soundIdMap[key] = sid
            }
        }
    }

    private fun loadShippedSamples(event: ChessSoundEvent, pack: SoundPackPreset): ShortArray? {
        val ctx = context ?: return null
        val name = "${pack.id}_${event.name.lowercase()}"
        val id = ctx.resources.getIdentifier(name, "raw", ctx.packageName)
        if (id == 0) return null
        return runCatching {
            ctx.resources.openRawResource(id).use {
                val bytes = it.readBytes()
                // Only the Kenney packs are PCM WAV; the Lichess Ogg sets decode here
                // only via SoundPool, and this PCM path falls back to synthesis.
                if (bytes.size < 12 || bytes.copyOfRange(0, 4).decodeToString() != "RIFF") return@runCatching null
                decodeChessPcmWav(bytes, sampleRate)
            }
        }.getOrNull()
    }

    internal fun buildWavBytes(event: ChessSoundEvent, pack: SoundPackPreset): ByteArray {
        val samples = pcmCache.getOrPut(event to pack) { synthesize(event, pack) }
        return encodeMonoPcm16Wav(samples, sampleRate)
    }

    internal fun synthesize(event: ChessSoundEvent, pack: SoundPackPreset): ShortArray {
        val tuning = WoodAcousticProfile.forPack(pack)
        val raw = when (event) {
            ChessSoundEvent.MOVE -> renderStauntonPlacement(
                durationMs = 76,
                profile = tuning,
                impactForce = 0.94,
                brightnessShift = 1.0,
                seed = 101
            )
            ChessSoundEvent.CAPTURE -> renderCaptureImpact(tuning)
            ChessSoundEvent.CASTLE -> renderCastleCadence(tuning)
            ChessSoundEvent.CHECK -> renderWoodenCheckCue(tuning)
            ChessSoundEvent.PROMOTION -> renderPromotionCue(tuning)
            ChessSoundEvent.GAME_END -> renderRosewoodMarimbaCue(tuning)
            ChessSoundEvent.BRILLIANT -> renderRosewoodMarimbaCue(tuning)
            ChessSoundEvent.ILLEGAL -> renderDampedFeltThud(tuning)
        }
        return normalizeAndConvert(raw, targetPeak = tuning.masterGain)
    }

    /**
     * Physically models a weighted Staunton boxwood chess piece landing on a solid wooden board:
     *  - Layer 1: Ultra-short dual-bandpass hardwood contact click (1.8kHz–3.4kHz, 3.5ms decay)
     *  - Layer 2: Hollow board cabinet pitch-dropping thud (155Hz -> 96Hz, damped within 26ms)
     *  - Layer 3: Inharmonic wood-panel modal knock resonances (420Hz / 860Hz / 1380Hz)
     *  - Layer 4: Felt base low-frequency air/cushion impulse (<220Hz)
     */
    private fun renderStauntonPlacement(
        durationMs: Int,
        profile: WoodAcousticProfile,
        impactForce: Double,
        brightnessShift: Double,
        seed: Int
    ): DoubleArray {
        val totalSamples = (sampleRate * durationMs) / 1000
        val out = DoubleArray(totalSamples)
        val rng = Random(seed)

        val clickBp1 = BiquadBandpass(sampleRate, profile.clickFreqHz * brightnessShift, q = 2.6)
        val clickBp2 = BiquadBandpass(sampleRate, profile.clickOverFreqHz * brightnessShift, q = 3.2)
        val bodyBp = BiquadBandpass(sampleRate, profile.bodyMidHz * brightnessShift, q = 3.8)
        val woodBp = BiquadBandpass(sampleRate, profile.bodyHighHz * brightnessShift, q = 4.6)
        val feltLp = BiquadLowpass(sampleRate, profile.cavityStartHz * 1.45, q = 0.85)

        var cavityPhase = 0.0
        var subPhase = 0.0

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate

            // 1. Short excitation impulse + micro-burst of filtered hardwood contact noise
            val clickEnv = exp(-t * profile.clickDecayRate)
            val noise = rng.nextDouble(-1.0, 1.0)
            val impulse = if (i < 14) sin(PI * i / 14.0) * 1.8 else 0.0
            val exciter = (noise * clickEnv) + impulse

            val woodClick = (clickBp1.process(exciter) * 0.72 + clickBp2.process(exciter) * 0.42) * profile.clickMix
            val woodResonance = (
                bodyBp.process(exciter * exp(-t * 42.0)) * 0.65 +
                    woodBp.process(exciter * exp(-t * 78.0)) * 0.40
                ) * profile.bodyMix

            // 2. Damped hollow board tabletop thud with realistic downward pitch sag on impact
            val cavityFreq = profile.cavityEndHz + (profile.cavityStartHz - profile.cavityEndHz) * exp(-t * 145.0)
            cavityPhase += 2.0 * PI * cavityFreq / sampleRate
            subPhase += 2.0 * PI * (cavityFreq * 0.56) / sampleRate

            val attack = (t / 0.0009).coerceAtMost(1.0)
            val cavityEnv = attack * exp(-t * profile.cavityDecayRate)
            val cavityThud = (sin(cavityPhase) * 0.74 + sin(subPhase) * 0.26) * cavityEnv * profile.cavityMix

            // 3. Soft felt base air cushion
            val feltEnv = exp(-t * 115.0)
            val feltThump = feltLp.process((noise * 0.5 + impulse * 0.8) * feltEnv) * profile.feltMix

            // Soft analog saturation for natural woody warmth
            val rawSample = (woodClick + woodResonance + cavityThud + feltThump) * impactForce
            // Smooth end-of-buffer micro fade-out to prevent any DC click
            val tailFade = if (i > totalSamples - 120) {
                (totalSamples - i).toDouble() / 120.0
            } else {
                1.0
            }
            out[i] = tanh(rawSample * 1.15) * tailFade
        }
        return out
    }

    /**
     * Capture: Two distinct staggered wooden collisions:
     *  - 0ms: Brisk sharper hardwood knock as the captured piece is displaced
     *  - +22ms: Heavier, authoritative weighted Staunton settling thock
     */
    private fun renderCaptureImpact(profile: WoodAcousticProfile): DoubleArray {
        val totalMs = 115
        val totalSamples = (sampleRate * totalMs) / 1000
        val mix = DoubleArray(totalSamples)

        val sweepKnock = renderStauntonPlacement(
            durationMs = 54,
            profile = profile.copy(
                clickMix = profile.clickMix * 1.45,
                cavityMix = profile.cavityMix * 0.55,
                cavityDecayRate = profile.cavityDecayRate * 1.35
            ),
            impactForce = 0.88,
            brightnessShift = 1.30,
            seed = 202
        )
        val mainSettle = renderStauntonPlacement(
            durationMs = 82,
            profile = profile.copy(
                cavityMix = profile.cavityMix * 1.18,
                clickMix = profile.clickMix * 1.12
            ),
            impactForce = 1.08,
            brightnessShift = 0.96,
            seed = 203
        )

        val offset = (sampleRate * 0.022).toInt()
        mixInto(mix, sweepKnock, startOffset = 0, gain = 0.92)
        mixInto(mix, mainSettle, startOffset = offset, gain = 1.0)
        return mix
    }

    /**
     * Castle: Natural two-piece hand placement cadence (King at 0ms, Rook at +116ms).
     */
    private fun renderCastleCadence(profile: WoodAcousticProfile): DoubleArray {
        val totalSamples = (sampleRate * 210) / 1000
        val mix = DoubleArray(totalSamples)

        val kingPlace = renderStauntonPlacement(
            durationMs = 76,
            profile = profile,
            impactForce = 0.96,
            brightnessShift = 0.95,
            seed = 301
        )
        val rookPlace = renderStauntonPlacement(
            durationMs = 76,
            profile = profile,
            impactForce = 0.92,
            brightnessShift = 1.12,
            seed = 302
        )
        mixInto(mix, kingPlace, startOffset = 0, gain = 1.0)
        mixInto(mix, rookPlace, startOffset = (sampleRate * 0.116).toInt(), gain = 0.95)
        return mix
    }

    /**
     * Check: Real wooden placement at 0ms + crisp dry rosewood rim double-tap (+34ms)
     * that signals tactical urgency without sounding like an arcade sine beep.
     */
    private fun renderWoodenCheckCue(profile: WoodAcousticProfile): DoubleArray {
        val totalSamples = (sampleRate * 145) / 1000
        val mix = DoubleArray(totalSamples)

        val placement = renderStauntonPlacement(
            durationMs = 72,
            profile = profile,
            impactForce = 0.96,
            brightnessShift = 1.06,
            seed = 401
        )
        val rimTap = renderStauntonPlacement(
            durationMs = 64,
            profile = profile.copy(
                clickMix = profile.clickMix * 1.55,
                bodyMix = profile.bodyMix * 1.35,
                cavityMix = profile.cavityMix * 0.35,
                cavityDecayRate = profile.cavityDecayRate * 1.4
            ),
            impactForce = 0.84,
            brightnessShift = 1.48,
            seed = 402
        )

        mixInto(mix, placement, startOffset = 0, gain = 1.0)
        mixInto(mix, rimTap, startOffset = (sampleRate * 0.036).toInt(), gain = 0.82)
        return mix
    }

    /**
     * Brilliant / Puzzle Solved: Refined organic rosewood marimba two-note interval (D5 -> A5)
     * with soft mallet transient and natural wooden bar overtone decay (4th harmonic + body).
     */
    private fun renderRosewoodMarimbaCue(profile: WoodAcousticProfile): DoubleArray {
        val totalSamples = (sampleRate * 270) / 1000
        val mix = DoubleArray(totalSamples)

        val note1 = renderMarimbaBar(freqHz = 587.33, durationMs = 155, seed = 501)
        val note2 = renderMarimbaBar(freqHz = 880.00, durationMs = 185, seed = 502)
        val subtleMove = renderStauntonPlacement(
            durationMs = 58,
            profile = profile,
            impactForce = 0.55,
            brightnessShift = 1.0,
            seed = 503
        )

        mixInto(mix, subtleMove, startOffset = 0, gain = 0.65)
        mixInto(mix, note1, startOffset = (sampleRate * 0.010).toInt(), gain = 0.72)
        mixInto(mix, note2, startOffset = (sampleRate * 0.082).toInt(), gain = 0.78)
        return mix
    }

    private fun renderPromotionCue(profile: WoodAcousticProfile): DoubleArray {
        val mix = DoubleArray(sampleRate * 180 / 1000)
        mixInto(mix, renderStauntonPlacement(76, profile, 0.85, 1.1, 510), 0, 0.85)
        mixInto(mix, renderMarimbaBar(784.0, 140, 511), sampleRate * 30 / 1000, 0.48)
        return mix
    }

    private fun renderMarimbaBar(freqHz: Double, durationMs: Int, seed: Int): DoubleArray {
        val count = (sampleRate * durationMs) / 1000
        val out = DoubleArray(count)
        val rng = Random(seed)
        val malletBp = BiquadBandpass(sampleRate, freqHz * 2.4, q = 2.4)

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val attack = (t / 0.0025).coerceAtMost(1.0)
            // Classic rosewood marimba bar tuning: fundamental + tuned 4th harmonic (2 octaves)
            val fund = sin(2.0 * PI * freqHz * t) * exp(-t * 17.5)
            val overtone = sin(2.0 * PI * (freqHz * 4.0) * t) * exp(-t * 68.0) * 0.16
            val mallet = malletBp.process(rng.nextDouble(-1.0, 1.0) * exp(-t * 320.0)) * 0.28
            val tailFade = if (i > count - 200) (count - i).toDouble() / 200.0 else 1.0
            out[i] = tanh((fund + overtone + mallet) * attack) * tailFade
        }
        return out
    }

    /**
     * Illegal / wrong puzzle move: Soft double-damped muted felt palm thud (low, unobtrusive).
     */
    private fun renderDampedFeltThud(profile: WoodAcousticProfile): DoubleArray {
        val totalSamples = (sampleRate * 145) / 1000
        val mix = DoubleArray(totalSamples)

        val mutedProfile = profile.copy(
            clickMix = 0.12,
            bodyMix = 0.25,
            cavityStartHz = 128.0,
            cavityEndHz = 78.0,
            cavityDecayRate = 115.0,
            feltMix = 0.72
        )
        val thud1 = renderStauntonPlacement(52, mutedProfile, impactForce = 0.75, brightnessShift = 0.65, seed = 601)
        val thud2 = renderStauntonPlacement(58, mutedProfile, impactForce = 0.60, brightnessShift = 0.58, seed = 602)

        mixInto(mix, thud1, startOffset = 0, gain = 0.90)
        mixInto(mix, thud2, startOffset = (sampleRate * 0.056).toInt(), gain = 0.80)
        return mix
    }

    private fun mixInto(dest: DoubleArray, src: DoubleArray, startOffset: Int, gain: Double) {
        val maxLen = minOf(src.size, dest.size - startOffset)
        if (maxLen <= 0) return
        for (i in 0 until maxLen) {
            dest[startOffset + i] += src[i] * gain
        }
    }

    private fun normalizeAndConvert(samples: DoubleArray, targetPeak: Double): ShortArray {
        var maxAbs = 0.0001
        for (s in samples) {
            val a = kotlin.math.abs(s)
            if (a > maxAbs) maxAbs = a
        }
        val scale = (targetPeak / maxAbs).coerceAtMost(2.4)
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val clamped = (samples[i] * scale).coerceIn(-0.96, 0.96)
            out[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private suspend fun playPcmFallback(samples: ShortArray, volume: Float) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(samples.size * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.setVolume(volume)
            track.write(samples, 0, samples.size)
            track.play()
            val sleepMs = ((samples.size.toLong() * 1000L) / sampleRate) + 35L
            delay(sleepMs)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private data class WoodAcousticProfile(
        val clickFreqHz: Double,
        val clickOverFreqHz: Double,
        val clickDecayRate: Double,
        val clickMix: Double,
        val bodyMidHz: Double,
        val bodyHighHz: Double,
        val bodyMix: Double,
        val cavityStartHz: Double,
        val cavityEndHz: Double,
        val cavityDecayRate: Double,
        val cavityMix: Double,
        val feltMix: Double,
        val masterGain: Double
    ) {
        companion object {
            fun forPack(pack: SoundPackPreset): WoodAcousticProfile = when (pack) {
                SoundPackPreset.WOOD_CLASSIC -> WoodAcousticProfile(
                    clickFreqHz = 1920.0,
                    clickOverFreqHz = 3280.0,
                    clickDecayRate = 430.0,
                    clickMix = 0.62,
                    bodyMidHz = 445.0,
                    bodyHighHz = 890.0,
                    bodyMix = 0.56,
                    cavityStartHz = 164.0,
                    cavityEndHz = 96.0,
                    cavityDecayRate = 92.0,
                    cavityMix = 0.78,
                    feltMix = 0.36,
                    masterGain = 0.84
                )
                SoundPackPreset.TOURNAMENT_CRISP -> WoodAcousticProfile(
                    clickFreqHz = 2480.0,
                    clickOverFreqHz = 4150.0,
                    clickDecayRate = 520.0,
                    clickMix = 0.82,
                    bodyMidHz = 560.0,
                    bodyHighHz = 1140.0,
                    bodyMix = 0.66,
                    cavityStartHz = 186.0,
                    cavityEndHz = 114.0,
                    cavityDecayRate = 112.0,
                    cavityMix = 0.68,
                    feltMix = 0.24,
                    masterGain = 0.88
                )
                SoundPackPreset.SOFT_STUDIO -> WoodAcousticProfile(
                    clickFreqHz = 1420.0,
                    clickOverFreqHz = 2380.0,
                    clickDecayRate = 360.0,
                    clickMix = 0.42,
                    bodyMidHz = 350.0,
                    bodyHighHz = 690.0,
                    bodyMix = 0.48,
                    cavityStartHz = 138.0,
                    cavityEndHz = 84.0,
                    cavityDecayRate = 88.0,
                    cavityMix = 0.82,
                    feltMix = 0.52,
                    masterGain = 0.70
                )
                SoundPackPreset.LICHESS_SFX, SoundPackPreset.LICHESS_NES,
                SoundPackPreset.LICHESS_PIANO, SoundPackPreset.LICHESS_FUTURISTIC ->
                    forPack(SoundPackPreset.WOOD_CLASSIC)
                SoundPackPreset.SILENT -> forPack(SoundPackPreset.WOOD_CLASSIC)
            }
        }
    }

    private class BiquadBandpass(sampleRate: Int, centerFreqHz: Double, q: Double) {
        private val b0: Double
        private val b1: Double
        private val b2: Double
        private val a1: Double
        private val a2: Double
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        init {
            val safeFreq = centerFreqHz.coerceIn(40.0, sampleRate * 0.44)
            val w0 = 2.0 * PI * safeFreq / sampleRate
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.4))
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            b0 = alpha / a0
            b1 = 0.0
            b2 = -alpha / a0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    private class BiquadLowpass(sampleRate: Int, cutoffFreqHz: Double, q: Double) {
        private val b0: Double
        private val b1: Double
        private val b2: Double
        private val a1: Double
        private val a2: Double
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        init {
            val safeFreq = cutoffFreqHz.coerceIn(30.0, sampleRate * 0.44)
            val w0 = 2.0 * PI * safeFreq / sampleRate
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.4))
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            b0 = ((1.0 - cosW0) * 0.5) / a0
            b1 = (1.0 - cosW0) / a0
            b2 = ((1.0 - cosW0) * 0.5) / a0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    companion object {
        private const val AUDIO_CACHE_DIR = "acas_wood_audio_v3"

        internal fun encodeMonoPcm16Wav(samples: ShortArray, sampleRate: Int): ByteArray {
            val dataSize = samples.size * 2
            val totalSize = 36 + dataSize
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(totalSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM chunk size
            header.putShort(1) // AudioFormat = PCM
            header.putShort(1) // NumChannels = Mono
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2) // ByteRate
            header.putShort(2) // BlockAlign
            header.putShort(16) // BitsPerSample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)

            val out = ByteArrayOutputStream(44 + dataSize)
            out.write(header.array())
            val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                pcmBuf.putShort(s)
            }
            out.write(pcmBuf.array())
            return out.toByteArray()
        }
    }
}

/** Fixed playback keeps the same sound on the first and subsequent moves. */
internal fun soundPlaybackRate(@Suppress("UNUSED_PARAMETER") event: ChessSoundEvent): Float = 1f

internal fun soundPlaybackVolume(event: ChessSoundEvent): Float = when (event) {
    ChessSoundEvent.CAPTURE -> 0.98f
    ChessSoundEvent.ILLEGAL -> 0.84f
    else -> 0.95f
}

package com.example.coach

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Offline Sherpa synthesis and playback. A voice is a complete upstream tar.bz2 pack. */
internal class EmbeddedNeuralVoice(private val context: Context) {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "neural-voice").apply { isDaemon = true } }
    private val generation = AtomicLong()
    @Volatile private var player: AudioTrack? = null
    private var engine: OfflineTts? = null // worker only
    private var engineKey = ""

    fun speak(pack: String, text: String, rate: Float, flush: Boolean, onResult: (Boolean) -> Unit) {
        if (flush) stop()
        val id = generation.get()
        worker.execute {
            if (id != generation.get()) return@execute
            try {
                val archive = File(pack)
                require(archive.isFile && archive.name.endsWith(".tar.bz2", true)) { "A complete Sherpa voice pack is required" }
                val key = "${archive.absolutePath}|${archive.length()}|${archive.lastModified()}"
                if (key != engineKey) {
                    engine?.free(); engine = null; engineKey = ""
                    val root = unpack(archive)
                    val tokens = root.resolve("tokens.txt")
                    val data = root.resolve("espeak-ng-data")
                    val model = root.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".onnx") && !it.name.contains("vocoder") }
                    require(tokens.isFile && data.isDirectory && model != null) { "Voice pack is missing model, tokens or phonemizer data" }
                    val voices = root.resolve("voices.bin")
                    val config = if (voices.isFile) {
                        OfflineTtsModelConfig(kokoro = OfflineTtsKokoroModelConfig(model = model.absolutePath,
                            voices = voices.absolutePath, tokens = tokens.absolutePath, dataDir = data.absolutePath), numThreads = 2)
                    } else {
                        OfflineTtsModelConfig(vits = OfflineTtsVitsModelConfig(model = model.absolutePath,
                            tokens = tokens.absolutePath, dataDir = data.absolutePath), numThreads = 2)
                    }
                    engine = OfflineTts(config = OfflineTtsConfig(model = config))
                    engineKey = key
                }
                if (id != generation.get()) return@execute
                val audio = engine!!.generateWithCallback(text.take(1500), 0, rate.coerceIn(0.65f, 1.8f)) {
                    if (id == generation.get()) 1 else 0
                }
                if (id != generation.get()) return@execute
                require(audio.samples.isNotEmpty() && audio.sampleRate > 0) { "Voice generated no audio" }
                val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(audio.sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                val min = AudioTrack.getMinBufferSize(audio.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
                check(min > 0) { "Audio playback is not available" }
                val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(format).setBufferSizeInBytes(min.coerceAtLeast(8192)).setTransferMode(AudioTrack.MODE_STREAM).build()
                player = track
                try {
                    if (id != generation.get()) return@execute
                    track.play()
                    var offset = 0
                    while (offset < audio.samples.size && id == generation.get()) {
                        val written = track.write(audio.samples, offset, audio.samples.size - offset, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                    // Streaming writes finish before the last frames have played; drain the buffer.
                    val drainDeadline = System.nanoTime() + (offset.toLong() * 1_000_000_000L / audio.sampleRate) + 3_000_000_000L
                    while (id == generation.get() && track.playbackHeadPosition.toLong() < offset.toLong() && System.nanoTime() < drainDeadline) Thread.sleep(20)
                } finally { player = null; runCatching { track.stop() }; track.release() }
                if (id == generation.get()) onResult(true)
            } catch (_: Exception) {
                if (id == generation.get()) onResult(false)
            } catch (_: LinkageError) {
                if (id == generation.get()) onResult(false)
            }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        runCatching { player?.pause(); player?.flush() }
    }

    fun close() {
        stop()
        worker.execute { engine?.free(); engine = null; engineKey = "" }
        worker.shutdown()
    }

    private fun unpack(archive: File): File {
        val parent = File(context.cacheDir, "neural-voice")
        val destination = File(parent, "pack")
        val marker = File(destination, ".complete")
        val key = "${archive.absolutePath}|${archive.length()}|${archive.lastModified()}"
        if (marker.isFile && marker.readText() == key) return findRoot(destination)
        val staging = File(parent, "staging")
        staging.deleteRecursively(); staging.mkdirs()
        try {
            var total = 0L
            var entries = 0
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    require(++entries <= 20_000 && !entry.isSymbolicLink && !entry.isLink) { "Invalid voice archive" }
                    total += entry.size
                    require(total <= 1_500_000_000L) { "Voice archive is too large" }
                    val target = File(staging, entry.name).canonicalFile
                    require(target.path.startsWith(staging.canonicalPath + File.separator)) { "Invalid voice archive path" }
                    if (entry.isDirectory) target.mkdirs()
                    else if (entry.isFile) {
                        target.parentFile?.mkdirs()
                        target.outputStream().buffered().use { tar.copyTo(it) }
                    }
                }
            }
            findRoot(staging) // Validate before replacing the prior pack.
            File(staging, ".complete").writeText(key)
            destination.deleteRecursively()
            check(staging.renameTo(destination)) { "Could not install voice pack" }
            return findRoot(destination)
        } finally { staging.deleteRecursively() }
    }

    private fun findRoot(dir: File): File = dir.walkTopDown().maxDepth(3)
        .firstOrNull { it.isDirectory && File(it, "tokens.txt").isFile && File(it, "espeak-ng-data").isDirectory }
        ?: throw IllegalArgumentException("Voice archive is missing required resources")
}

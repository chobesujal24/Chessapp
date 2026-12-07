package com.example.coach

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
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

    fun speak(pack: String, text: String, rate: Float, speakerId: Int, flush: Boolean,
              onStatus: (String) -> Unit, onResult: (String?) -> Unit) {
        if (flush) stop()
        val id = generation.get()
        worker.execute {
            if (id != generation.get()) return@execute
            try {
                onStatus("Preparing neural voice…")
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
                    check(engine!!.sampleRate() > 0 && engine!!.numSpeakers() > 0) { "Voice model failed to initialize" }
                    engineKey = key
                }
                if (id != generation.get()) return@execute
                onStatus("Generating neural speech…")
                val speaker = speakerId.coerceIn(0, (engine!!.numSpeakers() - 1).coerceAtLeast(0))
                val audio = engine!!.generateWithCallback(text.take(1500), speaker, rate.coerceIn(0.65f, 1.8f)) {
                    if (id == generation.get()) 1 else 0
                }
                if (id != generation.get()) return@execute
                require(audio.samples.isNotEmpty() && audio.sampleRate > 0 &&
                    audio.samples.any { it.isFinite() && kotlin.math.abs(it) > 0.00001f }) { "Voice generated silence" }
                val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                val min = AudioTrack.getMinBufferSize(audio.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(min > 0) { "Audio playback is not available" }
                val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(format).setBufferSizeInBytes(min.coerceAtLeast(8192)).setTransferMode(AudioTrack.MODE_STREAM).build()
                player = track
                try {
                    if (id != generation.get()) return@execute
                    check(track.state == AudioTrack.STATE_INITIALIZED) { "Audio output could not be initialized" }
                    val pcm = ShortArray(audio.samples.size) { i ->
                        (audio.samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    }
                    onStatus("Playing neural voice · check media volume")
                    track.play()
                    var offset = 0
                    while (offset < pcm.size && id == generation.get()) {
                        val written = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                        check(written > 0) { "Audio playback failed ($written)" }
                        offset += written
                    }
                    // Streaming writes finish before the last frames have played; drain the buffer.
                    val drainDeadline = System.nanoTime() + (offset.toLong() * 1_000_000_000L / audio.sampleRate) + 3_000_000_000L
                    while (id == generation.get() && track.playbackHeadPosition.toLong() < offset.toLong() && System.nanoTime() < drainDeadline) Thread.sleep(20)
                } finally { player = null; runCatching { track.stop() }; track.release() }
                if (id == generation.get()) onResult(null)
            } catch (e: Exception) {
                if (id == generation.get()) onResult(e.message ?: "Neural voice failed")
            } catch (e: LinkageError) {
                if (id == generation.get()) onResult("Neural runtime unavailable on this device")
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
        if (marker.isFile && marker.length() <= 4096L && marker.readText() == key) return findRoot(destination)
        val staging = File(parent, "staging")
        staging.deleteRecursively(); staging.mkdirs()
        try {
            extractTarBz2Safely(archive, staging)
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

    companion object {
        internal const val MAX_ARCHIVE_ENTRIES = 20_000
        internal const val MAX_ARCHIVE_BYTES = 1_500_000_000L

        /**
         * Extracts a `.tar.bz2` archive into [staging] with canonical path containment (Tar Slip
         * protection), symlink/hardlink/special-entry rejection, root `"."` entry tolerance,
         * and overflow-safe counting of actual streamed bytes (never trusting TAR header size alone).
         */
        internal fun extractTarBz2Safely(
            archive: File,
            staging: File,
            maxEntries: Int = MAX_ARCHIVE_ENTRIES,
            maxBytes: Long = MAX_ARCHIVE_BYTES
        ): Long {
            val stagingCanonical = staging.canonicalFile
            val stagingPrefix = stagingCanonical.path + File.separator
            var totalWritten = 0L
            var entries = 0
            val buffer = ByteArray(64 * 1024)
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    require(++entries <= maxEntries) { "Voice archive has too many entries" }
                    require(!entry.isSymbolicLink && !entry.isLink && (entry.isDirectory || entry.isFile)) {
                        "Invalid voice archive entry type"
                    }
                    val declared = entry.size
                    require(declared in 0L..maxBytes) { "Voice archive is too large" }
                    require(declared <= maxBytes - totalWritten) { "Voice archive is too large" }

                    val target = File(stagingCanonical, entry.name).canonicalFile
                    if (target == stagingCanonical) {
                        // Allow benign top-level "." / "./" directory entries created by `tar -cjf out.tar.bz2 .`.
                        require(entry.isDirectory) { "Invalid voice archive path" }
                        continue
                    }
                    require(target.path.startsWith(stagingPrefix)) { "Invalid voice archive path" }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().buffered().use { out ->
                            while (true) {
                                val read = tar.read(buffer)
                                if (read < 0) break
                                if (read.toLong() > maxBytes - totalWritten) {
                                    throw IllegalArgumentException("Voice archive is too large")
                                }
                                out.write(buffer, 0, read)
                                totalWritten += read
                            }
                        }
                    }
                }
            }
            return totalWritten
        }
    }
}

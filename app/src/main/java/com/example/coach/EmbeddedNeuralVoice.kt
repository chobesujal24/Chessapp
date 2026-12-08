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
import kotlin.math.abs

/**
 * Offline Sherpa-ONNX neural speech synthesis and streaming PCM playback.
 * Supports complete upstream `.tar.bz2` Kokoro (multi-speaker) and Piper/VITS packs.
 *
 * Uses sentence-chunked [OfflineTts.generate] instead of `generateWithCallback` because
 * sherpa-onnx 1.12.18's JNI callback bridge only looks up the specialized Kotlin
 * `invoke([F)Ljava/lang/Integer;` signature without clearing a pending `NoSuchMethodError`,
 * which breaks Kotlin 2.x `invokedynamic` lambdas (upstream k2-fsa/sherpa-onnx#4340).
 */
internal class EmbeddedNeuralVoice(private val context: Context) {
    private val worker = Executors.newSingleThreadExecutor {
        Thread(it, "neural-voice").apply { isDaemon = true }
    }
    private val generation = AtomicLong()
    @Volatile private var player: AudioTrack? = null
    private var engine: OfflineTts? = null // worker thread only
    private var engineKey = ""

    fun speak(
        pack: String,
        text: String,
        rate: Float,
        speakerId: Int,
        flush: Boolean,
        onStatus: (String) -> Unit,
        onResult: (String?) -> Unit
    ) {
        if (flush) stop()
        val id = generation.get()
        worker.execute {
            if (id != generation.get()) return@execute
            try {
                val chunks = prepareSpeechChunks(text)
                if (chunks.isEmpty()) {
                    if (id == generation.get()) onResult(null)
                    return@execute
                }
                onStatus("Preparing neural voice…")
                val archive = File(pack)
                require(archive.isFile && archive.name.endsWith(".tar.bz2", true)) {
                    "A complete Sherpa voice pack (.tar.bz2) is required"
                }
                val key = "${archive.absolutePath}|${archive.length()}|${archive.lastModified()}"
                if (key != engineKey || engine == null) {
                    engine?.free()
                    engine = null
                    engineKey = ""
                    onStatus("Unpacking & loading neural voice…")
                    val root = unpack(archive)
                    val loaded = buildEngine(root)
                    engine = loaded
                    engineKey = key
                }
                val tts = engine ?: error("Voice model failed to initialize")
                if (id != generation.get()) return@execute

                val totalSpeakers = tts.numSpeakers().coerceAtLeast(0)
                val speaker = if (totalSpeakers > 0) speakerId.coerceIn(0, totalSpeakers - 1) else 0
                val speed = rate.coerceIn(0.65f, 1.8f)

                var track: AudioTrack? = null
                var trackSampleRate = 0
                var minBufferFrames = 0
                var totalFramesWritten = 0L
                var heardNonSilence = false

                try {
                    for ((index, chunk) in chunks.withIndex()) {
                        if (id != generation.get()) return@execute
                        if (index == 0) {
                            onStatus("Generating neural speech…")
                        }
                        val audio = tts.generate(text = chunk, sid = speaker, speed = speed)
                        if (id != generation.get()) return@execute
                        if (audio.samples.isEmpty() || audio.sampleRate <= 0) continue

                        if (!heardNonSilence && audio.samples.any { it.isFinite() && abs(it) > 0.00001f }) {
                            heardNonSilence = true
                        }

                        if (track == null || trackSampleRate != audio.sampleRate) {
                            track?.let { existing ->
                                drainAndRelease(existing, totalFramesWritten, trackSampleRate, id)
                            }
                            track = null
                            player = null
                            totalFramesWritten = 0L

                            val sampleRate = audio.sampleRate
                            val minBytes = AudioTrack.getMinBufferSize(
                                sampleRate,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT
                            )
                            check(minBytes > 0) { "Audio playback is not available ($minBytes)" }
                            val bufferBytes = minBytes.coerceAtLeast(8192)
                            minBufferFrames = (bufferBytes / 2).coerceAtLeast(1)
                            val format = AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                            val created = AudioTrack.Builder()
                                .setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build()
                                )
                                .setAudioFormat(format)
                                .setBufferSizeInBytes(bufferBytes)
                                .setTransferMode(AudioTrack.MODE_STREAM)
                                .build()
                            check(created.state == AudioTrack.STATE_INITIALIZED) {
                                created.release()
                                "Audio output could not be initialized"
                            }
                            trackSampleRate = sampleRate
                            track = created
                            player = created
                            onStatus("Playing neural voice · check media volume")
                            created.play()
                        }

                        val activeTrack = track!!
                        val pcm = floatToPcm16(audio.samples)
                        var offset = 0
                        while (offset < pcm.size && id == generation.get()) {
                            val written = activeTrack.write(
                                pcm,
                                offset,
                                pcm.size - offset,
                                AudioTrack.WRITE_BLOCKING
                            )
                            check(written > 0) { "Audio playback failed ($written)" }
                            offset += written
                            totalFramesWritten += written
                        }
                    }

                    if (id != generation.get()) return@execute
                    require(heardNonSilence && track != null && totalFramesWritten > 0L) {
                        "Voice generated silence"
                    }

                    // Pad brief trailing silence (and ensure we exceed the MODE_STREAM buffer
                    // threshold on very short utterances so Android always starts & completes output).
                    val activeTrack = track!!
                    val tailPad = maxOf(
                        (trackSampleRate / 8).coerceAtLeast(1024),
                        (minBufferFrames.toLong() - totalFramesWritten + 256L).toInt().coerceAtLeast(0)
                    )
                    if (tailPad > 0 && id == generation.get()) {
                        val silence = ShortArray(tailPad)
                        val written = activeTrack.write(silence, 0, silence.size, AudioTrack.WRITE_BLOCKING)
                        if (written > 0) totalFramesWritten += written
                    }

                    drainAndRelease(activeTrack, totalFramesWritten, trackSampleRate, id)
                    track = null
                    player = null
                } finally {
                    player = null
                    track?.let { leftover ->
                        runCatching { leftover.pause(); leftover.flush(); leftover.stop() }
                        runCatching { leftover.release() }
                    }
                }

                if (id == generation.get()) onResult(null)
            } catch (e: OutOfMemoryError) {
                runCatching { engine?.free() }
                engine = null
                engineKey = ""
                if (id == generation.get()) {
                    onResult("Not enough RAM for this voice pack — try Piper Lessac (64 MB)")
                }
            } catch (e: LinkageError) {
                if (id == generation.get()) {
                    val detail = e.message?.take(60)?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    onResult("Neural runtime error (${e.javaClass.simpleName}$detail)")
                }
            } catch (e: Exception) {
                if (id == generation.get()) {
                    onResult(e.message?.takeIf { it.isNotBlank() } ?: "Neural voice failed (${e.javaClass.simpleName})")
                }
            }
        }
    }

    private fun buildEngine(root: File): OfflineTts {
        val tokens = root.resolve("tokens.txt")
        val data = root.resolve("espeak-ng-data")
        val model = selectOnnxModel(root)
        require(tokens.isFile && tokens.length() > 0L) { "Voice pack is missing tokens.txt" }
        require(hasValidEspeakData(data)) { "Voice pack is missing espeak-ng-data phonemizer tables" }
        require(model != null && model.length() > 0L) { "Voice pack is missing .onnx model file" }

        val voices = root.resolve("voices.bin")
        val isKokoro = voices.isFile && voices.length() > 0L
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val threads = if (isKokoro) cores.coerceIn(2, 4) else cores.coerceIn(1, 2)

        val modelConfig = if (isKokoro) {
            // Optional lexicon files for Kokoro v1.0+ multilingual packs; v0.19 English uses espeak-ng-data directly.
            val lexiconFiles = root.listFiles()
                ?.filter { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") && it.length() > 0L }
                ?.sortedBy { it.name }
                ?.joinToString(",") { it.absolutePath }
                .orEmpty()
            OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = model.absolutePath,
                    voices = voices.absolutePath,
                    tokens = tokens.absolutePath,
                    dataDir = data.absolutePath,
                    lexicon = lexiconFiles
                ),
                numThreads = threads,
                provider = "cpu"
            )
        } else {
            val lexicon = root.resolve("lexicon.txt").takeIf { it.isFile && it.length() > 0L }?.absolutePath.orEmpty()
            OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = model.absolutePath,
                    lexicon = lexicon,
                    tokens = tokens.absolutePath,
                    dataDir = data.absolutePath
                ),
                numThreads = threads,
                provider = "cpu"
            )
        }

        val instance = OfflineTts(config = OfflineTtsConfig(model = modelConfig, maxNumSentences = 1))
        // Guard against a silent 0L native pointer from JNI newFromFile before invoking JNI methods.
        val nativePtr = runCatching {
            val f = OfflineTts::class.java.getDeclaredField("ptr")
            f.isAccessible = true
            f.getLong(instance)
        }.getOrNull()
        if (nativePtr == 0L) {
            throw IllegalStateException("Sherpa-ONNX failed to initialize ${model.name}")
        }
        val sr = instance.sampleRate()
        val speakers = instance.numSpeakers()
        if (sr <= 0 || speakers < 0) {
            runCatching { instance.free() }
            throw IllegalStateException("Voice model reported invalid metadata (rate=$sr, speakers=$speakers)")
        }
        return instance
    }

    private fun drainAndRelease(track: AudioTrack, totalFrames: Long, sampleRate: Int, expectedGen: Long) {
        try {
            if (expectedGen == generation.get() && sampleRate > 0 && totalFrames > 0L) {
                val estimatedMs = (totalFrames * 1000L / sampleRate).coerceIn(200L, 45_000L)
                val deadline = System.nanoTime() + (estimatedMs + 2500L) * 1_000_000L
                while (expectedGen == generation.get() && System.nanoTime() < deadline) {
                    val played = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                    if (played >= totalFrames) break
                    Thread.sleep(20)
                }
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        runCatching { player?.pause(); player?.flush() }
    }

    fun close() {
        stop()
        worker.execute {
            runCatching { engine?.free() }
            engine = null
            engineKey = ""
        }
        worker.shutdown()
    }

    private fun unpack(archive: File): File {
        val parent = File(context.cacheDir, "neural-voice")
        val destination = File(parent, "pack")
        val marker = File(destination, ".complete")
        val key = "${archive.absolutePath}|${archive.length()}|${archive.lastModified()}"
        if (marker.isFile && marker.length() <= 4096L && marker.readText() == key) {
            val cached = runCatching { findRoot(destination) }.getOrNull()
            if (cached != null) return cached
            // Cache was partially evicted by the OS; re-extract cleanly below.
        }
        val staging = File(parent, "staging")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            extractTarBz2Safely(archive, staging)
            findRoot(staging) // Validate required resources before swapping over the prior pack.
            File(staging, ".complete").writeText(key)
            destination.deleteRecursively()
            check(staging.renameTo(destination)) { "Could not install extracted voice pack" }
            return findRoot(destination)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun findRoot(dir: File): File = dir.walkTopDown().maxDepth(3)
        .firstOrNull { candidate ->
            candidate.isDirectory &&
                File(candidate, "tokens.txt").isFile &&
                hasValidEspeakData(File(candidate, "espeak-ng-data")) &&
                selectOnnxModel(candidate) != null
        }
        ?: throw IllegalArgumentException("Voice archive is missing required model, tokens, or espeak-ng-data resources")

    companion object {
        internal const val MAX_ARCHIVE_ENTRIES = 20_000
        internal const val MAX_ARCHIVE_BYTES = 1_500_000_000L
        internal const val MAX_TEXT_CHARS = 1500
        internal const val DEFAULT_CHUNK_CHARS = 260

        private val REQUIRED_ESPEAK_FILES = arrayOf("phontab", "phonindex", "phondata", "intonations")
        private val MARKDOWN_REGEX = Regex("[*_`#~]+")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?;])\\s+|\\n+")

        internal fun hasValidEspeakData(dir: File): Boolean =
            dir.isDirectory && REQUIRED_ESPEAK_FILES.all { File(dir, it).isFile }

        /**
         * Deterministically chooses the primary ONNX acoustic model file in [root].
         * Prefers standard precision over `int8` quantized variants when both exist to avoid
         * quantized STFT NaN artifacts on short utterances (upstream sherpa-onnx#4086).
         */
        internal fun selectOnnxModel(root: File): File? {
            val candidates = root.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".onnx", ignoreCase = true) && !it.name.contains("vocoder", ignoreCase = true) }
                ?.sortedWith(
                    compareBy<File>(
                        { it.name.contains("int8", ignoreCase = true) },
                        { it.name != "model.onnx" },
                        { it.name }
                    )
                )
                .orEmpty()
            return candidates.firstOrNull()
        }

        internal fun floatToPcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) { i ->
            val v = samples[i]
            val clamped = if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f
            (clamped * Short.MAX_VALUE).toInt().toShort()
        }

        /**
         * Sanitizes text for Sherpa-ONNX 1.12.18 (strips non-BMP supplementary characters such as
         * emojis that trigger JNI Modified UTF-8 issues in upstream #4062, strips markdown formatting)
         * and splits it into sentence-sized chunks for responsive streaming synthesis & cancellation.
         */
        internal fun prepareSpeechChunks(
            rawText: String,
            maxChars: Int = MAX_TEXT_CHARS,
            maxChunkChars: Int = DEFAULT_CHUNK_CHARS
        ): List<String> {
            val bmpOnly = StringBuilder(minOf(rawText.length, maxChars))
            var i = 0
            while (i < rawText.length && bmpOnly.length < maxChars) {
                val cp = rawText.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (cp in 0x20..0xFFFF &&
                    !Character.isSurrogate(rawText[i]) &&
                    cp !in 0x2600..0x27BF &&
                    cp !in 0xFE00..0xFE0F &&
                    cp != 0x200D
                ) {
                    bmpOnly.append(rawText[i])
                } else if (cp == '\n'.code || cp == '\r'.code || cp == '\t'.code) {
                    bmpOnly.append(if (cp == '\n'.code) '\n' else ' ')
                }
                i += charCount
            }
            val cleaned = MARKDOWN_REGEX.replace(bmpOnly.toString(), " ")
                .replace("→", " to ")
                .replace(" — ", ", ")
                .replace("—", ", ")
                .replace(" – ", ", ")
                .replace("–", ", ")
                .replace(" • ", ", ")
                .replace("•", ", ")
                .replace(" · ", ", ")
                .replace("·", ", ")
                .trim()
            if (cleaned.isEmpty()) return emptyList()

            val result = mutableListOf<String>()
            for (sentence in SENTENCE_SPLIT_REGEX.split(cleaned)) {
                val norm = WHITESPACE_REGEX.replace(sentence, " ").trim()
                if (norm.isEmpty()) continue
                if (!norm.any { it.isLetterOrDigit() }) continue
                if (norm.length <= maxChunkChars) {
                    result.add(norm)
                } else {
                    var remaining = norm
                    while (remaining.length > maxChunkChars) {
                        val window = remaining.substring(0, maxChunkChars)
                        val splitAt = maxOf(
                            window.lastIndexOf(", "),
                            window.lastIndexOf(": "),
                            window.lastIndexOf(' ')
                        ).takeIf { it >= maxChunkChars / 3 } ?: maxChunkChars
                        val part = remaining.substring(0, splitAt).trim()
                        if (part.isNotEmpty() && part.any { it.isLetterOrDigit() }) result.add(part)
                        remaining = remaining.substring(splitAt).trimStart(',', ':', ' ')
                    }
                    if (remaining.isNotEmpty() && remaining.any { it.isLetterOrDigit() }) {
                        result.add(remaining)
                    }
                }
            }
            return result
        }

        /**
         * Extracts a `.tar.bz2` archive into [staging] with canonical path containment (Tar Slip
         * protection), symlink/hardlink/special-entry rejection, root `"."` entry tolerance,
         * concatenated multi-stream bzip2 support (`pbzip2`), and overflow-safe byte counting.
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
            TarArchiveInputStream(
                BZip2CompressorInputStream(archive.inputStream().buffered(), /* decompressConcatenated = */ true)
            ).use { tar ->
                while (true) {
                    // Use getNextTarEntry() rather than 1.26+'s covariant getNextEntry() so binary
                    // invocation remains compatible if an older commons-compress is present (e.g. Android 16 SDK).
                    @Suppress("DEPRECATION")
                    val entry = tar.nextTarEntry ?: break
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

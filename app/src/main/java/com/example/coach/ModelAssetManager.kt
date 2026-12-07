package com.example.coach

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class ModelCategory(val folderName: String, val label: String) {
    LLM_LITERT("llm", "LiteRT-LM (.litertlm)"),
    LLM_GGUF("llm", "llama.cpp (.gguf)"),
    LLM_CUSTOM("llm", "Any Local LLM (.gguf/.task/.bin/.onnx)"),
    TTS_SHERPA("tts", "Sherpa voice pack (.tar.bz2)")
}

data class CustomImportedLlm(
    val id: String,
    val displayName: String,
    val fileName: String,
    val localPath: String,
    val formatTag: String,
    val sizeBytes: Long
)

data class ManagedModelSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ModelCategory,
    val fileName: String,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val license: String,
    val sha256: String? = null
)

data class ModelDownloadState(
    val modelId: String,
    val isDownloading: Boolean = false,
    val isInstalled: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val localPath: String = "",
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

class ModelAssetManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val catalog: List<ManagedModelSpec> = listOf(
        ManagedModelSpec(
            id = "lfm3_litertlm",
            title = "LiquidAI LFM3-1.7B (LiteRT-LM)",
            subtitle = "Model file only; this app does not run LiteRT-LM",
            category = ModelCategory.LLM_LITERT,
            fileName = "LFM3-1.7B-Q4.litertlm",
            downloadUrl = "https://huggingface.co/LiquidAI/LFM3-1.7B/resolve/main/LFM3-1.7B-Q4.litertlm",
            approxSizeMb = 1020,
            license = "LFM Open License v1.0"
        ),
        ManagedModelSpec(
            id = "lfm3_gguf_q4km",
            title = "LiquidAI LFM3-1.7B (GGUF Q4_K_M)",
            subtitle = "On-device GGUF coach (64-bit devices; model downloaded separately)",
            category = ModelCategory.LLM_GGUF,
            fileName = "LFM3-1.7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/LiquidAI/LFM3-1.7B-GGUF/resolve/main/LFM3-1.7B-Q4_K_M.gguf",
            approxSizeMb = 1080,
            license = "LFM Open License v1.0",
            sha256 = "3793e1e6e2266919d6e015287221b41100175a98eddaba92e111aed3b05c93c4"
        ),
        ManagedModelSpec(
            id = "sherpa_kokoro_82m",
            title = "Sherpa-ONNX Kokoro-82M Neural Voice",
            subtitle = "English neural voice pack (model and phonemizer resources)",
            category = ModelCategory.TTS_SHERPA,
            fileName = "kokoro-en-v0_19.tar.bz2",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
            approxSizeMb = 310,
            license = "Check model license",
            sha256 = "912804855a04745fa77a30be545b3f9a5d15c4d66db00b88cbcd4921df605ac7"
        ),
        ManagedModelSpec(
            id = "sherpa_piper_lessac",
            title = "Sherpa-ONNX Piper Lessac (Fast)",
            subtitle = "English neural voice pack (model and phonemizer resources)",
            category = ModelCategory.TTS_SHERPA,
            fileName = "vits-piper-en_US-lessac-medium.tar.bz2",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            approxSizeMb = 64,
            license = "Check voice model license",
            sha256 = "9e3febfacf0abf4270172d2958bcec246032b7e88efc2720840cc80c93de334e"
        )
    )

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val _states = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val states: StateFlow<Map<String, ModelDownloadState>> = _states.asStateFlow()

    private val _customLlms = MutableStateFlow<List<CustomImportedLlm>>(emptyList())
    val customLlms: StateFlow<List<CustomImportedLlm>> = _customLlms.asStateFlow()

    private val _customDownloadState = MutableStateFlow<ModelDownloadState?>(null)
    val customDownloadState: StateFlow<ModelDownloadState?> = _customDownloadState.asStateFlow()

    init {
        refreshInstalledStates()
    }

    fun refreshInstalledStates() {
        val map = LinkedHashMap<String, ModelDownloadState>()
        val catalogFileNames = HashSet<String>()
        for (spec in catalog) {
            catalogFileNames.add(spec.fileName)
            val file = targetFileFor(spec)
            val exists = file.exists() && file.length() > 0L
            map[spec.id] = ModelDownloadState(
                modelId = spec.id,
                isInstalled = exists,
                downloadedBytes = if (exists) file.length() else 0L,
                totalBytes = if (exists) file.length() else spec.approxSizeMb * 1024L * 1024L,
                localPath = if (exists) file.absolutePath else ""
            )
        }
        _states.value = map.mapValues { (id, state) -> _states.value[id]?.takeIf { it.isDownloading } ?: state }

        val llmDir = File(context.filesDir, "models/llm")
        val customList = llmDir.listFiles()
            ?.filter { it.isFile && it.length() > 0L && !it.name.endsWith(".part") && it.name !in catalogFileNames }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                CustomImportedLlm(
                    id = "custom_${file.name.hashCode()}",
                    displayName = file.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim().ifBlank { file.name },
                    fileName = file.name,
                    localPath = file.absolutePath,
                    formatTag = formatBadgeForFile(file.name),
                    sizeBytes = file.length()
                )
            }
            .orEmpty()
        _customLlms.value = customList
    }

    fun startDownload(modelId: String, onCompleted: (String) -> Unit = {}): Job? {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return null
        if (activeJobs[modelId]?.isActive == true) return null

        val job = scope.launch(Dispatchers.IO) {
            val outFile = targetFileFor(spec)
            outFile.parentFile?.mkdirs()
            val partFile = File(outFile.parentFile, "${outFile.name}.part")

            updateState(modelId) { it.copy(isDownloading = true, errorMessage = null, downloadedBytes = 0L) }

            try {
                val request = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "ACAS-Mobile-Android/1.0")
                    .build()

                val call = client.newCall(request)
                activeCalls[modelId] = call
                currentCoroutineContext().ensureActive()
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}: Use SAF Import or verify model URL access.")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val total = body.contentLength().coerceAtLeast(0L)

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var copied = 0L
                            var lastReport = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                copied += read
                                val now = System.currentTimeMillis()
                                if (now - lastReport > 200L) {
                                    lastReport = now
                                    updateState(modelId) {
                                        it.copy(isDownloading = true, downloadedBytes = copied, totalBytes = total)
                                    }
                                }
                            }
                        }
                    }

                    currentCoroutineContext().ensureActive()
                    spec.sha256?.let { expected ->
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        partFile.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) { currentCoroutineContext().ensureActive(); val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
                        }
                        check(digest.digest().joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) } == expected) { "Model checksum mismatch" }
                    }
                    currentCoroutineContext().ensureActive()
                    if (outFile.exists()) check(outFile.delete()) { "Could not replace model" }
                    check(partFile.renameTo(outFile)) { "Could not save model" }
                    updateState(modelId) {
                        it.copy(
                            isDownloading = false,
                            isInstalled = true,
                            downloadedBytes = outFile.length(),
                            totalBytes = outFile.length(),
                            localPath = outFile.absolutePath,
                            errorMessage = null
                        )
                    }
                    onCompleted(outFile.absolutePath)
                }
            } catch (ce: CancellationException) {
                partFile.delete()
                updateState(modelId) { it.copy(isDownloading = false, errorMessage = "Download cancelled") }
                throw ce
            } catch (e: Exception) {
                partFile.delete()
                if (!currentCoroutineContext()[Job]!!.isActive) {
                    updateState(modelId) { it.copy(isDownloading = false, errorMessage = "Download cancelled") }
                    return@launch
                }
                updateState(modelId) {
                    it.copy(isDownloading = false, errorMessage = e.message ?: "Download failed. Use SAF Import.")
                }
            } finally {
                activeCalls.remove(modelId)
            }
        }
        activeJobs[modelId] = job
        job.invokeOnCompletion { activeJobs.remove(modelId, job) }
        return job
    }

    fun cancelDownload(modelId: String) {
        activeJobs[modelId]?.cancel()
        activeCalls[modelId]?.cancel()
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        val spec = catalog.firstOrNull { it.id == modelId }
        if (spec != null) targetFileFor(spec).delete()
        refreshInstalledStates()
    }

    suspend fun importLocalModelFromUri(
        uri: Uri,
        fileNameHint: String,
        targetCategory: ModelCategory,
        customDisplayName: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedName = resolveDisplayName(uri) ?: fileNameHint
            val ext = resolvedName.substringAfterLast('.', "").lowercase().take(12)
            val baseRaw = customDisplayName.trim().ifBlank {
                resolvedName.substringBeforeLast('.', resolvedName)
            }
            val safeBase = baseRaw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "imported_llm_${System.currentTimeMillis()}" }
            val cleanName = if (ext.isNotBlank() && !safeBase.endsWith(".$ext", ignoreCase = true)) {
                "$safeBase.$ext"
            } else {
                safeBase
            }
            val dir = File(context.filesDir, "models/${targetCategory.folderName}")
            dir.mkdirs()
            val dest = File(dir, cleanName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output, bufferSize = 32 * 1024) }
            } ?: throw IllegalStateException("Unable to open selected file")
            if (dest.length() == 0L) {
                dest.delete()
                throw IllegalStateException("Selected file is empty")
            }
            refreshInstalledStates()
            dest.absolutePath
        }
    }

    fun downloadCustomLlmFromUrl(
        displayName: String,
        url: String,
        onCompleted: (String) -> Unit = {}
    ): Job? {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            _customDownloadState.value = ModelDownloadState(
                modelId = CUSTOM_URL_JOB_KEY,
                isDownloading = false,
                errorMessage = "URL must start with https:// or http://"
            )
            return null
        }
        if (activeJobs[CUSTOM_URL_JOB_KEY]?.isActive == true) return null

        val urlFile = cleanUrl.substringBefore('?').substringAfterLast('/').ifBlank { "custom_llm.gguf" }
        val ext = urlFile.substringAfterLast('.', "gguf").lowercase().take(12).ifBlank { "gguf" }
        val safeBase = displayName.trim().ifBlank { urlFile.substringBeforeLast('.', urlFile) }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "custom_llm_${System.currentTimeMillis()}" }
        val finalFileName = if (safeBase.endsWith(".$ext", ignoreCase = true)) safeBase else "$safeBase.$ext"

        val job = scope.launch(Dispatchers.IO) {
            val dir = File(context.filesDir, "models/llm").apply { mkdirs() }
            val outFile = File(dir, finalFileName)
            val partFile = File(dir, "$finalFileName.part")

            _customDownloadState.value = ModelDownloadState(
                modelId = finalFileName,
                isDownloading = true,
                downloadedBytes = 0L,
                totalBytes = 0L
            )

            try {
                val request = Request.Builder()
                    .url(cleanUrl)
                    .header("User-Agent", "Acas-Android/1.0")
                    .build()

                val call = client.newCall(request)
                activeCalls[CUSTOM_URL_JOB_KEY] = call
                currentCoroutineContext().ensureActive()
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}: Check direct file URL or auth requirements.")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val total = body.contentLength().coerceAtLeast(0L)

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var copied = 0L
                            var lastReport = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                copied += read
                                val now = System.currentTimeMillis()
                                if (now - lastReport > 200L) {
                                    lastReport = now
                                    _customDownloadState.value = ModelDownloadState(
                                        modelId = finalFileName,
                                        isDownloading = true,
                                        downloadedBytes = copied,
                                        totalBytes = total
                                    )
                                }
                            }
                        }
                    }

                    currentCoroutineContext().ensureActive()
                    if (outFile.exists()) check(outFile.delete()) { "Could not replace model" }
                    check(partFile.renameTo(outFile)) { "Could not save model" }
                    _customDownloadState.value = null
                    refreshInstalledStates()
                    onCompleted(outFile.absolutePath)
                }
            } catch (ce: CancellationException) {
                partFile.delete()
                _customDownloadState.value = null
                throw ce
            } catch (e: Exception) {
                partFile.delete()
                if (!currentCoroutineContext()[Job]!!.isActive) {
                    _customDownloadState.value = null
                    return@launch
                }
                _customDownloadState.value = ModelDownloadState(
                    modelId = finalFileName,
                    isDownloading = false,
                    errorMessage = e.message ?: "Download failed"
                )
            } finally {
                activeCalls.remove(CUSTOM_URL_JOB_KEY)
            }
        }
        activeJobs[CUSTOM_URL_JOB_KEY] = job
        job.invokeOnCompletion { activeJobs.remove(CUSTOM_URL_JOB_KEY, job) }
        return job
    }

    fun cancelCustomUrlDownload() {
        activeJobs[CUSTOM_URL_JOB_KEY]?.cancel()
        activeCalls[CUSTOM_URL_JOB_KEY]?.cancel()
    }

    fun deleteCustomLlm(localPath: String) {
        runCatching {
            val f = File(localPath)
            if (f.exists()) f.delete()
        }
        refreshInstalledStates()
    }

    fun findBestInstalledLlmPath(preferredPath: String? = null): String? {
        fun valid(file: File) = file.isFile && file.length() > 0 && file.extension.equals("gguf", ignoreCase = true)
        if (!preferredPath.isNullOrBlank()) {
            val preferred = File(preferredPath)
            return if (valid(preferred)) preferred.absolutePath else null
        }
        val gguf = targetFileFor(catalog[1])
        if (valid(gguf)) return gguf.absolutePath
        return File(context.filesDir, "models/llm").listFiles()
            ?.filter { valid(it) }
            ?.maxByOrNull { it.lastModified() }
            ?.absolutePath
    }

    fun findBestInstalledSherpaVoicePath(): String? {
        val ttsDir = File(context.filesDir, "models/tts")
        return ttsDir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".tar.bz2", ignoreCase = true) && it.length() > 1024L
        }?.absolutePath
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun formatBadgeForFile(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "gguf" -> "GGUF"
            "litertlm" -> "LiteRT"
            "task" -> "MediaPipe"
            "onnx" -> "ONNX"
            "tflite" -> "TFLite"
            "pte" -> "ExecuTorch"
            "mlc" -> "MLC"
            "bin" -> "BIN"
            else -> "LOCAL LLM"
        }
    }

    private fun targetFileFor(spec: ManagedModelSpec): File {
        return File(File(context.filesDir, "models/${spec.category.folderName}"), spec.fileName)
    }

    companion object {
        private const val CUSTOM_URL_JOB_KEY = "__custom_llm_url__"
    }

    private fun updateState(modelId: String, transform: (ModelDownloadState) -> ModelDownloadState) {
        _states.update { current ->
            val prev = current[modelId] ?: ModelDownloadState(modelId = modelId)
            current + (modelId to transform(prev))
        }
    }
}

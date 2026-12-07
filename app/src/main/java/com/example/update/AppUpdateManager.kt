package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.chess.OpeningExplorer
import com.example.live.AcasWebBridgeScripts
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
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class RemoteUpdateManifest(
    val appVersionCode: Int,
    val appVersionName: String,
    val apkUrl: String,
    val apkSha256: String,
    val apkSizeBytes: Long,
    val mandatory: Boolean,
    val changelog: List<String>,
    val hotPatchVersion: Int,
    val hotPatchNotes: String,
    val bridgeScriptUrl: String,
    val bridgeScriptSha256: String,
    val openingBookUrl: String,
    val openingBookSha256: String,
    val coachPromptsUrl: String,
    val coachPromptsSha256: String
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val checkedAtMs: Long, val currentVersionName: String, val hotPatchVersion: Int) : AppUpdateState
    data class HotPatchAvailable(val version: Int, val notes: String, val manifest: RemoteUpdateManifest) : AppUpdateState
    data class ApkAvailable(
        val versionCode: Int,
        val versionName: String,
        val changelog: List<String>,
        val mandatory: Boolean,
        val sizeBytes: Long,
        val manifest: RemoteUpdateManifest
    ) : AppUpdateState
    data class Downloading(val progress: Float, val label: String) : AppUpdateState
    data class Verifying(val label: String) : AppUpdateState
    data class ReadyToInstall(val apkFile: File, val versionName: String, val versionCode: Int) : AppUpdateState
    data class HotPatchApplied(val version: Int, val notes: String) : AppUpdateState
    data class Error(val message: String) : AppUpdateState
}

data class UpdateUiState(
    val status: AppUpdateState = AppUpdateState.Idle,
    val hasUpdateBadge: Boolean = false,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val installedOtaVersion: Int = 0,
    val lastCheckedMs: Long = 0L,
    val latestManifest: RemoteUpdateManifest? = null,
    val downloadedApkFile: File? = null,
    val statusMessage: String = "Tap Check Now to query OTA hot-patches or new APK releases.",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadProgressKnown: Boolean = false,
    val hasOtaUpdate: Boolean = false,
    val hasApkUpdate: Boolean = false,
    val isVerifiedReady: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Two-Tier In-App Update Engine:
 * - Tier 1 (Instant Hot-Patch OTA): Updates bridge_script.js and openings.json
 *   inside filesDir/ota/ and reloads them without reinstalling the APK.
 * - Tier 2 (Full APK Update): Downloads APK to cacheDir/updates/, verifies SHA-256, checks unknown-sources
 *   install permission on API 26+, and builds a FileProvider install Intent for Android's PackageInstaller.
 */
class AppUpdateManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeCall = AtomicReference<Call?>(null)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    init {
        loadExistingOtaPatches()
    }

    fun loadExistingOtaPatches() {
        scope.launch(Dispatchers.IO) {
            val otaDir = File(context.filesDir, "ota")
            val versionFile = File(otaDir, "ota_version.txt")
            val savedVer = if (versionFile.exists()) versionFile.readText().trim().toIntOrNull() ?: 0 else 0
            val bridge = File(otaDir, "bridge_script.js")
            if (bridge.exists() && bridge.length() > 128L) {
                AcasWebBridgeScripts.loadOtaBridgeOverride(bridge)
            }
            val openings = File(otaDir, "openings.json")
            if (openings.exists() && openings.length() > 16L) {
                OpeningExplorer.reloadFromOtaFile(openings)
            }
            _state.update { it.copy(installedOtaVersion = savedVer) }
        }
    }

    fun checkForUpdates(
        manifestUrl: String,
        channel: String,
        silent: Boolean = false
    ) {
        if (_state.value.isDownloading) return
        cancelDownload()
        val baseUrl = manifestUrl.trim().ifBlank { BuildConfig.UPDATE_MANIFEST_URL }
        val resolvedUrl = if (channel.equals("beta", ignoreCase = true) && !baseUrl.contains("channel=")) {
            val sep = if (baseUrl.contains("?")) "&" else "?"
            "${baseUrl}${sep}channel=beta"
        } else {
            baseUrl
        }

        if (!silent) {
            _state.update {
                it.copy(
                    status = AppUpdateState.Checking,
                    isChecking = true,
                    errorMessage = null,
                    statusMessage = "Checking $channel release feed..."
                )
            }
        }

        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(resolvedUrl)
                    .header("User-Agent", "ACAS-Mobile/${BuildConfig.VERSION_NAME}")
                    .header("Cache-Control", "no-cache")
                    .build()
                val call = client.newCall(request)
                activeCall.set(call)

                call.execute().use { response ->
                    val now = System.currentTimeMillis()
                    if (!response.isSuccessful) {
                        if (!silent) {
                            val msg = "Update feed returned HTTP ${response.code}. Configure a custom manifest URL in Advanced Settings if self-hosting."
                            _state.update {
                                it.copy(
                                    status = AppUpdateState.Error(msg),
                                    isChecking = false,
                                    lastCheckedMs = now,
                                    errorMessage = msg,
                                    statusMessage = msg
                                )
                            }
                        }
                        return@launch
                    }

                    val raw = response.body?.string().orEmpty()
                    val manifest = parseManifest(raw)
                    // A ready file belongs to the previous manifest. Do not display or
                    // install it as if it were the newly checked release.
                    _state.update { it.copy(isVerifiedReady = false, downloadedApkFile = null) }
                    val installedOta = _state.value.installedOtaVersion

                    val hasNewApk = manifest.appVersionCode > BuildConfig.VERSION_CODE &&
                        manifest.apkUrl.isNotBlank()
                    val hasHotPatch = manifest.hotPatchVersion > installedOta &&
                        (manifest.bridgeScriptUrl.isNotBlank() || manifest.openingBookUrl.isNotBlank() || manifest.coachPromptsUrl.isNotBlank())

                    when {
                        hasNewApk -> {
                            val st = AppUpdateState.ApkAvailable(
                                versionCode = manifest.appVersionCode,
                                versionName = manifest.appVersionName.ifBlank { "v${manifest.appVersionCode}" },
                                changelog = manifest.changelog,
                                mandatory = manifest.mandatory,
                                sizeBytes = manifest.apkSizeBytes,
                                manifest = manifest
                            )
                            _state.update {
                                it.copy(
                                    status = st,
                                    hasUpdateBadge = true,
                                    lastCheckedMs = now,
                                    latestManifest = manifest,
                                    isChecking = false,
                                    hasApkUpdate = true,
                                    hasOtaUpdate = hasHotPatch,
                                    errorMessage = null,
                                    statusMessage = "New A.C.A.S Mobile ${st.versionName} available!"
                                )
                            }
                            com.example.notifications.AppNotifications.updateAvailable(context,
                                "apk:${manifest.appVersionCode}", "App update available")
                        }
                        hasHotPatch -> {
                            val notes = manifest.hotPatchNotes.ifBlank {
                                "Updated Live Arena bridge scripts & opening repertoire."
                            }
                            _state.update {
                                it.copy(
                                    status = AppUpdateState.HotPatchAvailable(manifest.hotPatchVersion, notes, manifest),
                                    hasUpdateBadge = true,
                                    lastCheckedMs = now,
                                    latestManifest = manifest,
                                    isChecking = false,
                                    hasApkUpdate = false,
                                    hasOtaUpdate = true,
                                    errorMessage = null,
                                    statusMessage = "Instant OTA Hot-Patch v${manifest.hotPatchVersion} ready: $notes"
                                )
                            }
                            com.example.notifications.AppNotifications.updateAvailable(context,
                                "ota:${manifest.hotPatchVersion}", "Quick update available")
                        }
                        else -> {
                            _state.update {
                                it.copy(
                                    status = AppUpdateState.UpToDate(now, BuildConfig.VERSION_NAME, installedOta),
                                    hasUpdateBadge = false,
                                    lastCheckedMs = now,
                                    latestManifest = manifest,
                                    isChecking = false,
                                    hasApkUpdate = false,
                                    hasOtaUpdate = false,
                                    errorMessage = null,
                                    statusMessage = "You are up to date (v${BuildConfig.VERSION_NAME}, OTA #$installedOta)."
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                if (!silent) {
                    _state.update { it.copy(status = AppUpdateState.Idle, isChecking = false) }
                }
                throw ce
            } catch (e: Exception) {
                if (!silent) {
                    val msg = e.localizedMessage ?: "Unable to reach update server. Check connection or manifest URL."
                    _state.update {
                        it.copy(
                            status = AppUpdateState.Error(msg),
                            isChecking = false,
                            errorMessage = msg,
                            statusMessage = msg
                        )
                    }
                }
            } finally {
                activeCall.set(null)
            }
        }
    }

    fun applyOtaHotPatch(): Job? {
        val manifest = _state.value.latestManifest ?: return null
        cancelDownload()
        _state.update { it.copy(isDownloading = true, errorMessage = null, statusMessage = "Preparing download…") }
        activeJob = scope.launch(Dispatchers.IO) {
            val otaDir = File(context.filesDir, "ota").apply { mkdirs() }
            val tmpDir = File(otaDir, "tmp").apply {
                deleteRecursively()
                mkdirs()
            }
            try {
                // No coach-prompt loader exists. Reject the whole patch rather than
                // advancing its version while silently ignoring one of its assets.
                require(manifest.coachPromptsUrl.isBlank()) {
                    "This app version does not support coach-prompt quick updates."
                }
                val tasks = mutableListOf<Triple<String, String, String>>()
                if (manifest.bridgeScriptUrl.isNotBlank()) {
                    tasks.add(Triple("bridge_script.js", manifest.bridgeScriptUrl, manifest.bridgeScriptSha256))
                }
                if (manifest.openingBookUrl.isNotBlank()) {
                    tasks.add(Triple("openings.json", manifest.openingBookUrl, manifest.openingBookSha256))
                }
                if (tasks.isEmpty()) {
                    val msg = "Hot-patch manifest contains no downloadable assets."
                    _state.update { it.copy(status = AppUpdateState.Error(msg), isDownloading = false, errorMessage = msg) }
                    return@launch
                }

                tasks.forEachIndexed { idx, (fileName, url, sha) ->
                    val tmpFile = File(tmpDir, fileName)
                    downloadFileWithProgress(
                        url = url,
                        dest = tmpFile,
                        label = "Downloading $fileName (${idx + 1}/${tasks.size})..."
                    )
                    if (sha.isNotBlank()) {
                        val verifyLabel = "Verifying $fileName SHA-256..."
                        _state.update { it.copy(status = AppUpdateState.Verifying(verifyLabel), statusMessage = verifyLabel) }
                        val actual = sha256Of(tmpFile)
                        if (!actual.equals(sha, ignoreCase = true)) {
                            throw IllegalStateException("Checksum verification failed for $fileName.")
                        }
                    }
                }

                currentCoroutineContext().ensureActive()
                for ((fileName, _, _) in tasks) {
                    val src = File(tmpDir, fileName)
                    val dst = File(otaDir, fileName)
                    if (dst.exists()) dst.delete()
                    if (!src.renameTo(dst)) {
                        src.copyTo(dst, overwrite = true)
                        src.delete()
                    }
                }
                val bridgeFile = File(otaDir, "bridge_script.js")
                if (tasks.any { it.first == "bridge_script.js" }) {
                    check(AcasWebBridgeScripts.loadOtaBridgeOverride(bridgeFile)) { "Could not load the downloaded bridge script." }
                }
                val openingsFile = File(otaDir, "openings.json")
                if (tasks.any { it.first == "openings.json" }) {
                    check(OpeningExplorer.reloadFromOtaFile(openingsFile)) { "Could not load the downloaded opening book." }
                }
                File(otaDir, "ota_version.txt").writeText(manifest.hotPatchVersion.toString())
                tmpDir.deleteRecursively()

                val notes = manifest.hotPatchNotes.ifBlank { "Downloaded quick-update assets loaded." }
                _state.update {
                    it.copy(
                        status = AppUpdateState.HotPatchApplied(manifest.hotPatchVersion, notes),
                        installedOtaVersion = manifest.hotPatchVersion,
                        hasOtaUpdate = false,
                        hasUpdateBadge = it.hasApkUpdate,
                        isDownloading = false,
                        downloadProgress = 1f,
                        errorMessage = null,
                        statusMessage = "Quick update v${manifest.hotPatchVersion} loaded. Reload live boards to use a new bridge script."
                    )
                }
            } catch (ce: CancellationException) {
                tmpDir.deleteRecursively()
                _state.update { it.copy(status = AppUpdateState.Idle, isDownloading = false, downloadProgress = 0f) }
                throw ce
            } catch (e: Exception) {
                tmpDir.deleteRecursively()
                if (!currentCoroutineContext()[Job]!!.isActive) {
                    _state.update { it.copy(status = AppUpdateState.Idle, isDownloading = false, downloadProgress = 0f) }
                    return@launch
                }
                val msg = e.localizedMessage ?: "Hot-patch update failed."
                _state.update { it.copy(status = AppUpdateState.Error(msg), isDownloading = false, errorMessage = msg, statusMessage = msg) }
            } finally {
                activeCall.set(null)
            }
        }
        return activeJob
    }

    fun downloadApkUpdate(): Job? {
        val manifest = _state.value.latestManifest ?: return null
        if (manifest.apkUrl.isBlank()) return null
        cancelDownload()
        _state.update { it.copy(isDownloading = true, errorMessage = null, statusMessage = "Preparing download…") }
        activeJob = scope.launch(Dispatchers.IO) {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val partFile = File(updatesDir, "acas-${manifest.appVersionCode}.apk.part")
            val apkFile = File(updatesDir, "acas-${manifest.appVersionCode}.apk")
            try {
                require(manifest.apkSha256.matches(Regex("[0-9a-fA-F]{64}"))) {
                    "Update manifest is missing a valid APK SHA-256 checksum."
                }
                downloadFileWithProgress(
                    url = manifest.apkUrl,
                    dest = partFile,
                    label = "Downloading A.C.A.S ${manifest.appVersionName}..."
                )
                if (manifest.apkSha256.isNotBlank()) {
                    val verifyLabel = "Verifying APK SHA-256 checksum..."
                    _state.update { it.copy(status = AppUpdateState.Verifying(verifyLabel), statusMessage = verifyLabel) }
                    val actual = sha256Of(partFile)
                    if (!actual.equals(manifest.apkSha256, ignoreCase = true)) {
                        partFile.delete()
                        throw IllegalStateException("APK SHA-256 verification failed! Update aborted for safety.")
                    }
                }
                currentCoroutineContext().ensureActive()
                if (apkFile.exists()) apkFile.delete()
                if (!partFile.renameTo(apkFile)) {
                    partFile.copyTo(apkFile, overwrite = true)
                    partFile.delete()
                }
                _state.update {
                    it.copy(
                        status = AppUpdateState.ReadyToInstall(apkFile, manifest.appVersionName, manifest.appVersionCode),
                        downloadedApkFile = apkFile,
                        isDownloading = false,
                        downloadProgress = 1f,
                        isVerifiedReady = true,
                        errorMessage = null,
                        statusMessage = "APK verified & ready to install (${manifest.appVersionName})."
                    )
                }
            } catch (ce: CancellationException) {
                partFile.delete()
                _state.update { it.copy(status = AppUpdateState.Idle, isDownloading = false, downloadProgress = 0f) }
                throw ce
            } catch (e: Exception) {
                partFile.delete()
                if (!currentCoroutineContext()[Job]!!.isActive) {
                    _state.update { it.copy(status = AppUpdateState.Idle, isDownloading = false, downloadProgress = 0f) }
                    return@launch
                }
                val msg = e.localizedMessage ?: "APK download failed."
                _state.update { it.copy(status = AppUpdateState.Error(msg), isDownloading = false, errorMessage = msg, statusMessage = msg) }
            } finally {
                activeCall.set(null)
            }
        }
        return activeJob
    }

    fun cancelDownload() {
        activeCall.getAndSet(null)?.cancel()
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(isChecking = false, isDownloading = false) }
    }

    fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createInstallIntent(): Intent? {
        val apkFile = _state.value.downloadedApkFile ?: return null
        if (!apkFile.exists()) return null
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private suspend fun downloadFileWithProgress(url: String, dest: File, label: String) = withContext(Dispatchers.IO) {
        _state.update {
            it.copy(
                status = AppUpdateState.Downloading(0f, label),
                isDownloading = true,
                downloadProgress = 0f,
                downloadProgressKnown = false,
                errorMessage = null,
                statusMessage = label
            )
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ACAS-Mobile/${BuildConfig.VERSION_NAME}")
            .build()
        val call = client.newCall(req)
        activeCall.set(call)
        call.execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Download failed (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IllegalStateException("Empty download stream")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(dest).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var copied = 0L
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n == -1) break
                        output.write(buf, 0, n)
                        copied += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 140L) {
                            lastReport = now
                            val p = if (total > 0L) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _state.update {
                                it.copy(
                                    status = AppUpdateState.Downloading(p, label),
                                    downloadProgress = p,
                                    downloadProgressKnown = total > 0L,
                                    statusMessage = label
                                )
                            }
                        }
                    }
                    output.fd.sync()
                }
            }
        }
    }

    private fun parseManifest(raw: String): RemoteUpdateManifest {
        val obj = JSONObject(raw)
        val clArr = obj.optJSONArray("changelog")
        val changelog = buildList {
            if (clArr != null) {
                for (i in 0 until clArr.length()) {
                    clArr.optString(i).takeIf { isUserFacingReleaseNote(it) }?.let { add(it.trim()) }
                }
            }
        }
        val apk = selectApkVariant(obj, Build.SUPPORTED_ABIS) ?: obj
        return RemoteUpdateManifest(
            appVersionCode = obj.optInt("appVersionCode", BuildConfig.VERSION_CODE),
            appVersionName = obj.optString("appVersionName", BuildConfig.VERSION_NAME),
            apkUrl = apk.optString("apkUrl", ""),
            apkSha256 = apk.optString("apkSha256", ""),
            apkSizeBytes = apk.optLong("apkSizeBytes", 0L),
            mandatory = obj.optBoolean("mandatory", false),
            changelog = changelog,
            hotPatchVersion = obj.optInt("hotPatchVersion", 0),
            hotPatchNotes = obj.optString("hotPatchNotes", "").takeIf { isUserFacingReleaseNote(it) }?.trim().orEmpty(),
            bridgeScriptUrl = obj.optString("bridgeScriptUrl", ""),
            bridgeScriptSha256 = obj.optString("bridgeScriptSha256", ""),
            openingBookUrl = obj.optString("openingBookUrl", ""),
            openingBookSha256 = obj.optString("openingBookSha256", ""),
            coachPromptsUrl = obj.optString("coachPromptsUrl", ""),
            coachPromptsSha256 = obj.optString("coachPromptsSha256", "")
        )
    }

    private suspend fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
    }
}

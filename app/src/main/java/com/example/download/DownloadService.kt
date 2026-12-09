package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.AcasPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** User-started transfers continue while the app is backgrounded, not across process death. */
class DownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = mutableMapOf<String, Job>()
    private lateinit var runtime: DownloadRuntime
    private var sequence = 100
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        runtime = DownloadRuntime.get(this)
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        serviceScope.launch {
            while (true) {
                if (running.isNotEmpty()) updateProgress()
                delay(1000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Stop only with the newest start id: a startForegroundService() that is still queued
        // must reach startForeground() instead of being torn down by an older job finishing.
        lastStartId = startId
        if (intent?.action == CANCEL_ALL) {
            cancelTransfers()
            return START_NOT_STICKY
        }
        try {
            val initial = notification("Starting download…", null, true)
            if (Build.VERSION.SDK_INT >= 29) startForeground(FOREGROUND_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(FOREGROUND_ID, initial)
        } catch (e: RuntimeException) {
            // Android 12+ can refuse promotion (background start, or the Android 15 dataSync
            // time limit). Stop before the start-foreground deadline instead of crashing.
            postResult("Android did not allow the download to start in the background. Open the app and retry.")
            stopIfIdle()
            return START_NOT_STICKY
        }
        val action = intent?.action
        val id = intent?.getStringExtra("id").orEmpty()
        val key = downloadJobKey(action, id)
        if (key.isEmpty() || running.containsKey(key)) {
            stopIfIdle()
            return START_NOT_STICKY
        }
        val completed = AtomicBoolean(false)
        val prefs = AcasPreferencesStore(applicationContext)
        val job = when (action) {
            MODEL -> runtime.models.startDownload(id) { path ->
                completed.set(true)
                runtime.scope.launch {
                    if (path.endsWith(".tar.bz2", true)) prefs.setSherpaVoicePath(path)
                    else prefs.setLfm3ModelPath(path)
                }
            }
            CUSTOM -> runtime.models.downloadCustomLlmFromUrl(id, intent?.getStringExtra("url").orEmpty()) { path ->
                completed.set(true)
                runtime.scope.launch { prefs.setLfm3ModelPath(path) }
            }
            APK -> runtime.updates.downloadApkUpdate()
            OTA -> runtime.updates.applyOtaHotPatch()
            else -> null
        }
        if (job == null) {
            if (action == CUSTOM) runtime.models.customDownloadState.value?.errorMessage?.let { postResult(it) }
            stopIfIdle()
            return START_NOT_STICKY
        }
        running[key] = job
        serviceScope.launch {
            job.join()
            val message = when (action) {
                MODEL -> runtime.models.states.value[id]?.let {
                    when { it.errorMessage != null -> it.errorMessage; it.isInstalled -> "Model downloaded"; else -> "Download cancelled" }
                } ?: "Download stopped"
                CUSTOM -> if (completed.get()) "Model downloaded" else runtime.models.customDownloadState.value?.errorMessage ?: "Download cancelled"
                else -> runtime.updates.state.value.let {
                    it.errorMessage ?: when (it.status) {
                        is com.example.update.AppUpdateState.ReadyToInstall -> "Update verified. Open the app to install."
                        is com.example.update.AppUpdateState.HotPatchApplied -> "Quick update applied"
                        else -> "Update download stopped"
                    }
                }
            }
            running.remove(key)
            postResult(message)
            if (running.isEmpty()) stopSelf(lastStartId) else updateProgress()
        }
        updateProgress()
        return START_NOT_STICKY
    }

    private fun cancelTransfers() {
        running.keys.toList().forEach { key ->
            when {
                key.startsWith("model:") -> runtime.models.cancelDownload(key.removePrefix("model:"))
                key == "custom" -> runtime.models.cancelCustomUrlDownload()
                key == "update" -> runtime.updates.cancelDownload()
            }
        }
        stopIfIdle()
    }

    private fun stopIfIdle() {
        if (running.isEmpty()) stopSelf(lastStartId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        postResult("Android stopped downloads after the background time limit. Retry in the app.")
        cancelTransfers()
        stopSelf()
    }

    private fun updateProgress() {
        val model = runtime.models.states.value.values.firstOrNull { it.isDownloading }
            ?: runtime.models.customDownloadState.value?.takeIf { it.isDownloading }
        val update = runtime.updates.state.value
        val (label, progress) = when {
            running.size > 1 -> "${running.size} downloads in progress" to null
            model != null -> "Downloading ${model.modelId}" to if (model.totalBytes > 0) (model.progressFraction * 100).toInt() else null
            update.isDownloading -> update.statusMessage to if (update.downloadProgressKnown) (update.downloadProgress * 100).toInt() else null
            else -> "Preparing download…" to null
        }
        try { NotificationManagerCompat.from(this).notify(FOREGROUND_ID, notification(label, progress, true)) }
        catch (_: SecurityException) { /* Foreground service remains visible in system task manager. */ }
    }

    private fun notification(text: String, progress: Int?, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 0, Intent(this, DownloadService::class.java).setAction(CANCEL_ALL), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.example.R.drawable.ic_notification_logo)
            .setColor(0xFF0F172A.toInt())
            .setContentTitle("A.C.A.S downloads").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setOngoing(ongoing).setOnlyAlertOnce(ongoing)
        if (ongoing) builder.setProgress(100, progress ?: 0, progress == null)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel downloads", cancel)
        else builder.setAutoCancel(true)
        return builder.build()
    }

    private fun postResult(message: String) {
        try { NotificationManagerCompat.from(this).notify(sequence++, notification(message, null, false)) }
        catch (_: SecurityException) { }
    }

    override fun onDestroy() {
        if (running.isNotEmpty()) cancelTransfers()
        serviceScope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "acas_downloads"
        private const val FOREGROUND_ID = 7701
        const val MODEL = "com.example.download.MODEL"
        const val CUSTOM = "com.example.download.CUSTOM"
        const val APK = "com.example.download.APK"
        const val OTA = "com.example.download.OTA"
        private const val CANCEL_ALL = "com.example.download.CANCEL_ALL"
        fun start(context: Context, action: String, id: String = "", url: String = "") {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(action).putExtra("id", id).putExtra("url", url)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: RuntimeException) {
                if (Build.VERSION.SDK_INT >= 31 && e is android.app.ForegroundServiceStartNotAllowedException) {
                    throw IllegalStateException(
                        "Android blocked starting a background download (try bringing the app to the foreground or waiting if the 6-hour dataSync limit was reached).",
                        e
                    )
                }
                throw e
            }
        }
    }
}

/** Deduplication key for a start request; empty when the request is not a runnable download. */
internal fun downloadJobKey(action: String?, id: String): String = when (action) {
    DownloadService.MODEL -> if (id.isBlank()) "" else "model:$id"
    DownloadService.CUSTOM -> "custom"
    DownloadService.APK, DownloadService.OTA -> "update"
    else -> ""
}

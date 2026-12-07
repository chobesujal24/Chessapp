package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.MainActivity

/** Notifications for events produced by work already running in this process, not a scheduler. */
object AppNotifications {
    const val EXTRA_DESTINATION = "com.example.notifications.DESTINATION"
    const val UPDATE = "update"
    const val REVIEW = "review"
    const val SYNC = "sync"
    private const val UPDATES_CHANNEL = "acas_update_alerts"
    private const val RESULTS_CHANNEL = "acas_task_results"
    private const val PREFS = "acas_notification_history"
    private const val UPDATE_ID = 7800
    private const val REVIEW_ID = 7801
    private const val SYNC_ID = 7802

    fun updateAvailable(context: Context, versionKey: String, title: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this) {
            if (prefs.getString("last_update", null) == versionKey) return
            if (post(context, UPDATES_CHANNEL, UPDATE_ID, UPDATE, title, "Open the app to review the update.")) {
                prefs.edit().putString("last_update", versionKey).apply()
            }
        }
    }

    fun reviewResult(context: Context, success: Boolean) {
        if (!isInBackground()) return
        post(context, RESULTS_CHANNEL, REVIEW_ID, REVIEW,
            if (success) "Game review ready" else "Game review stopped",
            if (success) "Your analysis is ready to explore." else "Open the app to see what happened.")
    }

    fun syncResult(context: Context, count: Int?) {
        if (!isInBackground()) return
        val message = when (count) {
            null -> "Could not fetch games. Open the app to retry."
            0 -> "No supported recent games were found."
            1 -> "1 recent game is ready to import."
            else -> "$count recent games are ready to import."
        }
        post(context, RESULTS_CHANNEL, SYNC_ID, SYNC, "Chess.com sync", message)
    }

    private fun isInBackground() = !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun post(context: Context, channelId: String, id: Int, destination: String, title: String, text: String): Boolean {
        return try {
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 26) {
            val channelName = if (channelId == UPDATES_CHANNEL) "Update availability" else "Review and sync results"
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_DEFAULT)
            )
            if (context.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        if (!manager.areNotificationsEnabled()) return false
        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_DESTINATION, destination)
        val pendingIntent = PendingIntent.getActivity(context, id, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.R.drawable.ic_notification_logo)
            .setColor(0xFF0F172A.toInt())
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        manager.notify(id, notification)
        true
        } catch (_: RuntimeException) {
            // Notifications must never turn a successful check or analysis into a failure.
            false
        }
    }
}

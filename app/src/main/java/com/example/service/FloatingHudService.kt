package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FloatingHudSnapshot(
    val evalText: String = "+0.25",
    val bestMoveSan: String = "e4",
    val bestMoveSpoken: String = "Pawn to e4",
    val maiaReplySan: String = "c5",
    val coachAlert: String = "A.C.A.S Tactical HUD ready.",
    val personaName: String = "GM Vektor",
    val siteName: String = "Live Arena",
    val ghostMode: Boolean = false,
    val isRunning: Boolean = false
)

object LiveHudTelemetryBus {
    private val _snapshot = MutableStateFlow(FloatingHudSnapshot())
    val snapshot: StateFlow<FloatingHudSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (FloatingHudSnapshot) -> FloatingHudSnapshot) {
        _snapshot.update(transform)
    }

    fun setRunning(running: Boolean) {
        _snapshot.update { it.copy(isRunning = running) }
    }
}

class FloatingHudService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayRoot: LinearLayout? = null
    private var headerText: TextView? = null
    private var moveLineText: TextView? = null
    private var coachLineText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundSafely()
        if (Settings.canDrawOverlays(this)) {
            attachOverlayWindow()
            observeTelemetry()
            LiveHudTelemetryBus.setRunning(true)
        } else {
            LiveHudTelemetryBus.setRunning(false)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        LiveHudTelemetryBus.setRunning(false)
        serviceScope.cancel()
        detachOverlayWindow()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val contentPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = Intent(this, FloatingHudService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setColor(0xFF0F172A.toInt())
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(contentPi)
            .addAction(0, "Close HUD", stopPi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "A.C.A.S Tactical Floating HUD",
                NotificationManager.IMPORTANCE_LOW
            )
            mgr?.createNotificationChannel(channel)
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private fun attachOverlayWindow() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                // Fully opaque so site text never bleeds through the card.
                setColor(Color.argb(255, 16, 21, 27))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(16, 185, 129))
            }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = "A.C.A.S HUD  •  +0.25"
            setTextColor(Color.rgb(52, 211, 153))
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerText = titleView

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.rgb(248, 113, 113))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(10), dp(2), dp(4), dp(2))
            setOnClickListener { stopSelf() }
        }

        topRow.addView(titleView)
        topRow.addView(closeBtn)

        val moveView = TextView(this).apply {
            text = "Best: e4  •  Maia: c5"
            setTextColor(Color.rgb(241, 245, 249))
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(0, dp(4), 0, dp(2))
        }
        moveLineText = moveView

        val coachView = TextView(this).apply {
            text = "GM Vektor: Tactical overlay synced."
            setTextColor(Color.rgb(148, 163, 184))
            textSize = 11f
            maxLines = 2
        }
        coachLineText = coachView

        container.addView(topRow)
        container.addView(moveView)
        container.addView(coachView)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            dp(250),
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            // Docked below the typical in-app bar + site header so Chess.com /
            // Lichess menu, search and sign-in controls stay reachable.
            y = dp(156)
        }
        layoutParams = params

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _: View, event: MotionEvent ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dm = resources.displayMetrics
                    val viewW = if (container.width > 0) container.width else dp(250)
                    val viewH = if (container.height > 0) container.height else dp(80)
                    val maxX = (dm.widthPixels - viewW).coerceAtLeast(0)
                    val maxY = (dm.heightPixels - viewH).coerceAtLeast(0)
                    params.x = (initialX + (event.rawX - initialTouchX).toInt()).coerceIn(0, maxX)
                    params.y = (initialY + (event.rawY - initialTouchY).toInt()).coerceIn(0, maxY)
                    try {
                        windowManager?.updateViewLayout(container, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        overlayRoot = container
        try {
            windowManager?.addView(container, params)
        } catch (_: Exception) {
            overlayRoot = null
        }
    }

    private fun observeTelemetry() {
        serviceScope.launch {
            LiveHudTelemetryBus.snapshot.collect { snap ->
                val root = overlayRoot ?: return@collect
                root.alpha = if (snap.ghostMode) 0.35f else 1.0f
                headerText?.text = "A.C.A.S • ${snap.siteName} • ${snap.evalText}"
                moveLineText?.text = if (snap.ghostMode) {
                    "Ghost Mode Active (Audio Alerts Only)"
                } else {
                    "Best: ${snap.bestMoveSan}  •  Maia: ${snap.maiaReplySan.ifBlank { "—" }}"
                }
                coachLineText?.text = "${snap.personaName}: ${snap.coachAlert}"
            }
        }
    }

    private fun detachOverlayWindow() {
        overlayRoot?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        overlayRoot = null
    }

    companion object {
        private const val CHANNEL_ID = "acas_floating_hud_channel"
        private const val NOTIFICATION_ID = 4109
        const val ACTION_STOP = "com.example.service.ACTION_STOP_FLOATING_HUD"

        fun start(context: Context) {
            val intent = Intent(context, FloatingHudService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingHudService::class.java))
        }
    }
}

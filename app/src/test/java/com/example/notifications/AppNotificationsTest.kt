package com.example.notifications

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppNotificationsTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        context.getSharedPreferences("acas_notification_history", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun updateIsDeduplicatedAndOpensUpdateScreen() {
        AppNotifications.updateAvailable(context, "apk:42", "App update available")
        val shadow = shadowOf(manager)
        assertEquals(1, shadow.allNotifications.size)
        val notification = shadow.allNotifications.single()
        assertEquals(AppNotifications.UPDATE,
            shadowOf(notification.contentIntent).savedIntent.getStringExtra(AppNotifications.EXTRA_DESTINATION))
        manager.cancelAll()
        AppNotifications.updateAvailable(context, "apk:42", "App update available")
        assertTrue(shadow.allNotifications.isEmpty())
        AppNotifications.updateAvailable(context, "apk:43", "App update available")
        assertEquals(1, shadow.allNotifications.size)
    }

    @Test fun quickUpdateVersionIsDistinctFromApkVersion() {
        AppNotifications.updateAvailable(context, "apk:42", "App update available")
        manager.cancelAll()
        AppNotifications.updateAvailable(context, "ota:42", "Quick update available")
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }
}

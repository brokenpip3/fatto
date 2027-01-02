package com.brokenpip3.fatto

import android.content.ActivityNotFoundException
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.brokenpip3.fatto.notification.DailyStore
import com.brokenpip3.fatto.notification.NotificationStorageException
import com.brokenpip3.fatto.ui.settings.launchNotificationSettings
import com.brokenpip3.fatto.worker.reconcileBroadcast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFailureTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun failedWritesDistinguishStateFromDiagnostics() {
        val prefs = context.getSharedPreferences("daily_failure_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = DailyStore(prefs) { false }
        assertFalse(store.record("Test"))
        assertFalse(store.clear())
        assertThrows(NotificationStorageException::class.java) { store.beginAttempt(123, 0) }
        assertThrows(NotificationStorageException::class.java) { store.record("Scheduled", true) }
        assertFalse(prefs.contains("started"))
    }

    @Test fun receiverFinishesOnceOnFailureAndPropagatesCancellation() {
        var finished = 0
        runBlocking { reconcileBroadcast({ finished++ }) { error("Unavailable") } }
        assertEquals(1, finished)
        assertThrows(CancellationException::class.java) {
            runBlocking { reconcileBroadcast({ finished++ }) { throw CancellationException() } }
        }
        assertEquals(2, finished)
    }

    @Test fun settingsFallbackOrderAndExhaustion() {
        val attempts = mutableListOf<String?>()
        val opened =
            launchNotificationSettings(context.packageName, true) {
                attempts.add(it.action)
                when (it.action) {
                    Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS -> throw ActivityNotFoundException()
                    Settings.ACTION_APP_NOTIFICATION_SETTINGS -> throw SecurityException()
                }
            }
        assertTrue(opened)
        assertEquals(
            listOf(
                Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS,
                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            ),
            attempts,
        )
        assertFalse(launchNotificationSettings(context.packageName, false) { throw ActivityNotFoundException() })
    }
}

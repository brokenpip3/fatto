package com.brokenpip3.fatto

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.rule.GrantPermissionRule
import androidx.work.WorkManager
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.notification.DailyNotificationScheduler
import com.brokenpip3.fatto.notification.DailyStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.ZonedDateTime

class DailyNotificationSchedulerTest {
    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.POST_NOTIFICATIONS)

    @Test fun repeatedReconciliationAndManualTestPreserveEligibility() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsRepositoryImpl(context)
        val enabled = settings.getDailyNotificationsEnabled()
        val hour = settings.getNotificationHour()
        val scheduler = DailyNotificationScheduler(context)
        val manager = WorkManager.getInstance(context)
        val notifications = context.getSystemService(NotificationManager::class.java)

        fun active() = manager.getWorkInfosForUniqueWork(DailyNotificationScheduler.NAME).get().filterNot { it.state.isFinished }
        runBlocking {
            try {
                settings.setDailyNotificationsEnabled(false)
                assertTrue(scheduler.reconcile())
                assertTrue(active().isEmpty())
                settings.setNotificationHour(ZonedDateTime.now().plusHours(2).hour)
                settings.setDailyNotificationsEnabled(true)
                assertTrue(scheduler.reconcile())
                val first = active().single()
                assertEquals(DailyStore(context).prefs.getLong("target", 0), first.nextScheduleTimeMillis)
                assertTrue(scheduler.reconcile())
                assertEquals("Submitted to Android", scheduler.manual(true))
                val second = active().single()
                assertEquals(first.id, second.id)
                assertEquals(first.nextScheduleTimeMillis, second.nextScheduleTimeMillis)
                assertTrue(notifications.activeNotifications.any { it.tag == "daily_test" })
            } finally {
                notifications.cancel("daily_test", 1)
                settings.setNotificationHour(hour)
                settings.setDailyNotificationsEnabled(enabled)
                scheduler.reconcile()
            }
        }
    }
}

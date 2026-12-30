package com.brokenpip3.fatto.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.brokenpip3.fatto.MainActivity
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.TaskRepository
import com.brokenpip3.fatto.data.model.Task
import kotlinx.coroutines.CancellationException

internal data class Submission(
    val outcome: String,
    val selected: Int? = null,
    val children: Int = 0,
    val summary: Boolean = false,
)

internal class DailyNotificationDelivery(private val applicationContext: Context) {
    private val channelId = "daily_summaries"
    private val manager = NotificationManagerCompat.from(applicationContext)
    val permission get() =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    val enabled get() = manager.areNotificationsEnabled()
    val importance get() = manager.getNotificationChannel(channelId)?.importance

    fun blocked(): String? =
        when {
            !permission -> "Permission denied"
            !enabled -> "App notifications disabled"
            importance == NotificationManager.IMPORTANCE_NONE -> "Daily channel disabled"
            else -> null
        }

    fun hasSummarySince(start: Long) =
        manager.activeNotifications.any {
            it.id == NotificationNavigation.SUMMARY_NOTIFICATION_ID && it.tag == null && it.postTime >= start
        }

    @Suppress("ReturnCount")
    suspend fun run(
        test: Boolean,
        recovering: Boolean,
        canPost: () -> Boolean,
    ): Submission {
        blocked()?.let { return Submission(it) }
        manager.createNotificationChannel(NotificationChannel(channelId, "Daily Summaries", NotificationManager.IMPORTANCE_DEFAULT))
        if (test) {
            val message =
                NotificationCompat.Builder(applicationContext, channelId)
                    .setSmallIcon(com.brokenpip3.fatto.R.mipmap.ic_launcher)
                    .setContentTitle("Fatto test notification")
                    .setContentText("Daily notifications use this channel.")
                    .setAutoCancel(true)
                    .build()
            manager.notify("daily_test", 1, message)
            return Submission("Submitted to Android")
        }
        val settings = SettingsRepositoryImpl(applicationContext)
        val repository =
            try {
                TaskRepository(applicationContext, settings).also { it.init() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return Submission("Database error")
            }
        if (!settings.getDailyNotificationsEnabled() || !canPost()) return Submission("Schedule changed")
        blocked()?.let { return Submission(it) }
        val tasks =
            com.brokenpip3.fatto.data.DailyTaskSelector.select(
                repository.tasks.value, settings.getIncludeDueToday(), settings.getIncludeScheduledToday(),
                settings.getIncludeOverdue(), java.time.Instant.now(), java.time.ZoneId.systemDefault(),
            )
        return if (tasks.isEmpty()) Submission("No matching tasks", 0) else showNotifications(tasks, recovering)
    }

    @Suppress("ReturnCount")
    private fun showNotifications(
        tasks: List<Task>,
        recovering: Boolean,
    ): Submission {
        var sent = 0
        val groupKey = "com.brokenpip3.fatto.TASKS"
        // Individual Task Notifications
        tasks.forEach { task ->
            val notificationTag = NotificationNavigation.notificationTag(task.uuid)
            val builder =
                NotificationCompat.Builder(applicationContext, channelId)
                    .setSmallIcon(com.brokenpip3.fatto.R.mipmap.ic_launcher)
                    .setContentTitle("Task Reminder")
                    .setContentText(task.description)
                    .setOnlyAlertOnce(recovering)
                    .setGroup(groupKey)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(getTaskPendingIntent(task.uuid))
                    .addAction(
                        com.brokenpip3.fatto.R.mipmap.ic_launcher,
                        "Done",
                        getCompleteTaskPendingIntent(task.uuid),
                    )
                    .setAutoCancel(true)

            try {
                manager.notify(notificationTag, NotificationNavigation.TASK_NOTIFICATION_ID, builder.build())
                sent++
            } catch (_: SecurityException) {
                return Submission(if (sent == 0) "Permission denied" else "Partial submission", tasks.size, sent)
            } catch (_: RuntimeException) {
                return Submission(if (sent == 0) "Posting failed" else "Partial submission", tasks.size, sent)
            }
        }

        // Group Summary Notification
        val summaryBuilder =
            NotificationCompat.Builder(applicationContext, channelId)
                .setSmallIcon(com.brokenpip3.fatto.R.mipmap.ic_launcher)
                .setContentTitle("Daily Summary")
                .setContentText("You have ${tasks.size} tasks for today")
                .setOnlyAlertOnce(recovering)
                .setGroup(groupKey)
                .setGroupSummary(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(getSummaryPendingIntent())
                .setAutoCancel(true)

        try {
            manager.notify(NotificationNavigation.SUMMARY_NOTIFICATION_ID, summaryBuilder.build())
            return Submission("Submitted to Android", tasks.size, sent, true)
        } catch (_: RuntimeException) {
            return Submission("Partial submission", tasks.size, sent)
        }
    }

    private fun getSummaryPendingIntent(): PendingIntent {
        val intent =
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                data = Uri.parse("fatto://notification/summary")
            }
        return PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun getTaskPendingIntent(uuid: String): PendingIntent {
        val intent =
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                data = Uri.parse("fatto://notification/task/$uuid")
                putExtra(NotificationNavigation.EXTRA_TASK_UUID, uuid)
            }
        return PendingIntent.getActivity(
            applicationContext,
            NotificationNavigation.TASK_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun getCompleteTaskPendingIntent(uuid: String): PendingIntent {
        val intent =
            Intent(applicationContext, CompleteTaskNotificationReceiver::class.java).apply {
                action = NotificationNavigation.ACTION_COMPLETE_TASK
                data = Uri.parse("fatto://notification/task/$uuid/complete")
                putExtra(NotificationNavigation.EXTRA_TASK_UUID, uuid)
            }
        return PendingIntent.getBroadcast(
            applicationContext,
            NotificationNavigation.TASK_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

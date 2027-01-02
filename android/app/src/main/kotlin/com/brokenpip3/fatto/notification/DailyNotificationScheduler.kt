package com.brokenpip3.fatto.notification

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.worker.DailyNotificationWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class DailyNotificationScheduler(context: Context) {
    companion object {
        const val NAME = "DailyNotificationWork"
        private val scheduleLock = Mutex()
        private val deliveryLock = Mutex()
    }

    private val app = context.applicationContext
    private val store = DailyStore(app)
    private val prefs = store.prefs
    private val delivery = DailyNotificationDelivery(app)
    private val work get() = WorkManager.getInstance(app)
    private val settings by lazy { SettingsRepositoryImpl(app) }

    suspend fun reconcile() =
        withContext(Dispatchers.IO) {
            scheduleLock.withLock { schedule(null) }
        }

    private fun schedule(worker: UUID?): Boolean =
        try {
            val target = refresh()
            if (target == null) {
                work.cancelUniqueWork(NAME).result.get()
            } else {
                enqueue(worker, target)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            store.record("${ZonedDateTime.now()} · Scheduling error")
            false
        }

    private fun enqueue(
        worker: UUID?,
        target: Long,
    ) {
        val request =
            PeriodicWorkRequestBuilder<DailyNotificationWorker>(24, TimeUnit.HOURS)
                .setNextScheduleTimeOverride(target)
        if (worker != null) {
            work.updateWork(request.setId(worker).build()).get()
        } else {
            val current = work.getWorkInfosForUniqueWork(NAME).get().firstOrNull { !it.state.isFinished }
            if (current?.nextScheduleTimeMillis != target) {
                work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request.build()).result.get()
            }
        }
    }

    // Keep the intended occurrence distinct from temporary retry and permission delays.
    private fun refresh(): Long? {
        val now = ZonedDateTime.now()
        val hour = settings.getNotificationHour()
        val oldHour = prefs.getInt("hour", -1)
        if (!settings.getDailyNotificationsEnabled()) {
            store.saveState(
                prefs.edit().remove("hour").remove("target").remove("retry").remove("blocked")
                    .remove("attempt").remove("started").remove("recovering"),
            )
            return null
        }
        val old = prefs.getLong("target", 0)
        val oldDate = Instant.ofEpochMilli(old).atZone(now.zone).toLocalDate()
        val pending = oldHour == hour && old > 0 && !oldDate.isAfter(now.toLocalDate())
        val target = dailyTarget(now, hour, pending, store.completed)
        val millis = target.toInstant().toEpochMilli()
        if (millis != old || oldHour != hour) {
            store.saveState(
                prefs.edit().putInt("hour", hour).putLong("target", millis)
                    .remove("blocked").remove("retry").remove("attempt").remove("started").remove("recovering"),
            )
        }
        return if (prefs.getBoolean("blocked", false) && delivery.blocked() != null) {
            target.toLocalDate().plusDays(1).atTime(hour, 0).atZone(now.zone).toInstant().toEpochMilli()
        } else {
            maxOf(millis, prefs.getLong("retry", 0))
        }
    }

    suspend fun runScheduled(id: UUID): Boolean =
        withContext(Dispatchers.IO) {
            deliveryLock.withLock {
                val occurrence =
                    scheduleLock.withLock {
                        val due = refresh()
                        if (due != null && due <= System.currentTimeMillis()) {
                            Instant.ofEpochMilli(prefs.getLong("target", due)).atZone(ZonedDateTime.now().zone)
                        } else {
                            null
                        }
                    }
                if (occurrence != null) attempt(occurrence, false)
                scheduleLock.withLock { schedule(id) }
            }
        }

    suspend fun manual(test: Boolean): String =
        withContext(Dispatchers.IO) {
            deliveryLock.withLock { attempt(null, test) }
        }

    private suspend fun attempt(
        occurrence: ZonedDateTime?,
        test: Boolean,
    ): String {
        val target = occurrence?.toInstant()?.toEpochMilli()
        val start = ZonedDateTime.now()
        val millis = start.toInstant().toEpochMilli()
        val previous = prefs.getLong("started", 0)
        val hour = prefs.getInt("hour", -1)

        fun current() =
            target == null ||
                (
                    occurrence.zone == start.zone &&
                        occurrence.toLocalDate() == start.toLocalDate() &&
                        prefs.getLong("target", 0) == target &&
                        settings.getNotificationHour() == hour &&
                        settings.getDailyNotificationsEnabled() &&
                        ZonedDateTime.now().toLocalDate() == start.toLocalDate() &&
                        ZonedDateTime.now().zone == start.zone
                )

        fun preparePost(): Boolean {
            val valid = current()
            if (valid && target != null) store.beginAttempt(millis, previous)
            return valid
        }

        val result =
            try {
                if (target != null && previous != 0L && delivery.hasSummarySince(previous)) {
                    Submission("Already submitted", summary = true)
                } else if (target != null && previous != 0L && prefs.getBoolean("recovering", false)) {
                    Submission("Interrupted twice")
                } else {
                    delivery.run(test, target != null && previous != 0L, ::preparePost)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NotificationStorageException) {
                store.record("$start · Could not save notification attempt")
                throw e
            } catch (_: SecurityException) {
                Submission("Permission denied")
            } catch (_: Exception) {
                Submission("Posting failed")
            }
        val source =
            when {
                test -> "Test"
                target == null -> "Manual summary"
                else -> "Scheduled"
            }
        val event =
            buildString {
                appendLine("$source · $start")
                if (target != null) {
                    appendLine("Expected ${Instant.ofEpochMilli(target).atZone(start.zone)}")
                    appendLine("Delay ${(millis - target) / 1000} s · Retry ${prefs.getInt("attempt", 0)}")
                }
                result.selected?.let { appendLine("Matched $it · Submitted ${result.children} · Summary ${result.summary}") }
                append(result.outcome)
            }
        val stored =
            scheduleLock.withLock {
                store.record(event, target != null) {
                    if (target != null && current()) {
                        remove("started")
                        remove("recovering")
                        val retry = prefs.getInt("attempt", 0)
                        val next = ZonedDateTime.now().plusMinutes(15L * (retry + 1))
                        when {
                            result.outcome == "Database error" && retry < 2 && next.toLocalDate() == start.toLocalDate() -> {
                                putInt("attempt", retry + 1)
                                putLong("retry", next.toInstant().toEpochMilli())
                            }
                            result.outcome == delivery.blocked() -> putBoolean("blocked", true)
                            result.outcome != "Schedule changed" -> {
                                val dates = (store.completed + start.toLocalDate()).sorted().takeLast(7)
                                putStringSet("completed", dates.map { it.toString() }.toSet())
                            }
                        }
                    }
                }
            }
        return if (stored) result.outcome else "${result.outcome} · History could not be saved"
    }
}

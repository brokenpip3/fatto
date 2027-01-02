package com.brokenpip3.fatto.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.brokenpip3.fatto.notification.DailyNotificationScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DailyNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val scheduled =
            try {
                DailyNotificationScheduler(applicationContext).runScheduled(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        return if (!scheduled && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

class DailyNotificationTimeReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            reconcileBroadcast(pending::finish) { DailyNotificationScheduler(app).reconcile() }
        }
    }
}

internal suspend fun reconcileBroadcast(
    finish: () -> Unit,
    reconcile: suspend () -> Unit,
) {
    try {
        reconcile()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("DailyNotifications", "Could not reconcile after broadcast: ${e.javaClass.simpleName}")
    } finally {
        finish()
    }
}

package com.brokenpip3.fatto.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                DailyNotificationScheduler(context).reconcile()
            } finally {
                pending.finish()
            }
        }
    }
}

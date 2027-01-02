package com.brokenpip3.fatto.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.brokenpip3.fatto.BuildConfig
import com.brokenpip3.fatto.data.SettingsRepository
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.SyncDiagnosticEvent
import com.brokenpip3.fatto.data.SyncDiagnosticsFormatter
import com.brokenpip3.fatto.data.SyncDiagnosticsRepositoryImpl
import com.brokenpip3.fatto.data.Syncer
import com.brokenpip3.fatto.data.TaskDatabaseCoordinator
import com.brokenpip3.fatto.widget.WidgetRefreshReceiver
import kotlinx.coroutines.CancellationException
import uniffi.taskchampion_android.ReplicaWrapper
import java.io.File

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val settingsRepository = SettingsRepositoryImpl(applicationContext)
        if (settingsRepository.backgroundSyncIntervalMinutes.value == 0 || !settingsRepository.hasCredentials()) {
            return Result.success()
        }

        val started = System.nanoTime()

        fun elapsed() = (System.nanoTime() - started) / 1_000_000L
        return try {
            val path = File(applicationContext.filesDir, "taskchampion").absolutePath
            TaskDatabaseCoordinator.withDatabase(path) {
                val replica = ReplicaWrapper.newOnDisk(path)
                try {
                    Log.d("SyncWorker", "Starting background sync...")
                    Syncer.sync(replica, settingsRepository)
                    val diagnostics = replica.recurrenceDiagnostics()
                    SyncDiagnosticsRepositoryImpl(applicationContext).append(
                        SyncDiagnosticEvent(
                            timestampEpochMillis = System.currentTimeMillis(),
                            stage = "background_recurrence",
                            outcome = if (diagnostics.isEmpty()) "success" else "needs_attention",
                            summary =
                                if (diagnostics.isEmpty()) {
                                    "Sync completed; recurrence metadata is consistent."
                                } else {
                                    "Sync completed with ${diagnostics.size} recurrence diagnostics: ${diagnostics.map {
                                        it.code
                                    }.distinct().joinToString()}"
                                },
                            serverOrigin = null, elapsedMillis = elapsed(),
                            appVersion = BuildConfig.VERSION_NAME, backend = settingsRepository.getSyncType(),
                        ),
                    )
                } finally {
                    replica.destroy()
                }
            }

            // Task data may have changed: refresh the home-screen widget.
            WidgetRefreshReceiver.sendRefresh(applicationContext)

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = safeSyncError(settingsRepository, e)
            Log.e("SyncWorker", "Background sync failed: $error")
            SyncDiagnosticsRepositoryImpl(applicationContext).append(
                SyncDiagnosticEvent(
                    timestampEpochMillis = System.currentTimeMillis(),
                    stage = "background_sync",
                    outcome = "failed",
                    summary = "Attempt ${runAttemptCount + 1} · Retry requested · $error",
                    serverOrigin = null,
                    elapsedMillis = elapsed(),
                    appVersion = BuildConfig.VERSION_NAME,
                    backend = settingsRepository.getSyncType(),
                ),
            )
            Result.retry()
        } finally {
            com.brokenpip3.fatto.data.calendar.CalendarExportScheduler.request(applicationContext)
        }
    }

    private fun safeSyncError(
        settingsRepository: SettingsRepository,
        error: Exception,
    ): String {
        val serverCredentials = settingsRepository.getCredentials()
        val s3Credentials = settingsRepository.getS3Credentials()
        val sensitiveValues =
            setOfNotNull(
                serverCredentials?.clientId,
                serverCredentials?.secret,
                s3Credentials?.bucket,
                s3Credentials?.accessKeyId,
                s3Credentials?.secretAccessKey,
                s3Credentials?.secret,
            )
        return SyncDiagnosticsFormatter.safeError(error, sensitiveValues)
    }
}

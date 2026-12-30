package com.brokenpip3.fatto.ui.settings

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.brokenpip3.fatto.BuildConfig
import com.brokenpip3.fatto.notification.DailyNotificationDelivery
import com.brokenpip3.fatto.notification.DailyNotificationScheduler
import com.brokenpip3.fatto.notification.DailyStore
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun NotificationDiagnostics(
    enabled: Boolean,
    hour: Int,
) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("NotificationDiagnostics")) {
        Text("Notification diagnostics")
    }
    if (!open) return
    val context = LocalContext.current
    val store = remember { DailyStore(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Loading…") }
    var history by remember { mutableStateOf(store.events) }
    var revision by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { revision++ }
    LaunchedEffect(enabled, hour, revision) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(DailyNotificationScheduler.NAME).collect { infos ->
            status = diagnosticStatus(context, store, infos.firstOrNull { !it.state.isFinished }, enabled, hour)
            history = store.events
        }
    }

    fun runCheck(test: Boolean) {
        busy = true
        scope.launch {
            try {
                result = DailyNotificationScheduler(context).manual(test)
                revision++
            } finally {
                busy = false
            }
        }
    }
    val report = (listOf(status) + history).joinToString("\n\n")
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Notification diagnostics", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
                Text(status, style = MaterialTheme.typography.bodyMedium)
                Text("Android may delay work or hide submitted notifications.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { openSettings(context) }) { Text("Android notification settings") }
                TextButton(enabled = !busy, onClick = { runCheck(true) }) { Text("Send test notification") }
                TextButton(enabled = enabled && !busy, onClick = { runCheck(false) }) { Text("Run daily summary now") }
                Text("Manual summaries update existing task notifications.", style = MaterialTheme.typography.bodySmall)
                if (busy || result.isNotEmpty()) Text(if (busy) "Checking…" else result)
                TextButton(onClick = {
                    val clip = ClipData.newPlainText("Notification diagnostics", report)
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                    result = "Diagnostics copied"
                }) { Text("Copy") }
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                    context.startActivity(Intent.createChooser(send, "Share notification diagnostics"))
                }) { Text("Share") }
                TextButton(enabled = history.isNotEmpty() && !busy, onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { store.clear() }
                        revision++
                        result = ""
                    }
                }) { Text("Clear history") }
                Text("Recent attempts", style = MaterialTheme.typography.titleMedium)
                if (history.isEmpty()) Text("No diagnostics yet")
                history.forEach { event ->
                    Card(Modifier.fillMaxWidth()) {
                        Text(event, Modifier.padding(FattoSpacing.small), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}

private fun diagnosticStatus(
    context: Context,
    store: DailyStore,
    work: WorkInfo?,
    enabled: Boolean,
    hour: Int,
): String {
    val delivery = DailyNotificationDelivery(context)
    val zone = ZoneId.systemDefault()

    fun time(value: Long?) =
        value?.takeIf { it > 0 && it != Long.MAX_VALUE }?.let {
            Instant.ofEpochMilli(it).atZone(zone).toOffsetDateTime().toString()
        } ?: "—"
    val channel =
        when (delivery.importance) {
            null -> "Not created yet"
            NotificationManager.IMPORTANCE_NONE -> "Disabled"
            NotificationManager.IMPORTANCE_DEFAULT -> "Default"
            NotificationManager.IMPORTANCE_LOW -> "Low"
            NotificationManager.IMPORTANCE_MIN -> "Minimum"
            else -> "High"
        }
    return buildString {
        appendLine("Fatto ${BuildConfig.VERSION_NAME} · Android API ${Build.VERSION.SDK_INT}")
        appendLine("Daily summaries ${if (enabled) "on" else "off"} · %02d:00".format(hour))
        appendLine("Time zone $zone")
        appendLine("WorkManager · ${work?.state ?: "Inactive"}")
        appendLine("Intended ${time(store.prefs.getLong("target", 0))}")
        appendLine("Next eligible ${time(work?.nextScheduleTimeMillis)}")
        appendLine("Retry ${time(store.prefs.getLong("retry", 0))}")
        appendLine("Permission ${if (delivery.permission) "allowed" else "denied"}")
        appendLine("App notifications ${if (delivery.enabled) "enabled" else "disabled"}")
        appendLine("Daily channel · $channel")
        appendLine("Last scheduled attempt")
        append(store.prefs.getString("lastScheduled", "None"))
    }
}

private fun openSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    if (DailyNotificationDelivery(context).importance == NotificationManager.IMPORTANCE_NONE) {
        intent.action = Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
        intent.putExtra(Settings.EXTRA_CHANNEL_ID, "daily_summaries")
    }
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    context.startActivity(if (intent.resolveActivity(context.packageManager) != null) intent else fallback)
}

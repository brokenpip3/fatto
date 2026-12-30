package com.brokenpip3.fatto.ui.settings

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.brokenpip3.fatto.BuildConfig
import com.brokenpip3.fatto.notification.DailyNotificationDelivery
import com.brokenpip3.fatto.notification.DailyNotificationScheduler
import com.brokenpip3.fatto.notification.DailyStore
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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
    var status by remember { mutableStateOf<DiagnosticStatus?>(null) }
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
    val report = (listOfNotNull(status?.report) + history).joinToString("\n\n")
    Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier =
                Modifier.padding(horizontal = FattoSpacing.medium).widthIn(max = FattoMetrics.formBodyMaxHeight)
                    .fillMaxWidth().fillMaxHeight(0.92f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(horizontal = FattoSpacing.large, vertical = FattoSpacing.small)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
                ) {
                    DiagnosticsHeader(report, history.isNotEmpty() && !busy, { result = "Diagnostics copied" }) {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.clear() }
                            revision++
                            result = "History cleared"
                        }
                    }
                    val current = status
                    if (current == null) {
                        Text("Loading…")
                    } else {
                        StatusCard(current, enabled)
                        Text("Last scheduled run", style = MaterialTheme.typography.titleMedium)
                        AttemptCard(current.last)
                        Button(
                            onClick = { runCheck(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Default.Notifications, null)
                            Text("Send test notification", Modifier.padding(start = FattoSpacing.small))
                        }
                        OutlinedButton(
                            onClick = { runCheck(false) }, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Default.PlayArrow, null)
                            Text("Run daily summary now", Modifier.padding(start = FattoSpacing.small))
                        }
                        if (busy || result.isNotEmpty()) Text(if (busy) "Checking…" else result)
                        Text("Manual summaries update existing task notifications.", style = MaterialTheme.typography.bodySmall)
                        Panel {
                            Details("Permissions & channel", Icons.Default.Notifications) {
                                current.permissions.forEach { (key, value) -> DetailRow(key, value) }
                                TextButton(onClick = { openSettings(context) }) { Text("Android notification settings") }
                            }
                            HorizontalDivider()
                            Details("Schedule details", Icons.Default.Schedule) {
                                current.schedule.forEach { (key, value) -> DetailRow(key, value) }
                                Text("Android may delay work or hide submitted notifications.", style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                            Details("Recent attempts", Icons.Default.History) {
                                if (history.isEmpty()) Text("No diagnostics yet")
                                history.forEach { event ->
                                    HorizontalDivider()
                                    AttemptDetails(event)
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End)) { Text("Close") }
            }
        }
    }
}

@Composable
private fun DiagnosticsHeader(
    report: String,
    canClear: Boolean,
    copied: () -> Unit,
    clear: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Notification diagnostics", style = MaterialTheme.typography.headlineSmall)
        Row {
            IconButton(onClick = {
                val clip = ClipData.newPlainText("Notification diagnostics", report)
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                copied()
            }, enabled = report.isNotEmpty()) { Icon(Icons.Default.ContentCopy, "Copy") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Share") }, enabled = report.isNotEmpty(), onClick = {
                        menu = false
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                        context.startActivity(Intent.createChooser(send, "Share notification diagnostics"))
                    })
                    DropdownMenuItem(text = { Text("Clear history") }, enabled = canClear, onClick = {
                        menu = false
                        clear()
                    })
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(FattoSpacing.medium), verticalArrangement = Arrangement.spacedBy(FattoSpacing.small), content = content)
    }
}

@Composable
private fun Details(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = FattoMetrics.minTouchTarget).clickable { expanded = !expanded },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Collapse" else "Expand")
    }
    if (expanded) content()
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            Modifier.padding(end = FattoSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

private data class DiagnosticStatus(
    val report: String,
    val next: String,
    val blocked: String?,
    val last: String?,
    val permissions: List<Pair<String, String>>,
    val schedule: List<Pair<String, String>>,
)

private fun readableTime(time: ZonedDateTime): String {
    val today = java.time.LocalDate.now(time.zone)
    val day =
        when (time.toLocalDate()) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> time.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
        }
    return "$day, ${time.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}

@Composable
private fun StatusCard(
    status: DiagnosticStatus,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val blocked = status.blocked
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors =
            CardDefaults.cardColors(
                containerColor = if (blocked != null) colors.errorContainer else colors.primaryContainer,
            ),
    ) {
        Row(
            Modifier.padding(FattoSpacing.large), horizontalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (blocked != null) Icons.Default.Warning else Icons.Default.Schedule, null)
            Column {
                Text(if (blocked != null) "Notifications blocked" else "Next summary", style = MaterialTheme.typography.labelLarge)
                Text(blocked ?: if (enabled) status.next else "Daily summaries off", style = MaterialTheme.typography.titleMedium)
                if (blocked != null) {
                    TextButton(onClick = { openSettings(context) }) { Text("Open Android settings") }
                } else if (enabled) {
                    Text(ZoneId.systemDefault().id, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AttemptCard(event: String?) {
    Panel {
        if (event == null) Text("No scheduled runs yet") else AttemptDetails(event)
    }
}

// Older releases persist the same multiline event used in the diagnostic export.
@Composable
private fun AttemptDetails(event: String) {
    val lines = event.lines()
    val outcome = lines.last()
    val success = outcome == "Submitted to Android" || outcome == "Already submitted"
    val neutral = outcome == "No matching tasks" || outcome == "Schedule changed"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
        val icon =
            when {
                success -> Icons.Default.CheckCircle
                neutral -> Icons.Default.Info
                else -> Icons.Default.Warning
            }
        Icon(icon, null, tint = if (success || neutral) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Text(outcome, style = MaterialTheme.typography.titleSmall)
    }
    if (lines.size == 1) return
    HorizontalDivider()
    lines.dropLast(1).forEach { line ->
        val label = line.substringBefore(" · ")
        when {
            line.startsWith("Expected ") -> DetailRow("Scheduled", displayTime(line.removePrefix("Expected ")))
            line.startsWith("Delay ") -> {
                val seconds = line.substringAfter("Delay ").substringBefore(" s").toLongOrNull()
                val delay =
                    if (seconds != null &&
                        seconds >= 60
                    ) {
                        "${seconds / 60} min"
                    } else {
                        line.substringAfter("Delay ").substringBefore(" · ")
                    }
                DetailRow("Delay", delay)
                if (!line.endsWith("Retry 0")) Text(line.substringAfter(" · "), style = MaterialTheme.typography.bodySmall)
            }
            line.startsWith("Matched ") -> {
                DetailRow("Matching tasks", label.removePrefix("Matched "))
                Text(
                    line.substringAfter(" · ").replace("Summary true", "Summary submitted").replace("Summary false", "No summary"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            else -> DetailRow(if (label == "Scheduled") "Started" else label, displayTime(line.substringAfter(" · ")))
        }
    }
}

private fun displayTime(value: String) = runCatching { readableTime(ZonedDateTime.parse(value)) }.getOrDefault(value)

private fun diagnosticStatus(
    context: Context,
    store: DailyStore,
    work: WorkInfo?,
    enabled: Boolean,
    hour: Int,
): DiagnosticStatus {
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
    val report =
        buildString {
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
    val target = store.prefs.getLong("target", 0)
    val retry = store.prefs.getLong("retry", 0)
    val next =
        when {
            work == null -> "Not scheduled"
            retry > 0 -> "Retry · ${displayTime(time(retry))}"
            target > 0 -> displayTime(time(target))
            else -> "Pending"
        }
    return DiagnosticStatus(
        report, next, delivery.blocked(), store.prefs.getString("lastScheduled", null),
        listOf(
            "Permission" to if (delivery.permission) "Allowed" else "Denied",
            "App notifications" to if (delivery.enabled) "Enabled" else "Disabled",
            "Daily channel" to channel,
        ),
        listOf(
            "Daily hour" to "%02d:00".format(hour),
            "Time zone" to zone.id,
            "WorkManager" to (work?.state?.name ?: "Inactive"),
            "Next eligible" to displayTime(time(work?.nextScheduleTimeMillis)),
            "Retry" to displayTime(time(retry)),
        ),
    )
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

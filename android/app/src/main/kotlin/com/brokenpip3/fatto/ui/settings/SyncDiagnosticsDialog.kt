package com.brokenpip3.fatto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.brokenpip3.fatto.data.SyncDiagnosticEvent
import com.brokenpip3.fatto.data.SyncDiagnosticsFormatter
import com.brokenpip3.fatto.data.SyncType
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun SyncDiagnosticsDialog(
    events: List<SyncDiagnosticEvent>,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier =
                Modifier.padding(horizontal = FattoSpacing.medium).widthIn(max = FattoMetrics.formBodyMaxHeight)
                    .fillMaxWidth().fillMaxHeight(0.92f).testTag("DiagnosticsView"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(horizontal = FattoSpacing.large, vertical = FattoSpacing.small)) {
                DiagnosticsHeader("Sync diagnostics", events.isNotEmpty(), onCopy)
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
                ) {
                    if (events.isEmpty()) {
                        item { Text("No diagnostics yet", style = MaterialTheme.typography.titleMedium) }
                        item { Text("Use Save & Test in sync settings to record a connection test.") }
                    } else {
                        item { Text("Latest event", style = MaterialTheme.typography.titleMedium) }
                        item { DiagnosticEventCard(events.last(), latest = true) }
                        item {
                            Text(
                                "Copied diagnostics include server hostnames. Credentials and URL paths are redacted.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (events.size > 1) {
                            item { Text("Earlier events", style = MaterialTheme.typography.titleMedium) }
                            items(events.asReversed().drop(1)) { DiagnosticEventCard(it, latest = false) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onClear, enabled = events.isNotEmpty(), modifier = Modifier.testTag("ClearDiagnosticsButton")) {
                        Text("Clear history")
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticEventCard(
    raw: SyncDiagnosticEvent,
    latest: Boolean,
) {
    val event = SyncDiagnosticsFormatter.sanitizeEvent(raw)
    val colors = MaterialTheme.colorScheme
    val warning = event.outcome in setOf("failed", "save_failed", "needs_attention")
    val icon =
        when {
            warning -> Icons.Default.Warning
            event.outcome == "success" -> Icons.Default.CheckCircle
            else -> Icons.Default.Info
        }
    val stage =
        when (event.stage) {
            "sync_test" -> "Sync test"
            "background_recurrence" -> "Background recurrence check"
            "background_sync" -> "Background sync"
            "server_config" -> "Server settings"
            "s3_config" -> "S3 settings"
            "validation" -> "Settings validation"
            else -> event.stage.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    val background =
        when {
            latest && warning -> colors.errorContainer
            latest -> colors.primaryContainer
            else -> colors.surface
        }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("DiagnosticEvent"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = background),
    ) {
        Column(Modifier.padding(FattoSpacing.medium), verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
                Icon(icon, null)
                Text("$stage · ${event.outcome.replace('_', ' ')}", style = MaterialTheme.typography.titleMedium)
            }
            Text(event.summary, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            DetailRow("Recorded", readableTime(Instant.ofEpochMilli(event.timestampEpochMillis).atZone(ZoneId.systemDefault())))
            DetailRow("Backend", if (event.backend == SyncType.S3) "S3" else "Sync Server")
            event.serverOrigin?.let { DetailRow("Endpoint", it) }
            event.elapsedMillis?.let { DetailRow("Duration", "$it ms") }
            DetailRow("Fatto version", event.appVersion)
        }
    }
}

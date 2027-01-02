package com.brokenpip3.fatto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@Composable
internal fun DiagnosticsHeader(
    title: String,
    canCopy: Boolean,
    onCopy: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        IconButton(onClick = onCopy, enabled = canCopy) { Icon(Icons.Default.ContentCopy, "Copy") }
    }
}

@Composable
internal fun DetailRow(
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

internal fun readableTime(time: ZonedDateTime): String {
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

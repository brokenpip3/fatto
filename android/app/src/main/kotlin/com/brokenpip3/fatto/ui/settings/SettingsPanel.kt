package com.brokenpip3.fatto.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import com.brokenpip3.fatto.ui.theme.effectiveFontScale

internal enum class SettingsDestination(val label: String, val icon: ImageVector) {
    SYNC("Sync", Icons.Default.Sync),
    TASKRC("Taskrc", Icons.Default.Description),
    DISPLAY("Display", Icons.Default.Monitor),
    NOTIFICATIONS("Notifications", Icons.Default.Notifications),
    CALENDAR("Calendar", Icons.Default.DateRange),
    REVIEW("Review", Icons.Default.Checklist),
    HOOKS("Hooks", Icons.Default.Code),
    BACKUP("Backup", Icons.Default.Backup),
    ABOUT("About", Icons.Default.Info),
}

@Composable
internal fun SettingsPanel(
    scrollState: ScrollState,
    onOpen: (SettingsDestination) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("SettingsPanel")) {
        val fontScale = effectiveFontScale()
        val useList = fontScale >= FattoMetrics.largeFontScale
        val columns =
            when {
                useList -> 1
                maxWidth < 360.dp * fontScale.coerceAtLeast(1f) -> 2
                else -> 3
            }
        val rows = SettingsDestination.entries.chunked(columns)
        val tileHeight =
            maxOf(
                88.dp,
                (maxHeight - FattoSpacing.medium * 2 - FattoSpacing.small * (rows.size - 1)) / rows.size,
            )

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(FattoSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    row.forEach { destination ->
                        Card(
                            onClick = { onOpen(destination) },
                            modifier = Modifier.weight(1f).testTag("SettingsTab${destination.label}"),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        ) {
                            if (useList) {
                                Row(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .heightIn(min = FattoMetrics.largeTouchTarget)
                                            .padding(horizontal = FattoSpacing.medium, vertical = FattoSpacing.small),
                                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SettingsDestinationIcon(destination)
                                    Text(destination.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = tileHeight).padding(FattoSpacing.small),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.small, Alignment.CenterVertically),
                                ) {
                                    SettingsDestinationIcon(destination)
                                    Text(
                                        text = destination.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SettingsDestinationIcon(destination: SettingsDestination) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(Modifier.padding(FattoSpacing.small), contentAlignment = Alignment.Center) {
            Icon(destination.icon, contentDescription = null, modifier = Modifier.size(FattoMetrics.icon))
        }
    }
}

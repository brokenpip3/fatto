package com.brokenpip3.fatto.ui.tasklist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.brokenpip3.fatto.data.model.Task
import com.brokenpip3.fatto.ui.theme.FattoFieldDefaults
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import com.brokenpip3.fatto.ui.theme.FattoStroke
import uniffi.taskchampion_android.IterationBaseline
import uniffi.taskchampion_android.IterationMode
import uniffi.taskchampion_android.StringEdit
import uniffi.taskchampion_android.TaskEditPatch

internal fun Task.iterationBaseline() = IterationBaseline(udas["iter"], udas["iter_type"])

internal fun TaskEditPatch.checkIterationDates(baseline: Task): TaskEditPatch {
    fun check(
        edit: StringEdit,
        key: String,
        displayed: String?,
    ): StringEdit = if (edit == StringEdit.Unchanged) StringEdit.Check(baseline.nativeDates[key] ?: displayed) else edit

    return copy(
        due = check(due, "due", baseline.due),
        wait = check(wait, "wait", baseline.wait),
        scheduled = check(scheduled, "scheduled", baseline.scheduled),
    )
}

internal fun iterationError(
    interval: String?,
    hasMode: Boolean,
    hasAnchor: Boolean,
): String? =
    when {
        interval.isNullOrBlank() -> "Enter an iteration interval."
        !hasMode -> "Choose an iteration mode."
        !hasAnchor -> "Set a due, scheduled, or wait date."
        else -> null
    }

private fun IterationMode.label(): String =
    when (this) {
        IterationMode.FIXED -> "Fixed"
        IterationMode.FIXED_PLUS -> "Fixed+ (skip missed occurrences)"
        IterationMode.CHAINED -> "Chained (from completion)"
    }

@Composable
internal fun IterationFields(
    interval: String,
    mode: IterationMode?,
    rawMode: String?,
    onIntervalChange: (String) -> Unit,
    onModeChange: (IterationMode) -> Unit,
    error: String?,
) {
    var showFrequencies by remember { mutableStateOf(false) }
    var showModes by remember { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(interval.isNotBlank() && interval !in repeatFrequencyPresets) }
    Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
        Box {
            TextButton(
                onClick = { showFrequencies = true },
                modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget).testTag("IterationFrequency"),
            ) {
                val label = if (custom) "Custom" else repeatFrequencyPresets[interval] ?: "Choose frequency"
                Text("Frequency: $label", modifier = Modifier.weight(1f, fill = false))
                RepeatDropdownArrow()
            }
            DropdownMenu(expanded = showFrequencies, onDismissRequest = { showFrequencies = false }) {
                repeatFrequencyPresets.forEach { (value, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        custom = false
                        onIntervalChange(value)
                        showFrequencies = false
                    })
                }
                DropdownMenuItem(text = { Text("Custom") }, onClick = {
                    if (!custom) onIntervalChange("")
                    custom = true
                    showFrequencies = false
                })
            }
        }
        if (custom) {
            TextField(
                value = interval,
                onValueChange = onIntervalChange,
                modifier = Modifier.fillMaxWidth().testTag("IterationInterval"),
                label = { Text("Custom interval") },
                placeholder = { Text("e.g. 2 weeks") },
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = FattoFieldDefaults.filledColors(),
                singleLine = true,
            )
        }
        Box {
            TextButton(
                onClick = { showModes = true },
                modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget).testTag("IterationMode"),
            ) {
                Text("Type: ${mode?.label() ?: rawMode ?: "Choose iteration mode"}", modifier = Modifier.weight(1f, fill = false))
                RepeatDropdownArrow()
            }
            DropdownMenu(expanded = showModes, onDismissRequest = { showModes = false }) {
                IterationMode.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label()) },
                        onClick = {
                            onModeChange(option)
                            showModes = false
                        },
                    )
                }
            }
        }
        if (mode == IterationMode.CHAINED || (mode == null && rawMode == "chained")) {
            Text("The next dates are calculated from completion.", style = MaterialTheme.typography.bodyMedium)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IterationSettingsSheet(
    interval: String,
    mode: IterationMode?,
    rawMode: String?,
    onDismiss: () -> Unit,
    onApply: ((String, IterationMode?) -> Unit)?,
    onStop: (() -> Unit)? = null,
    hasUnsavedTaskChanges: Boolean = false,
) {
    var confirmingStop by rememberSaveable { mutableStateOf(false) }
    var draftInterval by rememberSaveable { mutableStateOf(interval) }
    var draftMode by rememberSaveable { mutableStateOf(mode) }
    val validation = iterationError(draftInterval, draftMode != null || !rawMode.isNullOrBlank(), hasAnchor = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(FattoSpacing.large),
            verticalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
        ) {
            if (confirmingStop && onStop != null) {
                Text("Stop repeating?", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (hasUnsavedTaskChanges) {
                        "The current task will stay open. Unsaved changes in this editor will be discarded."
                    } else {
                        "The current task will stay open as an ordinary task."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { confirmingStop = false }) { Text("Keep repeating") }
                DestructiveRepeatButton("Stop repeating", onStop, modifier = Modifier.testTag("ConfirmStopIteration"))
                return@Column
            }
            Text("Edit iteration", style = MaterialTheme.typography.headlineSmall)
            if (onApply == null) {
                Text(
                    listOfNotNull(interval.takeIf { it.isNotBlank() }, mode?.label() ?: rawMode).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget)) {
                    Text("Close")
                }
            } else {
                IterationFields(
                    draftInterval, draftMode, rawMode,
                    onIntervalChange = { draftInterval = it },
                    onModeChange = { draftMode = it },
                    error = validation.takeIf { draftInterval.isNotBlank() || draftMode != null },
                )
                RepeatSheetActions(
                    onDismiss, enabled = validation == null,
                    onStop = onStop?.let { { confirmingStop = true } },
                ) {
                    onApply(draftInterval, draftMode)
                }
            }
        }
    }
}

@Composable
internal fun DestructiveRepeatButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val errorColor = MaterialTheme.colorScheme.error
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = FattoMetrics.minTouchTarget),
        contentPadding = if (compact) PaddingValues(horizontal = FattoSpacing.small) else ButtonDefaults.ContentPadding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = errorColor),
        border = BorderStroke(FattoStroke.subtle, errorColor),
    ) { Text(label) }
}

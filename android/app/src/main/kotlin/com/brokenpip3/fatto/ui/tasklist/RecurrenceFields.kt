package com.brokenpip3.fatto.ui.tasklist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.brokenpip3.fatto.data.DateTimeUtils
import com.brokenpip3.fatto.data.model.RecurrenceRule
import com.brokenpip3.fatto.ui.theme.FattoFieldDefaults
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import uniffi.taskchampion_android.IterationMode
import java.time.Instant
import java.time.ZoneOffset
import java.util.Calendar

internal val repeatFrequencyPresets: Map<String, String> =
    linkedMapOf(
        "daily" to "Daily", "weekdays" to "Weekdays", "weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly",
    )
private val customInterval = Regex("([0-9]+)(days|weeks|months|years)")

internal fun recurrenceLabel(interval: String?): String =
    when {
        interval == null -> "Repeat"
        interval in repeatFrequencyPresets -> repeatFrequencyPresets.getValue(interval)
        else -> customRecurrenceLabel(interval)
    }

private fun customRecurrenceLabel(interval: String): String {
    val match = customInterval.matchEntire(interval) ?: return interval.ifBlank { "Custom" }
    val number = match.groupValues[1]
    val unit = if (number == "1") match.groupValues[2].dropLast(1) else match.groupValues[2]
    return "Every $number $unit"
}

@Composable
internal fun RepeatControl(
    interval: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iterative: Boolean = false,
) {
    val label = if (iterative) "Iterative" else recurrenceLabel(interval)
    val color = if (iterative || interval != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier.widthIn(min = FattoMetrics.minTouchTarget).semantics(mergeDescendants = true) {
                contentDescription = if (iterative || interval == null) label else "Repeat, $label"
            },
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(FattoMetrics.minTouchTarget).testTag("RepeatControl")) {
            Icon(
                imageVector = if (iterative) Icons.Default.Update else Icons.Default.Repeat,
                contentDescription = null,
                modifier = Modifier.size(FattoMetrics.dateControlIcon),
                tint = color,
            )
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** Edits a local draft; Apply does not mutate the task or series. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrenceFields(
    rule: RecurrenceRule?,
    due: String?,
    onRuleChange: (RecurrenceRule?) -> Unit,
    enabled: Boolean = true,
    allowRecurring: Boolean = true,
    iterationInterval: String = "",
    iterationMode: IterationMode? = null,
    onIterationChange: ((String, IterationMode) -> Unit)? = null,
    firstDayOfWeek: Int = Calendar.MONDAY,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    RepeatControl(
        rule?.interval,
        onClick = { showSettings = true },
        enabled = enabled,
        iterative = iterationMode != null,
    )
    if (showSettings && enabled) {
        RecurrenceSettingsSheet(
            rule, due, allowRecurring, { showSettings = false },
            iterationInterval, iterationMode, firstDayOfWeek,
            onIterationChange?.let { change ->
                { interval, mode ->
                    change(interval, mode)
                    showSettings = false
                }
            },
        ) {
            onRuleChange(it)
            showSettings = false
        }
    }
}

private enum class RepeatType(val label: String) {
    NONE("None"),
    RECURRING("Recurring"),
    ITERATIVE("Iterative"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecurrenceSettingsSheet(
    initial: RecurrenceRule?,
    due: String?,
    allowRecurring: Boolean,
    onDismiss: () -> Unit,
    iterationInterval: String,
    iterationMode: IterationMode?,
    firstDayOfWeek: Int,
    onApplyIteration: ((String, IterationMode) -> Unit)?,
    onApply: (RecurrenceRule?) -> Unit,
) {
    val showTypes = onApplyIteration != null
    var type by rememberSaveable {
        mutableStateOf(
            when {
                onApplyIteration != null && (iterationMode != null || !allowRecurring) -> RepeatType.ITERATIVE
                initial != null -> RepeatType.RECURRING
                else -> RepeatType.NONE
            },
        )
    }
    var draftInterval by rememberSaveable { mutableStateOf(iterationInterval.ifBlank { "weekly" }) }
    var draftMode by rememberSaveable { mutableStateOf(iterationMode ?: IterationMode.FIXED) }
    var draft by rememberSaveable(saver = TaskEditorSavedState.nullableRuleStateSaver) { mutableStateOf(initial) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var unitsExpanded by rememberSaveable { mutableStateOf(false) }
    var datePicker by rememberSaveable { mutableStateOf(false) }
    val match = draft?.interval?.let { customInterval.matchEntire(it) }
    var number by rememberSaveable {
        mutableStateOf(initial?.interval?.let { customInterval.matchEntire(it)?.groupValues?.get(1) }.orEmpty())
    }
    var unit by rememberSaveable {
        mutableStateOf(initial?.interval?.let { customInterval.matchEntire(it)?.groupValues?.get(2) } ?: "days")
    }
    val isCustom = draft != null && draft?.interval !in repeatFrequencyPresets
    val unsupported = isCustom && match == null && draft?.interval == initial?.interval && !draft?.interval.isNullOrBlank()
    val validation = draft?.creationError(due, requireDue = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.testTag("RepeatSettingsSheet"),
    ) {
        if (datePicker) {
            RepeatDatePicker(
                label = "Until",
                timestamp = draft?.until,
                firstDayOfWeek = firstDayOfWeek,
                onCancel = { datePicker = false },
                onSelect = { value ->
                    draft = draft?.copy(until = value)
                    datePicker = false
                },
            )
        } else {
            Column(
                Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(FattoSpacing.large),
                verticalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
            ) {
                Text("Repeat", style = MaterialTheme.typography.headlineSmall)
                if (showTypes) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
                        RepeatType.entries.filter { option ->
                            when (option) {
                                RepeatType.NONE -> true
                                RepeatType.RECURRING -> allowRecurring
                                RepeatType.ITERATIVE -> true
                            }
                        }.forEach { option ->
                            FilterChip(
                                selected = type == option,
                                onClick = {
                                    type = option
                                    if (option == RepeatType.RECURRING && draft == null) draft = RecurrenceRule("weekly")
                                },
                                label = { Text(option.label) },
                                modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget).testTag("RepeatType${option.name}"),
                            )
                        }
                    }
                }
                when (type) {
                    RepeatType.ITERATIVE -> {
                        val iterationValidation = iterationError(draftInterval, hasMode = true, hasAnchor = true)
                        IterationFields(
                            draftInterval, draftMode, rawMode = null,
                            onIntervalChange = { draftInterval = it },
                            onModeChange = { draftMode = it },
                            error = iterationValidation,
                        )
                        RepeatSheetActions(onDismiss, enabled = iterationValidation == null) {
                            onApplyIteration?.invoke(draftInterval, draftMode)
                        }
                        return@Column
                    }
                    RepeatType.NONE ->
                        if (showTypes) {
                            RepeatSheetActions(onDismiss, enabled = true) { onApply(null) }
                            return@Column
                        }
                    RepeatType.RECURRING -> Unit
                }
                Box {
                    TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget)) {
                        val frequency = draft?.let { repeatFrequencyPresets[it.interval] ?: "Custom" } ?: "None"
                        Text("${if (showTypes) "Frequency" else "Repeat"}: $frequency")
                        RepeatDropdownArrow()
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        if (!showTypes) {
                            DropdownMenuItem(text = { Text("None") }, onClick = {
                                draft = null
                                expanded = false
                            })
                        }
                        repeatFrequencyPresets.forEach { (interval, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                draft = RecurrenceRule(interval, draft?.until)
                                expanded = false
                            })
                        }
                        DropdownMenuItem(text = { Text("Custom") }, onClick = {
                            draft = RecurrenceRule(number + unit, draft?.until)
                            expanded = false
                        })
                    }
                }
                if (isCustom) {
                    if (unsupported) {
                        Text("Imported rule: ${draft?.interval}", style = MaterialTheme.typography.bodyMedium)
                        Text("Choose a supported repeat rule to change these settings.", style = MaterialTheme.typography.bodyMedium)
                    }
                    TextField(
                        value = number,
                        onValueChange = {
                            number = it
                            draft = RecurrenceRule(number + unit, draft?.until)
                        },
                        label = { Text("Repeat every") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("RecurrenceIntervalInput"),
                        colors = FattoFieldDefaults.filledColors(),
                    )
                    Box {
                        TextButton(onClick = { unitsExpanded = true }) { Text(unit.replaceFirstChar { it.uppercase() }) }
                        DropdownMenu(expanded = unitsExpanded, onDismissRequest = { unitsExpanded = false }) {
                            listOf("days", "weeks", "months", "years").forEach { value ->
                                DropdownMenuItem(text = { Text(value.replaceFirstChar { it.uppercase() }) }, onClick = {
                                    unit = value
                                    draft = RecurrenceRule(number + unit, draft?.until)
                                    unitsExpanded = false
                                })
                            }
                        }
                    }
                }
                if (draft != null) {
                    RepeatDateButton("Until", draft?.until) { datePicker = true }
                    if (draft?.until != null) TextButton(onClick = { draft = draft?.copy(until = null) }) { Text("Clear Until") }
                    Text(
                        "Future occurrences appear after Taskwarrior generates and syncs them.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (validation != null) {
                        Text(
                            validation,
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                RepeatSheetActions(
                    onDismiss, enabled = draft == null || validation == null,
                ) {
                    onApply(draft)
                }
            }
        }
    }
}

@Composable
internal fun RepeatDropdownArrow() {
    Icon(
        Icons.Default.KeyboardArrowDown,
        contentDescription = null,
        modifier = Modifier.padding(start = FattoSpacing.small).size(FattoMetrics.smallIcon),
    )
}

@Composable
private fun RepeatDateButton(
    label: String,
    timestamp: String?,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget)) {
        Icon(Icons.Default.Event, contentDescription = null, modifier = Modifier.size(FattoMetrics.smallIcon))
        Text(
            "$label: ${DateTimeUtils.parseToInstant(timestamp)?.atZone(ZoneOffset.UTC)?.toLocalDate() ?: "Select date"}",
            modifier = Modifier.padding(start = FattoSpacing.small),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepeatDatePicker(
    label: String,
    timestamp: String?,
    firstDayOfWeek: Int,
    onCancel: () -> Unit,
    onSelect: (String) -> Unit,
    onClear: (() -> Unit)? = null,
) {
    val instant = DateTimeUtils.parseToInstant(timestamp)
    val standardYears = DatePickerDefaults.YearRange
    val year = instant?.atZone(ZoneOffset.UTC)?.year
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = instant?.toEpochMilli(),
            yearRange = minOf(year ?: standardYears.first, standardYears.first)..maxOf(year ?: standardYears.last, standardYears.last),
        )
    Column(Modifier.fillMaxWidth().imePadding()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(label, modifier = Modifier.padding(horizontal = FattoSpacing.large), style = MaterialTheme.typography.headlineSmall)
            TaskDateCalendar(state, firstDayOfWeek, compactHeader = true)
        }
        Column(Modifier.padding(FattoSpacing.medium)) {
            RepeatSheetActions(onCancel, enabled = state.selectedDateMillis != null, applyLabel = "OK", onClear = onClear) {
                state.selectedDateMillis?.let { onSelect(Instant.ofEpochMilli(it).toString()) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeatSheetActions(
    onCancel: () -> Unit,
    enabled: Boolean,
    applyLabel: String = "Apply",
    onClear: (() -> Unit)? = null,
    onStop: (() -> Unit)? = null,
    onApply: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small, Alignment.End),
    ) {
        if (onStop != null) DestructiveRepeatButton("Stop", onStop, compact = true)
        if (onClear != null) {
            TextButton(onClick = onClear, modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget)) { Text("Clear") }
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget).testTag("RepeatSheetCancel"),
        ) {
            Text("Cancel")
        }
        Button(onClick = onApply, enabled = enabled, modifier = Modifier.heightIn(min = FattoMetrics.minTouchTarget)) {
            Text(applyLabel)
        }
    }
}

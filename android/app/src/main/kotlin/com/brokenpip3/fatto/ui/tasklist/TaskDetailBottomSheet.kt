package com.brokenpip3.fatto.ui.tasklist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brokenpip3.fatto.data.TaskDateTime
import com.brokenpip3.fatto.data.TaskDateValue
import com.brokenpip3.fatto.data.model.Annotation
import com.brokenpip3.fatto.data.model.INTERNAL_TAGS
import com.brokenpip3.fatto.data.model.RecurrenceRule
import com.brokenpip3.fatto.data.model.Task
import com.brokenpip3.fatto.data.model.TaskEditResult
import com.brokenpip3.fatto.data.model.forField
import com.brokenpip3.fatto.data.model.toEditPatch
import com.brokenpip3.fatto.data.model.visibleUdas
import com.brokenpip3.fatto.data.model.withField
import com.brokenpip3.fatto.ui.common.LinkedTaskText
import com.brokenpip3.fatto.ui.common.ProjectPickerDialog
import com.brokenpip3.fatto.ui.common.TagPickerDialog
import com.brokenpip3.fatto.ui.common.TaskEditorLinks
import com.brokenpip3.fatto.ui.common.TaskPickerDialog
import com.brokenpip3.fatto.ui.common.readableTaskDate
import com.brokenpip3.fatto.ui.theme.FattoFieldDefaults
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import com.brokenpip3.fatto.ui.theme.effectiveFontScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uniffi.taskchampion_android.IterationBaseline
import uniffi.taskchampion_android.IterationEdit
import uniffi.taskchampion_android.IterationMode
import uniffi.taskchampion_android.RecurrenceDiagnostic
import uniffi.taskchampion_android.TaskEditPatch
import uniffi.taskchampion_android.TaskStatus
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@Composable
fun TaskDetailBottomSheet(
    task: Task,
    onDismiss: () -> Unit,
    onSave: suspend (TaskEditPatch) -> TaskEditResult,
    recurrenceDiagnostics: List<RecurrenceDiagnostic> = emptyList(),
    seriesActions: SeriesEditorActions? = null,
    availableProjects: List<String>,
    availableTags: List<String>,
    showInternalTags: Boolean = true,
    autoWaiting: Boolean = false,
    firstDayOfWeek: Int = Calendar.MONDAY,
    onAddAnnotation: (suspend (String, String) -> Annotation)? = null,
    onRemoveAnnotation: (suspend (String, String) -> Unit)? = null,
    allTasks: List<Task> = emptyList(),
    showCompleted: Boolean = true,
    onAddDependencies: suspend (String, List<String>) -> Unit = { _, _ -> },
    onRemoveDependency: suspend (String, String) -> Unit = { _, _ -> },
    onEditIteration: (suspend (TaskEditPatch, IterationBaseline, IterationEdit) -> TaskEditResult)? = null,
) {
    var baseline by rememberSaveable(task.uuid, saver = TaskEditorSavedState.taskStateSaver) { mutableStateOf(task) }
    var saveError by rememberSaveable(task.uuid) { mutableStateOf<String?>(null) }
    var saving by remember(task.uuid) { mutableStateOf(false) }
    var showSeries by rememberSaveable(task.uuid) { mutableStateOf(false) }
    var seriesSaving by remember(task.uuid) { mutableStateOf(false) }
    var seriesDirty by remember(task.uuid) { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable(task.uuid) { mutableStateOf(false) }
    var refreshAfterSave by remember(task.uuid) { mutableStateOf(false) }
    val parentSeries = allTasks.find { it.uuid.equals(task.recurrence?.parent, ignoreCase = true) }
    val largeFontScale = effectiveFontScale() >= 1.5f
    var description by rememberSaveable(baseline) { mutableStateOf(baseline.description) }
    var project by rememberSaveable(baseline) { mutableStateOf(baseline.project ?: "") }
    var tags by rememberSaveable(baseline) { mutableStateOf(baseline.userTags) }
    var due by rememberSaveable(baseline) { mutableStateOf(baseline.due) }
    var wait by rememberSaveable(baseline) { mutableStateOf(baseline.wait) }
    var scheduled by rememberSaveable(baseline) { mutableStateOf(baseline.scheduled) }
    var dateModes by rememberSaveable(baseline, saver = TaskEditorSavedState.modesStateSaver) { mutableStateOf(baseline.dateModes) }
    var explicitDateClears by rememberSaveable(baseline) { mutableStateOf(emptySet<String>()) }
    var start by rememberSaveable(baseline) { mutableStateOf(baseline.start) }
    var priority by rememberSaveable(baseline) { mutableStateOf(baseline.priority) }
    var newTag by rememberSaveable(baseline) { mutableStateOf("") }
    var annotations by rememberSaveable(baseline, saver = TaskEditorSavedState.annotationsStateSaver) {
        mutableStateOf(baseline.annotations)
    }
    var dependencies by rememberSaveable(baseline) { mutableStateOf(baseline.dependencies) }
    var newAnnotation by rememberSaveable(baseline) { mutableStateOf("") }
    var showAnnotations by rememberSaveable(baseline) { mutableStateOf(baseline.annotations.isNotEmpty()) }
    var showDependencies by rememberSaveable(baseline) { mutableStateOf(baseline.dependencies.isNotEmpty()) }
    var showDetails by rememberSaveable(baseline) { mutableStateOf(false) }
    var showBlocking by rememberSaveable(baseline) { mutableStateOf(false) }
    var showBlockedByPicker by rememberSaveable { mutableStateOf(false) }
    var showBlockingPicker by rememberSaveable { mutableStateOf(false) }
    var showProjectPicker by rememberSaveable { mutableStateOf(false) }
    var showTagPicker by rememberSaveable { mutableStateOf(false) }
    var newRecurrence by rememberSaveable(baseline, saver = TaskEditorSavedState.nullableRuleStateSaver) {
        mutableStateOf<RecurrenceRule?>(null)
    }

    val blockingTasks =
        allTasks.filter {
            it.dependencies.contains(task.uuid) && it.status != TaskStatus.Deleted
        }
    // Live flags — the `task` param is a snapshot; recompute from local state + allTasks
    val isBlockedLive =
        dependencies.any { depUuid ->
            allTasks.find { it.uuid == depUuid }?.isOpen == true
        }
    val isBlockingLive = blockingTasks.any { it.isOpen }

    val scope = rememberCoroutineScope()

    val filteredProjects =
        remember(project, availableProjects) {
            if (project.isBlank()) {
                emptyList()
            } else {
                availableProjects.filter { it.contains(project, ignoreCase = true) && it != project }
            }
        }
    val filteredTags =
        remember(newTag, availableTags, tags) {
            if (newTag.isBlank()) {
                emptyList()
            } else {
                availableTags.filter {
                    it.contains(newTag, ignoreCase = true) && !tags.contains(it)
                }
            }
        }

    var activePicker by rememberSaveable { mutableStateOf<DatePickerType?>(null) }
    val visibleTags =
        if (showInternalTags) tags else tags.filterNot { INTERNAL_TAGS.contains(it.uppercase()) }
    val hiddenInternalTags =
        if (showInternalTags) emptyList() else tags.filter { INTERNAL_TAGS.contains(it.uppercase()) }

    val knownIteration = baseline.status == TaskStatus.Iterative
    val iterationBaseline = baseline.iterationBaseline()
    val hasLegacySeries =
        task.isRecurrenceTemplate ||
            task.recurrence?.let {
                listOf(it.recur, it.rtype, it.parent, it.imask, it.mask, it.last, it.template).any { value -> value != null }
            } == true
    val canConvertIteration =
        onEditIteration != null &&
            baseline.status == TaskStatus.Pending &&
            !hasLegacySeries &&
            baseline.end == null &&
            iterationBaseline.interval == null &&
            iterationBaseline.mode == null
    var convertIteration by rememberSaveable(baseline) { mutableStateOf(false) }
    var interval by rememberSaveable(baseline) { mutableStateOf(iterationBaseline.interval.orEmpty()) }
    var iterationMode by rememberSaveable(baseline) { mutableStateOf<IterationMode?>(null) }
    var showIterationSettings by rememberSaveable(baseline) { mutableStateOf(false) }
    val iterationDirty =
        onEditIteration != null &&
            (convertIteration || knownIteration && (interval != iterationBaseline.interval.orEmpty() || iterationMode != null))
    val hasIterationAnchor =
        listOf("due" to due, "scheduled" to scheduled, "wait" to wait).any { (field, date) ->
            date != null || (field !in explicitDateClears && baseline.nativeDates[field] != null)
        }
    val iterationValidation =
        if (iterationDirty) {
            iterationError(interval, iterationMode != null || !iterationBaseline.mode.isNullOrBlank(), hasIterationAnchor)
        } else {
            null
        }

    val saveThen: (() -> Unit) -> Unit = { afterSave ->
        if (!saving && newRecurrence?.creationError(due) == null && iterationValidation == null) {
            saving = true
            val draftRecurrence = newRecurrence
            val iterationEdit =
                if (iterationDirty) {
                    IterationEdit.Set(interval.takeIf { convertIteration || it != iterationBaseline.interval.orEmpty() }, iterationMode)
                } else {
                    null
                }
            scope.launch {
                try {
                    val draft =
                        baseline.copy(
                            description = description,
                            project =
                                if (project ==
                                    baseline.project.orEmpty()
                                ) {
                                    baseline.project
                                } else {
                                    project.trim().takeIf { it.isNotBlank() }
                                },
                            tags = tags,
                            due = due, wait = wait, scheduled = scheduled, start = start,
                            priority = priority, dateModes = dateModes,
                        )
                    // Dependency/annotation controls save independently; do not send
                    // their possibly old local snapshot with an unrelated content edit.
                    val patch = draft.toEditPatch(baseline, autoWaiting, explicitDateClears)
                    val result =
                        when {
                            iterationEdit != null && onEditIteration != null ->
                                onEditIteration(patch.checkIterationDates(baseline), iterationBaseline, iterationEdit)
                            draftRecurrence == null -> onSave(patch)
                            else ->
                                seriesActions?.convert?.invoke(patch, draftRecurrence)
                                    ?: TaskEditResult.Failure("Recurring task conversion is unavailable")
                        }
                    when (result) {
                        TaskEditResult.Success -> {
                            refreshAfterSave = true
                            if (draftRecurrence == null && iterationEdit == null) afterSave() else onDismiss()
                        }
                        is TaskEditResult.Failure -> saveError = result.message
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    saveError = "Could not save task: ${e.message}"
                } finally {
                    saving = false
                }
            }
        }
    }

    val saveAndDismiss: () -> Unit = { saveThen(onDismiss) }

    val latestTask = allTasks.find { it.uuid == task.uuid } ?: task
    val scrollState = rememberScrollState()
    LaunchedEffect(refreshAfterSave, latestTask) {
        if (refreshAfterSave) {
            baseline = latestTask
            refreshAfterSave = false
        }
    }
    val taskDirty =
        description != baseline.description ||
            project != baseline.project.orEmpty() ||
            tags != baseline.userTags ||
            due != baseline.due ||
            wait != baseline.wait ||
            scheduled != baseline.scheduled ||
            start != baseline.start ||
            priority != baseline.priority ||
            newRecurrence != null ||
            iterationDirty ||
            dateModes != baseline.dateModes ||
            explicitDateClears.isNotEmpty()
    val requestClose: () -> Unit = {
        if (!saving && !seriesSaving) {
            if ((hasLegacySeries || newRecurrence != null || iterationDirty) &&
                (taskDirty || seriesDirty)
            ) {
                confirmDiscard = true
            } else {
                saveAndDismiss()
            }
        }
    }

    // `rememberModalBottomSheetState` keys its rememberSaveable on the
    // `confirmValueChange` lambda, so a lambda that captures editor state makes the
    // sheet state be recreated on recomposition and the sheet replays its enter
    // animation. Route the callback through rememberUpdatedState and remember the
    // lambda itself so the sheet state survives recomposition.
    val currentRequestClose by rememberUpdatedState(requestClose)
    val dismissEditor: () -> Unit = remember { { currentRequestClose() } }
    val confirmSheetValueChange =
        remember {
            { target: SheetValue ->
                if (target == SheetValue.Hidden) {
                    dismissEditor()
                    false
                } else {
                    true
                }
            }
        }
    val sheetState =
        androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = confirmSheetValueChange,
        )

    ModalBottomSheet(
        onDismissRequest = dismissEditor,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)) },
    ) {
        if (parentSeries != null && seriesActions != null) {
            RecurrenceTemplateSheet(
                parentSeries, allTasks, onDismiss = { showSeries = false },
                onSave = seriesActions.save, onStop = { seriesActions.stop(parentSeries.uuid) },
                showInternalTags = showInternalTags, embedded = true, visible = showSeries, firstDayOfWeek = firstDayOfWeek,
                onStateChange = { busy, dirty ->
                    seriesSaving = busy
                    seriesDirty = dirty
                },
            )
        }
        if (!showSeries || parentSeries == null) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(FattoSpacing.large)
                        .padding(bottom = FattoSpacing.large)
                        .testTag("TaskDetailBottomSheet"),
                verticalArrangement = Arrangement.spacedBy(FattoSpacing.large),
            ) {
                if (saveError != null) {
                    Text(saveError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        baseline = latestTask
                        saveError = null
                    }, enabled = !saving) { Text("Reload latest task") }
                }
                if (saving) Text("Saving…", style = MaterialTheme.typography.bodyMedium)
                if (isBlockedLive || isBlockingLive) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                    ) {
                        if (isBlockedLive) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text(
                                    text = "Task is blocked",
                                    modifier = Modifier.padding(horizontal = FattoSpacing.small, vertical = FattoSpacing.xSmall),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                        if (isBlockingLive) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text(
                                    text = "Blocking other tasks",
                                    modifier = Modifier.padding(horizontal = FattoSpacing.small, vertical = FattoSpacing.xSmall),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }

                @Composable
                fun HeaderTitle(modifier: Modifier = Modifier) {
                    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = requestClose,
                            modifier = Modifier.testTag("CloseButton").semantics { contentDescription = "Close task editor" },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(text = "Edit Task", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    }
                }

                @Composable
                fun StartButton() {
                    Button(
                        onClick = {
                            start = if (start == null) Instant.now().truncatedTo(ChronoUnit.SECONDS).toString() else null
                        },
                        enabled = !saving,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor =
                                    if (start == null) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                contentColor =
                                    if (start == null) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onError
                                    },
                            ),
                        modifier =
                            Modifier.semantics {
                                contentDescription = if (start == null) "Start" else "Stop"
                            },
                    ) {
                        Icon(
                            imageVector = if (start == null) Icons.Default.PlayArrow else Icons.Default.Stop,
                            contentDescription = null,
                        )
                        if (!largeFontScale) {
                            Text(if (start == null) "Start" else "Stop")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderTitle(Modifier.weight(1f))
                    if (task.isOpen && task.isActionableStatus) StartButton()
                }

                TextField(
                    value = description,
                    onValueChange = { if (!saving) description = it },
                    enabled = !saving,
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth().testTag("TaskDescriptionInput"),
                    maxLines = 5,
                    colors = FattoFieldDefaults.filledColors(),
                )

                TaskEditorLinks(description)

                TextField(
                    value = project,
                    onValueChange = { if (!saving) project = it },
                    enabled = !saving,
                    label = { Text("Project") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = FattoFieldDefaults.filledColors(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showProjectPicker = true },
                            modifier = Modifier.testTag("SelectProjectButton"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Select project")
                        }
                    },
                )

                if (!saving && filteredProjects.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(filteredProjects) { suggestion ->
                            SuggestionChip(label = suggestion, onClick = { if (!saving) project = suggestion })
                        }
                    }
                }

                if (task.isRecurrenceTemplate) {
                    PriorityIconButton(priority = priority, onPriorityChange = { if (!saving) priority = it }, enabled = !saving)
                    Text(
                        "Due: ${readableTaskDate(TaskDateValue(due, dateModes.due))} · " +
                            "Scheduled: ${readableTaskDate(TaskDateValue(scheduled, dateModes.scheduled))} · " +
                            "Wait: ${readableTaskDate(TaskDateValue(wait, dateModes.wait))}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    TaskDateAndPriorityControls(
                        enabled = !saving,
                        dateModes = dateModes,
                        priority = priority,
                        due = due ?: baseline.nativeDates["due"].takeUnless { "due" in explicitDateClears },
                        scheduled = scheduled ?: baseline.nativeDates["scheduled"].takeUnless { "scheduled" in explicitDateClears },
                        wait = wait ?: baseline.nativeDates["wait"].takeUnless { "wait" in explicitDateClears },
                        onPriorityChange = { if (!saving) priority = it },
                        onDateClick = { if (!saving && !task.isRecurrenceTemplate) activePicker = it },
                        trailingControl = {
                            if (knownIteration) {
                                RepeatControl(
                                    interval = null,
                                    onClick = { showIterationSettings = true },
                                    enabled = !saving,
                                    iterative = true,
                                )
                            } else if (task.recurrence == null || canConvertIteration) {
                                RecurrenceFields(
                                    newRecurrence, due,
                                    onRuleChange = {
                                        newRecurrence = it
                                        convertIteration = false
                                        interval = ""
                                        iterationMode = null
                                    },
                                    enabled =
                                        !saving &&
                                            (
                                                canConvertIteration ||
                                                    (
                                                        task.status == TaskStatus.Pending &&
                                                            task.recurrence == null &&
                                                            seriesActions?.convert != null
                                                    )
                                            ),
                                    allowRecurring = task.recurrence == null && seriesActions?.convert != null,
                                    firstDayOfWeek = firstDayOfWeek,
                                    iterationInterval = interval,
                                    iterationMode = iterationMode,
                                    onIterationChange =
                                        if (canConvertIteration) {
                                            { newInterval, newMode ->
                                                newRecurrence = null
                                                convertIteration = true
                                                interval = newInterval
                                                iterationMode = newMode
                                            }
                                        } else {
                                            null
                                        },
                                )
                            } else if (hasLegacySeries) {
                                RepeatControl(
                                    latestTask.recurrence?.recur ?: parentSeries?.recurrence?.recur,
                                    onClick = { showSeries = true },
                                    enabled = !saving && parentSeries?.status == TaskStatus.Recurring && seriesActions != null,
                                )
                            }
                        },
                    )
                }
                if (iterationValidation != null) {
                    Text(iterationValidation, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                newRecurrence?.creationError(due)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                if (newRecurrence != null) {
                    Text(
                        "Saving makes this task a recurring series and stops its active timer.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (hasLegacySeries) {
                    when {
                        parentSeries == null && !task.isRecurrenceTemplate ->
                            Text(
                                "Series unavailable. Sync to load its details.", style = MaterialTheme.typography.bodySmall,
                            )
                        parentSeries != null && parentSeries.status != TaskStatus.Recurring ->
                            Text(
                                "Series stopped", style = MaterialTheme.typography.bodySmall,
                            )
                    }
                    if (recurrenceDiagnostics.any {
                            it.taskUuid.equals(task.uuid, ignoreCase = true) ||
                                it.taskUuid.equals(task.recurrence?.parent, ignoreCase = true)
                        }
                    ) {
                        RecurrenceDetails(latestTask, allTasks, recurrenceDiagnostics)
                    }
                }

                Text(text = "Tags", style = MaterialTheme.typography.labelLarge)

                if (visibleTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visibleTags) { tag ->
                            TagChip(
                                tag = tag,
                                onRemove =
                                    if (saving) {
                                        null
                                    } else {
                                        { tags = tags - tag }
                                    },
                            )
                        }
                    }
                }

                val addTag = {
                    if (!saving && newTag.isNotBlank() && !tags.contains(newTag.trim())) {
                        tags = tags + newTag.trim()
                        newTag = ""
                    }
                }

                TextField(
                    value = newTag,
                    onValueChange = { if (!saving) newTag = it },
                    enabled = !saving,
                    label = { Text("Add Tag") },
                    modifier = Modifier.fillMaxWidth().testTag("TagInput"),
                    singleLine = true,
                    colors = FattoFieldDefaults.filledColors(),
                    trailingIcon = {
                        TaskTagActions(
                            enabled = !saving,
                            addActionModifier = Modifier.testTag("AddTagButton"),
                            onAdd = addTag,
                            onSelect = { if (!saving) showTagPicker = true },
                        )
                    },
                )

                if (!saving && filteredTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filteredTags) { suggestion ->
                            SuggestionChip(
                                label = suggestion,
                                onClick = {
                                    if (!saving && !tags.contains(suggestion)) {
                                        tags = tags + suggestion
                                    }
                                    newTag = ""
                                },
                            )
                        }
                    }
                }

                AccordionSection(
                    title = "Annotations",
                    icon = Icons.Default.Add,
                    count = annotations.size,
                    expanded = showAnnotations,
                    onToggle = { showAnnotations = !showAnnotations },
                ) {
                    annotations.forEach { annotation ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                LinkedTaskText(
                                    text = annotation.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = annotation.entry,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    runDetailAction(onError = { saveError = "Could not remove annotation: ${it.message}" }) {
                                        onRemoveAnnotation?.invoke(task.uuid, annotation.entry)
                                        annotations = annotations - annotation
                                    }
                                }
                            }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove annotation",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = newAnnotation,
                            onValueChange = { newAnnotation = it },
                            placeholder = { Text("Add a note...") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            colors = FattoFieldDefaults.filledColors(),
                        )
                        TextButton(
                            onClick = {
                                if (newAnnotation.isNotBlank() && onAddAnnotation != null) {
                                    scope.launch {
                                        runDetailAction(onError = { saveError = "Could not save change: ${it.message}" }) {
                                            val ann = onAddAnnotation.invoke(task.uuid, newAnnotation.trim())
                                            annotations = annotations + ann
                                            newAnnotation = ""
                                        }
                                    }
                                }
                            },
                            enabled = !saving && newAnnotation.isNotBlank() && onAddAnnotation != null,
                        ) {
                            Text("Add", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    TaskEditorLinks(newAnnotation)
                }

                AccordionSection(
                    title = "Blocked by",
                    icon = Icons.Default.Link,
                    count = dependencies.size,
                    expanded = showDependencies,
                    onToggle = { showDependencies = !showDependencies },
                ) {
                    dependencies.forEach { depUuid ->
                        val depTask = allTasks.find { it.uuid == depUuid }
                        DependencyRow(
                            task = depTask,
                            fallbackUuid = depUuid,
                            onRemove = {
                                scope.launch {
                                    runDetailAction(onError = { saveError = "Could not save change: ${it.message}" }) {
                                        onRemoveDependency(task.uuid, depUuid)
                                        dependencies = dependencies - depUuid
                                    }
                                }
                            },
                        )
                    }
                    AddDependencyRow(
                        label = "Add task",
                        contentDescription = "Add blocking dependency",
                        testTag = "AddBlockedByButton",
                        onClick = { showBlockedByPicker = true },
                    )
                }

                AccordionSection(
                    title = "Blocking",
                    icon = Icons.Default.Link,
                    count = blockingTasks.size,
                    expanded = showBlocking,
                    onToggle = { showBlocking = !showBlocking },
                ) {
                    blockingTasks.forEach { dependent ->
                        DependencyRow(
                            task = dependent,
                            fallbackUuid = dependent.uuid,
                            onRemove = {
                                scope.launch {
                                    runDetailAction(onError = { saveError = "Could not save change: ${it.message}" }) {
                                        onRemoveDependency(dependent.uuid, task.uuid)
                                    }
                                }
                            },
                        )
                    }
                    AddDependencyRow(
                        label = "Add task",
                        contentDescription = "Add dependent task",
                        testTag = "AddBlockingButton",
                        onClick = { showBlockingPicker = true },
                    )
                }

                AccordionSection(
                    title = "Details",
                    icon = Icons.Default.Info,
                    count = null,
                    expanded = showDetails,
                    onToggle = { showDetails = !showDetails },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Urgency", style = MaterialTheme.typography.bodyMedium)
                        Text("%.2f".format(task.urgency), style = MaterialTheme.typography.bodyMedium)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.xSmall)) {
                        Text("UUID", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = task.uuid,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (task.visibleUdas.isNotEmpty()) {
                        Text("Extra Attributes (UDAs)", style = MaterialTheme.typography.labelLarge)
                        for ((key, value) in task.visibleUdas) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(FattoSpacing.xSmall),
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = value,
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                if ((hasLegacySeries || newRecurrence != null || iterationDirty || knownIteration) && taskDirty) {
                    Button(
                        onClick = { saveThen {} },
                        enabled =
                            !saving && description.isNotBlank() && newRecurrence?.creationError(due) == null && iterationValidation == null,
                    ) { Text("Save task") }
                }
            }
        }
    }

    if (showIterationSettings && !saving && knownIteration) {
        IterationSettingsSheet(
            interval, iterationMode, iterationBaseline.mode,
            onDismiss = { showIterationSettings = false },
            onApply =
                onEditIteration?.let {
                    { newInterval, newMode ->
                        interval = newInterval
                        iterationMode = newMode
                        showIterationSettings = false
                    }
                },
            hasUnsavedTaskChanges = taskDirty,
            onStop =
                onEditIteration?.let { edit ->
                    {
                        showIterationSettings = false
                        saving = true
                        val check = baseline.toEditPatch(baseline).checkIterationDates(baseline)
                        scope.launch {
                            try {
                                when (val result = edit(check, iterationBaseline, IterationEdit.Stop)) {
                                    TaskEditResult.Success -> onDismiss()
                                    is TaskEditResult.Failure -> saveError = result.message
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                saveError = "Could not stop repeating: ${e.message}"
                            } finally {
                                saving = false
                            }
                        }
                    }
                },
        )
    }

    if (confirmDiscard && !saving && !seriesSaving) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false }, title = { Text("Discard unsaved changes?") },
            text = { Text("Your task or series changes have not been saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDismiss()
                }) { Text("Discard changes") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }

    if (showProjectPicker && !saving) {
        ProjectPickerDialog(
            projects = (availableProjects + project).toSet().toList(),
            selectedProject = project.ifBlank { null },
            onDismiss = { showProjectPicker = false },
            onConfirm = { selectedProject ->
                if (!saving) project = selectedProject
                showProjectPicker = false
            },
        )
    }

    if (showTagPicker && !saving) {
        TagPickerDialog(
            tags = (availableTags + visibleTags).toSet().toList(),
            selectedTags = visibleTags.toSet(),
            onDismiss = { showTagPicker = false },
            onConfirm = { selectedVisibleTags ->
                if (!saving) tags = (hiddenInternalTags + selectedVisibleTags).distinct()
                showTagPicker = false
            },
        )
    }

    activePicker?.takeUnless { saving }?.let { picker ->
        val current =
            when (picker) {
                DatePickerType.DUE -> due
                DatePickerType.SCHEDULED -> scheduled
                DatePickerType.WAIT -> wait
            }
        val field = picker.name.lowercase()
        val presentation =
            TaskDateValue(
                current ?: baseline.nativeDates[field].takeUnless { field in explicitDateClears }, dateModes.forField(field),
            )
        DateTimePickerDialog(
            current = presentation,
            firstDayOfWeek = firstDayOfWeek,
            onConfirm = { selected ->
                val value = TaskDateTime.confirmEditorSelection(current, presentation, selected)
                dateModes = dateModes.withField(field, value.mode)
                explicitDateClears = explicitDateClears - field
                when (picker) {
                    DatePickerType.DUE -> due = value.timestamp
                    DatePickerType.SCHEDULED -> scheduled = value.timestamp
                    DatePickerType.WAIT -> wait = value.timestamp
                }
                activePicker = null
            },
            onClear = {
                dateModes = dateModes.withField(field, uniffi.taskchampion_android.DateDisplayMode.CALENDAR_DATE)
                explicitDateClears = explicitDateClears + field
                when (picker) {
                    DatePickerType.DUE -> due = null
                    DatePickerType.SCHEDULED -> scheduled = null
                    DatePickerType.WAIT -> wait = null
                }
                activePicker = null
            },
            onDismiss = { activePicker = null },
        )
    }

    if (showBlockedByPicker) {
        val pool =
            allTasks.filter {
                it.uuid != task.uuid &&
                    it.status != TaskStatus.Deleted &&
                    (showCompleted || it.status != TaskStatus.Completed) &&
                    it.uuid !in dependencies
            }
        TaskPickerDialog(
            title = "Add blocked by",
            tasks = pool,
            onDismiss = { showBlockedByPicker = false },
            onConfirm = { picked ->
                showBlockedByPicker = false
                scope.launch {
                    runDetailAction(onError = { saveError = "Could not save change: ${it.message}" }) {
                        onAddDependencies(task.uuid, picked.map { it.uuid })
                        dependencies = dependencies + picked.map { it.uuid }
                    }
                }
            },
        )
    }

    if (showBlockingPicker) {
        val pool =
            allTasks.filter {
                it.uuid != task.uuid &&
                    it.status != TaskStatus.Deleted &&
                    (showCompleted || it.status != TaskStatus.Completed) &&
                    !it.dependencies.contains(task.uuid)
            }
        TaskPickerDialog(
            title = "Add blocking task",
            tasks = pool,
            onDismiss = { showBlockingPicker = false },
            onConfirm = { picked ->
                showBlockingPicker = false
                scope.launch {
                    runDetailAction(onError = { saveError = "Could not save change: ${it.message}" }) {
                        picked.forEach { onAddDependencies(it.uuid, listOf(task.uuid)) }
                    }
                }
            },
        )
    }
}

@Composable
private fun DependencyRow(
    task: Task?,
    fallbackUuid: String,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task?.description ?: fallbackUuid,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (task?.status == TaskStatus.Completed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            )
            if (task != null) {
                val subtitle =
                    listOfNotNull(
                        task.project,
                        task.userTags.joinToString(" ").takeIf { it.isNotEmpty() },
                    ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (task?.status == TaskStatus.Completed) {
            Icon(
                Icons.Default.Check,
                contentDescription = "Completed",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Close,
                contentDescription = "Remove dependency",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AddDependencyRow(
    label: String,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = FattoMetrics.minTouchTarget)
                .clickable(onClick = onClick)
                .semantics {
                    this.contentDescription = contentDescription
                    this.testTag = testTag
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(FattoMetrics.smallIcon),
        )
        Spacer(Modifier.width(FattoSpacing.small))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private suspend fun runDetailAction(
    onError: (Exception) -> Unit,
    action: suspend () -> Unit,
) {
    try {
        action()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
    }
}

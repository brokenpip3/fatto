package com.brokenpip3.fatto.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.brokenpip3.fatto.BuildConfig
import com.brokenpip3.fatto.data.SettingsBackupDocument
import com.brokenpip3.fatto.data.SyncDiagnosticEvent
import com.brokenpip3.fatto.data.SyncDiagnosticsFormatter
import com.brokenpip3.fatto.data.SyncS3Field
import com.brokenpip3.fatto.data.SyncServerField
import com.brokenpip3.fatto.data.SyncType
import com.brokenpip3.fatto.data.TaskSwipeAction
import com.brokenpip3.fatto.data.TaskrcImportPreview
import com.brokenpip3.fatto.data.TaskrcImportResultType
import com.brokenpip3.fatto.data.isValidBackgroundSyncInterval
import com.brokenpip3.fatto.data.minBackgroundSyncIntervalMinutes
import com.brokenpip3.fatto.data.model.TaskContext
import com.brokenpip3.fatto.ui.common.ProjectPickerDialog
import com.brokenpip3.fatto.ui.tasklist.TaskFilterBuilderPurpose
import com.brokenpip3.fatto.ui.tasklist.TaskFilterBuilderSheet
import com.brokenpip3.fatto.ui.tasklist.TaskFilterState
import com.brokenpip3.fatto.ui.theme.FattoFieldDefaults
import com.brokenpip3.fatto.ui.theme.FattoMetrics
import com.brokenpip3.fatto.ui.theme.FattoSpacing
import com.brokenpip3.fatto.ui.theme.FattoStroke
import com.brokenpip3.fatto.ui.theme.ThemeMode
import com.brokenpip3.fatto.ui.theme.effectiveFontScale
import com.brokenpip3.fatto.vm.SettingsViewModel
import com.brokenpip3.fatto.vm.SyncTestState
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.DateFormat
import java.util.Date

private data class SyncSettingsSectionState(
    val manualSyncIntervalSeconds: Int,
    val backgroundSyncIntervalMinutes: Int,
    val syncOnStartup: Boolean,
    val syncType: SyncType,
    val syncUrl: String,
    val clientId: String,
    val encryptionSecret: String,
    val secretVisible: Boolean,
    val s3Bucket: String,
    val s3Region: String,
    val s3EndpointUrl: String,
    val s3AccessKeyId: String,
    val s3SecretAccessKey: String,
    val s3SecretVisible: Boolean,
    val validationErrors: Map<SyncServerField, String>,
    val s3ValidationErrors: Map<SyncS3Field, String>,
    val syncTestState: SyncTestState,
    val diagnosticEvents: List<SyncDiagnosticEvent>,
)

private data class SyncSettingsSectionActions(
    val onManualSyncIntervalChange: (Int) -> Unit,
    val onBackgroundSyncIntervalChange: (Int) -> Unit,
    val onSyncOnStartupChange: (Boolean) -> Unit,
    val onSyncTypeChange: (SyncType) -> Unit,
    val onSecretVisibleChange: (Boolean) -> Unit,
    val onSyncUrlChange: (String) -> Unit,
    val onClientIdChange: (String) -> Unit,
    val onSecretChange: (String) -> Unit,
    val onS3BucketChange: (String) -> Unit,
    val onS3RegionChange: (String) -> Unit,
    val onS3EndpointUrlChange: (String) -> Unit,
    val onS3AccessKeyIdChange: (String) -> Unit,
    val onS3SecretAccessKeyChange: (String) -> Unit,
    val onS3SecretVisibleChange: (Boolean) -> Unit,
    val onSaveAndTest: () -> Unit,
    val onViewDiagnostics: () -> Unit,
    val onClear: () -> Unit,
)

private data class ContextSettingsSectionState(
    val scrollToContexts: Boolean,
    val taskrcImportText: String,
    val taskrcImportPreview: TaskrcImportPreview?,
    val journalTimeEnabled: Boolean,
    val iterationWritingEnabled: Boolean,
    val defaultProjectEnabled: Boolean,
    val defaultProject: String?,
    val taskContexts: List<TaskContext>,
    val activeTaskContextId: String?,
)

private data class ContextSettingsSectionActions(
    val onContextsScrollHandled: () -> Unit,
    val onTaskrcImportTextChange: (String) -> Unit,
    val onPreviewTaskrcImport: () -> Unit,
    val onApplyTaskrcImport: () -> Unit,
    val onJournalTimeEnabledChange: (Boolean) -> Unit,
    val onIterationWritingEnabledChange: (Boolean) -> Unit,
    val onDefaultProjectEnabledChange: (Boolean) -> Unit,
    val onDefaultProjectSelected: (String) -> Unit,
    val onUseContext: (String) -> Unit,
    val onEditContext: (TaskContext) -> Unit,
    val onDeleteContext: (String) -> Unit,
)

private data class DisplaySettingsSectionState(
    val cardTintPercent: Int,
    val showCompleted: Boolean,
    val showInternalTags: Boolean,
    val showEmptyProjects: Boolean,
    val showWaitingTasks: Boolean,
    val showPriorityBadge: Boolean,
    val showUrgencyBar: Boolean,
    val hideBlockedTasksWaiting: Boolean,
    val tagsPerLine: Int,
    val swipeStartToEndAction: TaskSwipeAction,
    val swipeEndToStartAction: TaskSwipeAction,
)

private data class DisplaySettingsSectionActions(
    val onCardTintPercentChange: (Int) -> Unit,
    val onShowCompletedChange: (Boolean) -> Unit,
    val onShowInternalTagsChange: (Boolean) -> Unit,
    val onShowEmptyProjectsChange: (Boolean) -> Unit,
    val onShowWaitingTasksChange: (Boolean) -> Unit,
    val onShowPriorityBadgeChange: (Boolean) -> Unit,
    val onShowUrgencyBarChange: (Boolean) -> Unit,
    val onHideBlockedTasksWaitingChange: (Boolean) -> Unit,
    val onTagsPerLineChange: (Int) -> Unit,
    val onSwipeStartToEndActionChange: (TaskSwipeAction) -> Unit,
    val onSwipeEndToStartActionChange: (TaskSwipeAction) -> Unit,
)

private data class NotificationSettingsSectionState(
    val dailyNotificationsEnabled: Boolean,
    val notificationHour: Int,
    val includeDueToday: Boolean,
    val includeScheduledToday: Boolean,
    val includeOverdue: Boolean,
)

private data class NotificationSettingsSectionActions(
    val onDailyNotificationsChange: (Boolean) -> Unit,
    val onNotificationHourChange: (Int) -> Unit,
    val onIncludeDueTodayChange: (Boolean) -> Unit,
    val onIncludeScheduledTodayChange: (Boolean) -> Unit,
    val onIncludeOverdueChange: (Boolean) -> Unit,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    availableProjects: List<String>,
    availableTags: Set<String>,
    openContexts: Boolean = false,
    openReview: Boolean = false,
) {
    val manualSyncIntervalSeconds by viewModel.manualSyncIntervalSeconds.collectAsState()
    val backgroundSyncIntervalMinutes by viewModel.backgroundSyncIntervalMinutes.collectAsState()
    val syncOnStartup by viewModel.syncOnStartup.collectAsState()
    val syncType by viewModel.syncType.collectAsState()
    val validationErrors by viewModel.validationErrors.collectAsState()
    val s3ValidationErrors by viewModel.s3ValidationErrors.collectAsState()
    val syncTestState by viewModel.syncTestState.collectAsState()
    val diagnosticEvents by viewModel.diagnosticEvents.collectAsState()
    val syncUrl by viewModel.syncUrl.collectAsState()
    val clientId by viewModel.clientId.collectAsState()
    val encryptionSecret by viewModel.encryptionSecret.collectAsState()
    val s3Bucket by viewModel.s3Bucket.collectAsState()
    val s3Region by viewModel.s3Region.collectAsState()
    val s3EndpointUrl by viewModel.s3EndpointUrl.collectAsState()
    val s3AccessKeyId by viewModel.s3AccessKeyId.collectAsState()
    val s3SecretAccessKey by viewModel.s3SecretAccessKey.collectAsState()
    val showCompleted by viewModel.showCompleted.collectAsState()
    val showInternalTags by viewModel.showInternalTags.collectAsState()
    val showEmptyProjects by viewModel.showEmptyProjects.collectAsState()
    val defaultProjectEnabled by viewModel.defaultProjectEnabled.collectAsState()
    val defaultProject by viewModel.defaultProject.collectAsState()
    val tagsPerLine by viewModel.tagsPerLine.collectAsState()
    val dailyNotificationsEnabled by viewModel.dailyNotificationsEnabled.collectAsState()
    val notificationHour by viewModel.notificationHour.collectAsState()
    val includeDueToday by viewModel.includeDueToday.collectAsState()
    val includeScheduledToday by viewModel.includeScheduledToday.collectAsState()
    val includeOverdue by viewModel.includeOverdue.collectAsState()
    val firstDayOfWeek by viewModel.firstDayOfWeek.collectAsState()
    val confirmActions by viewModel.confirmActions.collectAsState()
    val hideBlockedTasksWaiting by viewModel.hideBlockedTasksWaiting.collectAsState()
    val showWaitingTasks by viewModel.showWaitingTasks.collectAsState()
    val autoWaiting by viewModel.autoWaiting.collectAsState()
    val autoStopActiveOnComplete by viewModel.autoStopActiveOnComplete.collectAsState()
    val showPriorityBadge by viewModel.showPriorityBadge.collectAsState()
    val showUrgencyBar by viewModel.showUrgencyBar.collectAsState()
    val swipeStartToEndAction by viewModel.swipeStartToEndAction.collectAsState()
    val swipeEndToStartAction by viewModel.swipeEndToStartAction.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val fontSizePercent by viewModel.fontSizePercent.collectAsState()
    val cardTintPercent by viewModel.cardTintPercent.collectAsState()
    val taskContexts by viewModel.taskContexts.collectAsState()
    val activeTaskContextId by viewModel.activeTaskContextId.collectAsState()
    val taskrcImportText by viewModel.taskrcImportText.collectAsState()
    val taskrcImportPreview by viewModel.taskrcImportPreview.collectAsState()
    val journalTimeEnabled by viewModel.journalTimeEnabled.collectAsState()
    val iterationWritingEnabled by viewModel.iterationWritingEnabled.collectAsState()

    var destination by rememberSaveable(openContexts, openReview) {
        mutableStateOf(
            if (openReview) {
                SettingsDestination.REVIEW
            } else if (openContexts) {
                SettingsDestination.TASKRC
            } else {
                null
            },
        )
    }
    val reviewSettings by viewModel.reviewSettings.collectAsState()
    val reviewSettingsError by viewModel.reviewSettingsError.collectAsState()
    val reviewScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var contextsScrollPending by rememberSaveable(openContexts) { mutableStateOf(openContexts) }
    val panelScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val syncScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val taskrcScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val displayScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val hooksScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val notificationsScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val backupScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    val aboutScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var secretVisible by remember { mutableStateOf(false) }
    var s3SecretVisible by remember { mutableStateOf(false) }
    var editingContext by remember { mutableStateOf<TaskContext?>(null) }
    var showDefaultProjectPicker by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showExportWarning by remember { mutableStateOf(false) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var pendingImportDocument by remember { mutableStateOf<SettingsBackupDocument?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    fun launchSnackbar(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    val exportDocumentLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val json = pendingExportJson
            pendingExportJson = null
            if (uri == null || json == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Could not open export URI")
            }.onSuccess {
                launchSnackbar("Settings exported")
            }.onFailure {
                launchSnackbar("Could not write settings export")
            }
        }

    val importDocumentLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                } ?: error("Could not open import URI")
            }.mapCatching { json ->
                viewModel.validateSettingsImportJson(json).getOrThrow()
            }.onSuccess { document ->
                pendingImportDocument = document
            }.onFailure { throwable ->
                launchSnackbar(throwable.message ?: "Invalid settings backup file")
            }
        }

    val onSaveAndTest: () -> Unit = {
        focusManager.clearFocus()
        scope.launch {
            val succeeded = viewModel.saveAndTest()
            val message =
                when {
                    succeeded -> "Sync successful"
                    viewModel.validationErrors.value.isNotEmpty() -> "Fix the highlighted Sync Server fields"
                    viewModel.s3ValidationErrors.value.isNotEmpty() -> "Fix the highlighted S3 fields"
                    viewModel.syncTestState.value is SyncTestState.SaveFailed -> "Could not save sync settings"
                    else -> "Settings saved, but sync failed"
                }
            launchSnackbar(message)
        }
    }
    val onClearSyncSettings: () -> Unit = {
        viewModel.clear()
        focusManager.clearFocus()
        launchSnackbar("Settings cleared")
    }
    val onApplyTaskrcImport: () -> Unit = {
        viewModel.applyTaskrcImport()
        launchSnackbar("Taskrc import applied")
    }

    BackHandler(enabled = destination != null) { destination = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(destination?.label ?: "Settings", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    if (destination != null) {
                        IconButton(onClick = { destination = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings")
                        }
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionContentColor = MaterialTheme.colorScheme.inversePrimary,
                ) {
                    Text(
                        text = data.visuals.message,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                when (destination) {
                    null -> SettingsPanel(panelScrollState, onOpen = { destination = it })

                    SettingsDestination.SYNC ->
                        SyncSettingsSection(
                            scrollState = syncScrollState,
                            state =
                                SyncSettingsSectionState(
                                    manualSyncIntervalSeconds = manualSyncIntervalSeconds,
                                    backgroundSyncIntervalMinutes = backgroundSyncIntervalMinutes,
                                    syncOnStartup = syncOnStartup,
                                    syncType = syncType,
                                    syncUrl = syncUrl,
                                    clientId = clientId,
                                    encryptionSecret = encryptionSecret,
                                    secretVisible = secretVisible,
                                    s3Bucket = s3Bucket,
                                    s3Region = s3Region,
                                    s3EndpointUrl = s3EndpointUrl,
                                    s3AccessKeyId = s3AccessKeyId,
                                    s3SecretAccessKey = s3SecretAccessKey,
                                    s3SecretVisible = s3SecretVisible,
                                    validationErrors = validationErrors,
                                    s3ValidationErrors = s3ValidationErrors,
                                    syncTestState = syncTestState,
                                    diagnosticEvents = diagnosticEvents,
                                ),
                            actions =
                                SyncSettingsSectionActions(
                                    onManualSyncIntervalChange = viewModel::setManualSyncIntervalSeconds,
                                    onBackgroundSyncIntervalChange = viewModel::setBackgroundSyncIntervalMinutes,
                                    onSyncOnStartupChange = viewModel::setSyncOnStartup,
                                    onSyncTypeChange = viewModel::onSyncTypeChange,
                                    onSecretVisibleChange = { secretVisible = it },
                                    onSyncUrlChange = viewModel::onUrlChange,
                                    onClientIdChange = viewModel::onClientIdChange,
                                    onSecretChange = viewModel::onSecretChange,
                                    onS3BucketChange = viewModel::onS3BucketChange,
                                    onS3RegionChange = viewModel::onS3RegionChange,
                                    onS3EndpointUrlChange = viewModel::onS3EndpointUrlChange,
                                    onS3AccessKeyIdChange = viewModel::onS3AccessKeyIdChange,
                                    onS3SecretAccessKeyChange = viewModel::onS3SecretAccessKeyChange,
                                    onS3SecretVisibleChange = { s3SecretVisible = it },
                                    onSaveAndTest = onSaveAndTest,
                                    onViewDiagnostics = { showDiagnostics = true },
                                    onClear = onClearSyncSettings,
                                ),
                        )

                    SettingsDestination.TASKRC ->
                        ContextSettingsSection(
                            scrollState = taskrcScrollState,
                            firstDayOfWeek = firstDayOfWeek,
                            state =
                                ContextSettingsSectionState(
                                    scrollToContexts = contextsScrollPending,
                                    taskrcImportText = taskrcImportText,
                                    taskrcImportPreview = taskrcImportPreview,
                                    journalTimeEnabled = journalTimeEnabled,
                                    iterationWritingEnabled = iterationWritingEnabled,
                                    defaultProjectEnabled = defaultProjectEnabled,
                                    defaultProject = defaultProject,
                                    taskContexts = taskContexts,
                                    activeTaskContextId = activeTaskContextId,
                                ),
                            actions =
                                ContextSettingsSectionActions(
                                    onContextsScrollHandled = { contextsScrollPending = false },
                                    onTaskrcImportTextChange = viewModel::onTaskrcImportTextChange,
                                    onPreviewTaskrcImport = viewModel::previewTaskrcImport,
                                    onApplyTaskrcImport = onApplyTaskrcImport,
                                    onJournalTimeEnabledChange = viewModel::onJournalTimeEnabledChange,
                                    onIterationWritingEnabledChange = viewModel::onIterationWritingEnabledChange,
                                    onDefaultProjectEnabledChange = viewModel::onDefaultProjectEnabledChange,
                                    onDefaultProjectSelected = viewModel::onDefaultProjectSelected,
                                    onUseContext = viewModel::setActiveTaskContext,
                                    onEditContext = { editingContext = it },
                                    onDeleteContext = viewModel::deleteTaskContext,
                                ),
                            onFirstDayOfWeekChange = viewModel::onFirstDayOfWeekChange,
                            availableProjects = availableProjects,
                            showDefaultProjectPicker = showDefaultProjectPicker,
                            onShowDefaultProjectPickerChange = { showDefaultProjectPicker = it },
                        )

                    SettingsDestination.DISPLAY ->
                        DisplaySettingsSection(
                            scrollState = displayScrollState,
                            themeMode = themeMode,
                            fontSizePercent = fontSizePercent,
                            onFontSizePercentChange = viewModel::onFontSizePercentChange,
                            confirmActions = confirmActions,
                            state =
                                DisplaySettingsSectionState(
                                    cardTintPercent = cardTintPercent,
                                    showCompleted = showCompleted,
                                    showInternalTags = showInternalTags,
                                    showEmptyProjects = showEmptyProjects,
                                    showWaitingTasks = showWaitingTasks,
                                    showPriorityBadge = showPriorityBadge,
                                    showUrgencyBar = showUrgencyBar,
                                    hideBlockedTasksWaiting = hideBlockedTasksWaiting,
                                    tagsPerLine = tagsPerLine,
                                    swipeStartToEndAction = swipeStartToEndAction,
                                    swipeEndToStartAction = swipeEndToStartAction,
                                ),
                            actions =
                                DisplaySettingsSectionActions(
                                    onCardTintPercentChange = viewModel::onCardTintPercentChange,
                                    onShowCompletedChange = viewModel::onShowCompletedChange,
                                    onShowInternalTagsChange = viewModel::onShowInternalTagsChange,
                                    onShowEmptyProjectsChange = viewModel::onShowEmptyProjectsChange,
                                    onShowWaitingTasksChange = viewModel::onShowWaitingTasksChange,
                                    onShowPriorityBadgeChange = viewModel::onShowPriorityBadgeChange,
                                    onShowUrgencyBarChange = viewModel::onShowUrgencyBarChange,
                                    onHideBlockedTasksWaitingChange = viewModel::onHideBlockedTasksWaitingChange,
                                    onTagsPerLineChange = viewModel::onTagsPerLineChange,
                                    onSwipeStartToEndActionChange = viewModel::onSwipeStartToEndActionChange,
                                    onSwipeEndToStartActionChange = viewModel::onSwipeEndToStartActionChange,
                                ),
                            onThemeModeChange = viewModel::onThemeModeChange,
                            onConfirmActionsChange = viewModel::onConfirmActionsChange,
                        )

                    SettingsDestination.HOOKS ->
                        SettingsSection(scrollState = hooksScrollState) {
                            Text(
                                text = "Hooks",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            SettingsCheckboxRow(
                                checked = autoWaiting,
                                onCheckedChange = viewModel::onAutoWaitingChange,
                                label = "Auto wait due/scheduled tasks",
                            )
                            SettingsCheckboxRow(
                                checked = autoStopActiveOnComplete,
                                onCheckedChange = viewModel::onAutoStopActiveOnCompleteChange,
                                label = "Stop active task before completing",
                            )
                        }

                    SettingsDestination.CALENDAR -> CalendarExportSettingsScreen()

                    SettingsDestination.NOTIFICATIONS ->
                        NotificationSettingsSection(
                            scrollState = notificationsScrollState,
                            state =
                                NotificationSettingsSectionState(
                                    dailyNotificationsEnabled = dailyNotificationsEnabled,
                                    notificationHour = notificationHour,
                                    includeDueToday = includeDueToday,
                                    includeScheduledToday = includeScheduledToday,
                                    includeOverdue = includeOverdue,
                                ),
                            actions =
                                NotificationSettingsSectionActions(
                                    onDailyNotificationsChange = viewModel::onDailyNotificationsChange,
                                    onNotificationHourChange = viewModel::onNotificationHourChange,
                                    onIncludeDueTodayChange = viewModel::onIncludeDueTodayChange,
                                    onIncludeScheduledTodayChange = viewModel::onIncludeScheduledTodayChange,
                                    onIncludeOverdueChange = viewModel::onIncludeOverdueChange,
                                ),
                        )

                    SettingsDestination.REVIEW ->
                        SettingsSection(scrollState = reviewScrollState) {
                            ReviewSettingsSection(
                                reviewSettings, availableProjects, availableTags.toList(),
                                viewModel::onReviewSettingsChange, reviewSettingsError,
                            )
                        }

                    SettingsDestination.BACKUP ->
                        BackupSettingsSection(
                            scrollState = backupScrollState,
                            onExport = { showExportWarning = true },
                            onImport = { importDocumentLauncher.launch(arrayOf("application/json", "text/json", "text/*")) },
                        )

                    SettingsDestination.ABOUT ->
                        AboutSettingsSection(
                            scrollState = aboutScrollState,
                        )
                }
            }

            if (showDiagnostics) {
                SyncDiagnosticsDialog(
                    events = diagnosticEvents,
                    onDismiss = { showDiagnostics = false },
                    onCopy = {
                        val text = SyncDiagnosticsFormatter.formatEvents(diagnosticEvents)
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Sync diagnostics", text))
                        showDiagnostics = false
                        launchSnackbar("Diagnostics copied")
                    },
                    onShare = {
                        val text = SyncDiagnosticsFormatter.formatEvents(diagnosticEvents)
                        val shareIntent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                        context.startActivity(Intent.createChooser(shareIntent, "Share sync diagnostics"))
                    },
                    onClear = viewModel::clearDiagnostics,
                )
            }

            if (showExportWarning) {
                AlertDialog(
                    shape = MaterialTheme.shapes.extraLarge,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onDismissRequest = { showExportWarning = false },
                    title = {
                        Text("Export unencrypted settings?", style = MaterialTheme.typography.headlineSmall)
                    },
                    text = {
                        Text(
                            "The exported JSON is unencrypted and may include TSS/S3 credentials " +
                                "and encryption secrets in plain text. Store and share it carefully.",
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showExportWarning = false
                                viewModel.buildSettingsExportJson()
                                    .onSuccess { json ->
                                        pendingExportJson = json
                                        exportDocumentLauncher.launch("fatto-settings-v${BuildConfig.VERSION_CODE}.json")
                                    }.onFailure {
                                        launchSnackbar("Could not write settings export")
                                    }
                            },
                        ) {
                            Text("Export anyway")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExportWarning = false }) {
                            Text("Cancel")
                        }
                    },
                )
            }

            pendingImportDocument?.let { document ->
                AlertDialog(
                    shape = MaterialTheme.shapes.extraLarge,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onDismissRequest = { pendingImportDocument = null },
                    title = { Text("Import settings?", style = MaterialTheme.typography.headlineSmall) },
                    text = {
                        Text(
                            "This file may contain plain text credentials and will overwrite current settings, " +
                                "including sync configuration.",
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                pendingImportDocument = null
                                viewModel.applySettingsImport(document)
                                    .onSuccess { launchSnackbar("Settings imported") }
                                    .onFailure { launchSnackbar("Invalid settings backup file") }
                            },
                        ) {
                            Text("Import")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingImportDocument = null }) {
                            Text("Cancel")
                        }
                    },
                )
            }

            editingContext?.let { context ->
                TaskFilterBuilderSheet(
                    initialState = TaskFilterState.fromContext(context),
                    availableProjects = availableProjects,
                    availableTags = availableTags,
                    contextName = context.name,
                    purpose = TaskFilterBuilderPurpose.CONTEXT,
                    onDismiss = { editingContext = null },
                    onApply = { filter ->
                        viewModel.saveTaskContext(filter.toContext(name = context.name, id = context.id))
                        editingContext = null
                    },
                    onSaveContext = { name, filter ->
                        viewModel.saveTaskContext(filter.toContext(name = name, id = context.id))
                        editingContext = null
                    },
                )
            }
        }
    }
}

@Composable
private fun AboutSettingsSection(scrollState: ScrollState) {
    val uriHandler = LocalUriHandler.current

    SettingsSection(scrollState = scrollState) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
        ) {
            Column(
                modifier = Modifier.padding(FattoSpacing.large),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Fatto",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Your TaskWarrior android companion",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Version ${com.brokenpip3.fatto.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = "Built on: ${com.brokenpip3.fatto.BuildConfig.BUILD_DATE}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Source code",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "https://github.com/brokenpip3/fatto",
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = FattoMetrics.minTouchTarget)
                            .clickable { uriHandler.openUri("https://github.com/brokenpip3/fatto") }
                            .padding(vertical = FattoSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Please report bugs at",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "https://github.com/brokenpip3/fatto/issues",
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = FattoMetrics.minTouchTarget)
                            .clickable { uriHandler.openUri("https://github.com/brokenpip3/fatto/issues") }
                            .padding(vertical = FattoSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SyncSettingsSection(
    scrollState: ScrollState,
    state: SyncSettingsSectionState,
    actions: SyncSettingsSectionActions,
) {
    val urlFocusRequester = remember { FocusRequester() }
    val clientIdFocusRequester = remember { FocusRequester() }
    val secretFocusRequester = remember { FocusRequester() }
    val largeFontScale = effectiveFontScale() >= FattoMetrics.largeFontScale
    LaunchedEffect(state.syncType, state.validationErrors) {
        if (state.syncType == SyncType.SERVER) {
            when (state.validationErrors.keys.minByOrNull { it.ordinal }) {
                SyncServerField.URL -> urlFocusRequester.requestFocus()
                SyncServerField.CLIENT_ID -> clientIdFocusRequester.requestFocus()
                SyncServerField.ENCRYPTION_SECRET -> secretFocusRequester.requestFocus()
                null -> Unit
            }
        }
    }

    SettingsSection(scrollState = scrollState) {
        Text(
            text = "Sync Configuration",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        SyncTypeSelection(
            syncType = state.syncType,
            largeFontScale = largeFontScale,
            onSyncTypeChange = actions.onSyncTypeChange,
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(FattoSpacing.medium),
        ) {
            if (state.syncType == SyncType.SERVER) {
                SyncConnectionStatus(
                    state = state.syncTestState,
                    diagnosticEvents = state.diagnosticEvents,
                )
                TextField(
                    value = state.syncUrl,
                    onValueChange = actions.onSyncUrlChange,
                    label = { Text("Sync Server URL") },
                    placeholder = { Text("https://sync.example.com") },
                    isError = state.validationErrors[SyncServerField.URL] != null,
                    supportingText = state.validationErrors[SyncServerField.URL]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth().focusRequester(urlFocusRequester).testTag("SyncServerUrlInput"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
                TextField(
                    value = state.clientId,
                    onValueChange = actions.onClientIdChange,
                    label = { Text("Client ID (UUID)") },
                    placeholder = { Text("00000000-0000-0000-0000-000000000000") },
                    isError = state.validationErrors[SyncServerField.CLIENT_ID] != null,
                    supportingText = state.validationErrors[SyncServerField.CLIENT_ID]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth().focusRequester(clientIdFocusRequester).testTag("SyncServerClientIdInput"),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
            } else {
                TextField(
                    value = state.s3Bucket,
                    onValueChange = actions.onS3BucketChange,
                    label = { Text("Bucket") },
                    placeholder = { Text("my-tasks-bucket") },
                    isError = state.s3ValidationErrors[SyncS3Field.BUCKET] != null,
                    supportingText = state.s3ValidationErrors[SyncS3Field.BUCKET]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
                TextField(
                    value = state.s3EndpointUrl,
                    onValueChange = actions.onS3EndpointUrlChange,
                    label = { Text("Endpoint URL (optional)") },
                    placeholder = { Text("https://minio.example.com") },
                    isError = state.s3ValidationErrors[SyncS3Field.ENDPOINT_URL] != null,
                    supportingText = state.s3ValidationErrors[SyncS3Field.ENDPOINT_URL]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
                TextField(
                    value = state.s3Region,
                    onValueChange = actions.onS3RegionChange,
                    label = { Text("Region (optional)") },
                    placeholder = { Text("us-east-1") },
                    isError = state.s3ValidationErrors[SyncS3Field.REGION] != null,
                    supportingText = state.s3ValidationErrors[SyncS3Field.REGION]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
                TextField(
                    value = state.s3AccessKeyId,
                    onValueChange = actions.onS3AccessKeyIdChange,
                    label = { Text("Access Key ID") },
                    isError = state.s3ValidationErrors[SyncS3Field.ACCESS_KEY_ID] != null,
                    supportingText = state.s3ValidationErrors[SyncS3Field.ACCESS_KEY_ID]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
                TextField(
                    value = state.s3SecretAccessKey,
                    onValueChange = actions.onS3SecretAccessKeyChange,
                    label = { Text("Secret Access Key") },
                    isError = state.s3ValidationErrors[SyncS3Field.SECRET_ACCESS_KEY] != null,
                    supportingText = state.s3ValidationErrors[SyncS3Field.SECRET_ACCESS_KEY]?.let { error -> { Text(error) } },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (state.s3SecretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { actions.onS3SecretVisibleChange(!state.s3SecretVisible) }) {
                            Icon(
                                imageVector = if (state.s3SecretVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (state.s3SecretVisible) "Hide secret" else "Show secret",
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = FattoFieldDefaults.filledColors(),
                )
            }

            TextField(
                value = state.encryptionSecret,
                onValueChange = actions.onSecretChange,
                label = { Text("Encryption Secret") },
                isError =
                    if (state.syncType == SyncType.SERVER) {
                        state.validationErrors[SyncServerField.ENCRYPTION_SECRET] != null
                    } else {
                        state.s3ValidationErrors[SyncS3Field.ENCRYPTION_SECRET] != null
                    },
                supportingText =
                    if (state.syncType == SyncType.SERVER) {
                        state.validationErrors[SyncServerField.ENCRYPTION_SECRET]?.let { error -> { Text(error) } }
                    } else {
                        state.s3ValidationErrors[SyncS3Field.ENCRYPTION_SECRET]?.let { error -> { Text(error) } }
                    },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(secretFocusRequester)
                        .then(if (state.syncType == SyncType.SERVER) Modifier.testTag("SyncServerSecretInput") else Modifier),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (state.secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { actions.onSecretVisibleChange(!state.secretVisible) }) {
                        Icon(
                            imageVector = if (state.secretVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (state.secretVisible) "Hide secret" else "Show secret",
                        )
                    }
                },
                shape = MaterialTheme.shapes.medium,
                colors = FattoFieldDefaults.filledColors(),
            )
        }

        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactLayout = maxWidth < FattoMetrics.compactLayoutWidth || largeFontScale
            if (compactLayout) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    Button(
                        onClick = actions.onSaveAndTest,
                        enabled = state.syncTestState !is SyncTestState.Testing,
                        modifier = Modifier.fillMaxWidth().testTag("SaveAndTestButton"),
                        shape = MaterialTheme.shapes.medium,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                    ) {
                        Text(if (state.syncTestState is SyncTestState.Testing) "Testing…" else "Save & Test")
                    }
                    OutlinedButton(
                        onClick = actions.onClear,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    ) { Text("Clear") }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    Button(
                        onClick = actions.onSaveAndTest,
                        enabled = state.syncTestState !is SyncTestState.Testing,
                        modifier = Modifier.weight(1f).testTag("SaveAndTestButton"),
                        shape = MaterialTheme.shapes.medium,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                    ) {
                        Text(if (state.syncTestState is SyncTestState.Testing) "Testing…" else "Save & Test")
                    }
                    OutlinedButton(
                        onClick = actions.onClear,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    ) { Text("Clear") }
                }
            }
        }

        ManualSyncIntervalSetting(state.manualSyncIntervalSeconds, actions.onManualSyncIntervalChange)
        BackgroundSyncIntervalSetting(state.backgroundSyncIntervalMinutes, actions.onBackgroundSyncIntervalChange)
        SettingsCheckboxRow(
            checked = state.syncOnStartup,
            onCheckedChange = actions.onSyncOnStartupChange,
            label = "Sync on startup",
        )

        TextButton(
            onClick = actions.onViewDiagnostics,
            modifier = Modifier.fillMaxWidth().testTag("ViewDiagnosticsButton"),
        ) {
            Text("View diagnostics (${state.diagnosticEvents.size})")
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
        ) {
            Text(
                text =
                    if (state.syncType == SyncType.SERVER) {
                        "Save & Test stores these settings and runs a real sync using this replica. Task data may be exchanged."
                    } else {
                        "Save & Test stores these settings and runs a real sync using this replica. Task data may be exchanged."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(FattoSpacing.medium),
            )
        }
    }
}

@Composable
private fun ManualSyncIntervalSetting(
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    var input by rememberSaveable(value) { mutableStateOf(value.toString()) }

    TextField(
        value = input,
        onValueChange = { text ->
            if (text.isEmpty()) {
                input = text
            } else if (text.all { it in '0'..'9' }) {
                text.toIntOrNull()?.let { seconds ->
                    input = text
                    onValueChange(seconds)
                }
            }
        },
        label = { Text("Manual sync interval (s)") },
        supportingText = { Text("0 = no wait") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { if (!it.isFocused) input = value.toString() },
        shape = MaterialTheme.shapes.medium,
        colors = FattoFieldDefaults.filledColors(),
    )
}

@Composable
private fun BackgroundSyncIntervalSetting(
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    var input by rememberSaveable(value) { mutableStateOf(value.toString()) }
    val minutes = input.toIntOrNull()
    val valid = minutes != null && isValidBackgroundSyncInterval(minutes)
    val focusManager = LocalFocusManager.current

    TextField(
        value = input,
        onValueChange = { text ->
            if (text.isEmpty() || (text.all { it in '0'..'9' } && text.toIntOrNull() != null)) input = text
        },
        label = { Text("Background sync interval (min)") },
        supportingText = { Text("0 = off · Minimum $minBackgroundSyncIntervalMinutes min") },
        isError = input.isNotEmpty() && !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { focus ->
                    if (!focus.isFocused) {
                        if (minutes != null && valid && minutes != value) onValueChange(minutes)
                        input = if (valid) minutes.toString() else value.toString()
                    }
                },
        shape = MaterialTheme.shapes.medium,
        colors = FattoFieldDefaults.filledColors(),
    )
}

@Composable
private fun SyncTypeSelection(
    syncType: SyncType,
    largeFontScale: Boolean,
    onSyncTypeChange: (SyncType) -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compactLayout = maxWidth < FattoMetrics.compactLayoutWidth || largeFontScale
        if (compactLayout) {
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(FattoSpacing.xSmall),
            ) {
                SyncTypeOption(SyncType.SERVER, "Sync server", syncType, Modifier.fillMaxWidth(), onSyncTypeChange)
                SyncTypeOption(SyncType.S3, "S3 storage", syncType, Modifier.fillMaxWidth(), onSyncTypeChange)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(FattoSpacing.large),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                SyncTypeOption(SyncType.SERVER, "Sync server", syncType, Modifier.weight(1f), onSyncTypeChange)
                SyncTypeOption(SyncType.S3, "S3 storage", syncType, Modifier.weight(1f), onSyncTypeChange)
            }
        }
    }
}

@Composable
private fun SyncTypeOption(
    option: SyncType,
    label: String,
    selectedType: SyncType,
    modifier: Modifier,
    onSyncTypeChange: (SyncType) -> Unit,
) {
    val selected = selectedType == option
    Row(
        modifier =
            modifier
                .heightIn(min = FattoMetrics.minTouchTarget)
                .selectable(
                    selected = selected,
                    onClick = { onSyncTypeChange(option) },
                    role = Role.RadioButton,
                ),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = FattoSpacing.small))
    }
}

@Composable
private fun SyncConnectionStatus(
    state: SyncTestState,
    diagnosticEvents: List<SyncDiagnosticEvent>,
) {
    val statusTitle =
        when (state) {
            SyncTestState.NotTested -> "Not tested"
            SyncTestState.NeedsRetest -> "Needs retest"
            SyncTestState.Testing -> "Testing"
            is SyncTestState.Succeeded -> "Sync successful"
            is SyncTestState.Failed -> "Sync failed"
            is SyncTestState.SaveFailed -> "Settings could not be saved"
        }
    val attemptTimestamp =
        when (state) {
            is SyncTestState.Succeeded -> state.timestampEpochMillis
            is SyncTestState.Failed -> state.timestampEpochMillis
            is SyncTestState.SaveFailed -> state.timestampEpochMillis
            else -> diagnosticEvents.lastOrNull { it.stage == "sync_test" }?.timestampEpochMillis
        }
    val statusSummary =
        when (state) {
            is SyncTestState.Failed -> state.safeSummary
            is SyncTestState.SaveFailed -> state.safeSummary
            is SyncTestState.Succeeded -> "Last test completed in ${state.elapsedMillis}ms"
            else -> null
        }
    val statusColor =
        when (state) {
            is SyncTestState.Succeeded -> MaterialTheme.colorScheme.secondary
            is SyncTestState.Failed, is SyncTestState.SaveFailed -> MaterialTheme.colorScheme.error
            SyncTestState.Testing -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(FattoSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                statusTitle,
                modifier = Modifier.testTag("SyncConnectionStatusText"),
                style = MaterialTheme.typography.titleSmall,
                color = statusColor,
            )
            attemptTimestamp?.let {
                Text("Last attempt: ${formatSyncTimestamp(it)}", style = MaterialTheme.typography.bodySmall)
            }
            statusSummary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (state is SyncTestState.Testing) {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(FattoMetrics.smallIcon),
                        strokeWidth = com.brokenpip3.fatto.ui.theme.FattoStroke.progress,
                    )
                    Text("Testing the saved connection…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private fun formatSyncTimestamp(timestampEpochMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestampEpochMillis))

@Composable
private fun ContextSettingsSection(
    scrollState: ScrollState,
    firstDayOfWeek: Int,
    state: ContextSettingsSectionState,
    actions: ContextSettingsSectionActions,
    onFirstDayOfWeekChange: (Int) -> Unit,
    availableProjects: List<String>,
    showDefaultProjectPicker: Boolean,
    onShowDefaultProjectPickerChange: (Boolean) -> Unit,
) {
    var confirmIterationWriting by rememberSaveable { mutableStateOf(false) }
    var contextsOffset by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.scrollToContexts, contextsOffset) {
        val offset = contextsOffset
        if (state.scrollToContexts && offset != null) {
            scrollState.scrollTo(offset)
            actions.onContextsScrollHandled()
        }
    }
    if (confirmIterationWriting) {
        AlertDialog(
            onDismissRequest = { confirmIterationWriting = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Enable iterative tasks?", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    "Upgrade every Taskwarrior client in this sync group to 3.6 or newer first. " +
                        "Taskwarrior 3.5 can report edit errors after syncing iterative tasks.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmIterationWriting = false
                    actions.onIterationWritingEnabledChange(true)
                }) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { confirmIterationWriting = false }) { Text("Cancel") }
            },
        )
    }

    SettingsSection(scrollState = scrollState) {
        Text(
            text = "Taskrc",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        TaskrcImportSection(
            taskrcImportText = state.taskrcImportText,
            taskrcImportPreview = state.taskrcImportPreview,
            onTaskrcImportTextChange = actions.onTaskrcImportTextChange,
            onPreviewTaskrcImport = actions.onPreviewTaskrcImport,
            onApplyTaskrcImport = actions.onApplyTaskrcImport,
        )

        Column(
            modifier = Modifier.testTag("TaskDefaultsSection"),
            verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
        ) {
            Text(
                text = "Task defaults",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            SettingsCheckboxRow(
                checked = state.iterationWritingEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        confirmIterationWriting = true
                    } else {
                        actions.onIterationWritingEnabledChange(false)
                    }
                },
                label = "Enable iterative tasks",
                modifier = Modifier.testTag("IterationWritingToggle"),
            )

            SettingsCheckboxRow(
                checked = state.journalTimeEnabled,
                onCheckedChange = actions.onJournalTimeEnabledChange,
                label = "Journal start/stop",
                modifier = Modifier.testTag("JournalTimeToggle"),
            )

            SettingsCheckboxRow(
                checked = state.defaultProjectEnabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        onShowDefaultProjectPickerChange(true)
                    } else {
                        actions.onDefaultProjectEnabledChange(false)
                    }
                },
                label = "Default project",
                modifier = Modifier.testTag("DefaultProjectToggle"),
            )

            if (state.defaultProjectEnabled || !state.defaultProject.isNullOrBlank()) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = FattoMetrics.minTouchTarget)
                            .clickable { onShowDefaultProjectPickerChange(true) }
                            .testTag("DefaultProjectValue")
                            .padding(vertical = FattoSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.xSmall),
                ) {
                    Text(
                        text = "Project",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = state.defaultProject.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Text(
            text = "Contexts",
            modifier = Modifier.onGloballyPositioned { contextsOffset = it.positionInParent().y.toInt() },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        if (state.taskContexts.isEmpty()) {
            Text(
                text = "No saved contexts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.taskContexts.forEach { context ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(FattoSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                    ) {
                        Text(
                            text = context.name,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = context.summary(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                            verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                        ) {
                            TextButton(onClick = { actions.onUseContext(context.id) }) {
                                Text(if (state.activeTaskContextId == context.id) "Active" else "Use")
                            }
                            TextButton(onClick = { actions.onEditContext(context) }) {
                                Text("Edit")
                            }
                            TextButton(onClick = { actions.onDeleteContext(context.id) }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        FirstDayOfWeekSetting(
            firstDayOfWeek = firstDayOfWeek,
            onFirstDayOfWeekChange = onFirstDayOfWeekChange,
        )
    }

    if (showDefaultProjectPicker) {
        ProjectPickerDialog(
            projects = availableProjects,
            selectedProject = state.defaultProject,
            onDismiss = { onShowDefaultProjectPickerChange(false) },
            onConfirm = { project ->
                actions.onDefaultProjectSelected(project)
                onShowDefaultProjectPickerChange(false)
            },
        )
    }
}

@Composable
private fun DisplaySettingsSection(
    scrollState: ScrollState,
    themeMode: ThemeMode,
    fontSizePercent: Int,
    onFontSizePercentChange: (Int) -> Unit,
    confirmActions: Boolean,
    state: DisplaySettingsSectionState,
    actions: DisplaySettingsSectionActions,
    onThemeModeChange: (ThemeMode) -> Unit,
    onConfirmActionsChange: (Boolean) -> Unit,
) {
    SettingsSection(scrollState = scrollState) {
        Text(
            text = "Display",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        ThemeModeSetting(
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
        )

        FontSizeSetting(fontSizePercent = fontSizePercent, onFontSizePercentChange = onFontSizePercentChange)
        CardTintSetting(cardTintPercent = state.cardTintPercent, onCardTintPercentChange = actions.onCardTintPercentChange)

        HorizontalDivider(
            modifier = Modifier.padding(vertical = FattoSpacing.small),
            thickness = FattoStroke.subtle,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Text(
            text = "Swipe Actions",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        SwipeActionSetting(
            label = "Swipe right",
            testTag = "SwipeRightActionSelector",
            value = state.swipeStartToEndAction,
            onValueChange = actions.onSwipeStartToEndActionChange,
        )

        SwipeActionSetting(
            label = "Swipe left",
            testTag = "SwipeLeftActionSelector",
            value = state.swipeEndToStartAction,
            onValueChange = actions.onSwipeEndToStartActionChange,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = FattoSpacing.small),
            thickness = FattoStroke.subtle,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Text(
            text = "Options",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        SettingsCheckboxRow(
            checked = confirmActions,
            onCheckedChange = onConfirmActionsChange,
            label = "Confirm complete/delete",
        )

        SettingsCheckboxRow(
            checked = state.showCompleted,
            onCheckedChange = actions.onShowCompletedChange,
            label = "Show completed tasks",
        )

        SettingsCheckboxRow(
            checked = state.showInternalTags,
            onCheckedChange = actions.onShowInternalTagsChange,
            label = "Show internal tags",
        )

        SettingsCheckboxRow(
            checked = state.showEmptyProjects,
            onCheckedChange = actions.onShowEmptyProjectsChange,
            label = "Show empty projects",
        )

        SettingsCheckboxRow(
            checked = state.showWaitingTasks,
            onCheckedChange = actions.onShowWaitingTasksChange,
            label = "Show waiting tasks",
        )

        SettingsCheckboxRow(
            checked = state.showPriorityBadge,
            onCheckedChange = actions.onShowPriorityBadgeChange,
            label = "Show priority badge",
        )

        SettingsCheckboxRow(
            checked = state.showUrgencyBar,
            onCheckedChange = actions.onShowUrgencyBarChange,
            label = "Show urgency bar",
        )

        SettingsCheckboxRow(
            checked = state.hideBlockedTasksWaiting,
            onCheckedChange = actions.onHideBlockedTasksWaitingChange,
            label = "Hide blocked tasks (waiting-only deps)",
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = FattoSpacing.small),
            thickness = FattoStroke.subtle,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Column(modifier = Modifier.fillMaxWidth().padding(vertical = FattoSpacing.small)) {
            Text(
                text = "Tags per line: ${state.tagsPerLine}",
                style = MaterialTheme.typography.bodyLarge,
            )
            Slider(
                value = state.tagsPerLine.toFloat(),
                onValueChange = { actions.onTagsPerLineChange(it.toInt()) },
                modifier =
                    Modifier.semantics {
                        contentDescription = "Tags per line"
                        stateDescription = state.tagsPerLine.toString()
                    },
                valueRange = 2f..6f,
                steps = 3,
                colors =
                    SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
            )
        }
    }
}

private fun TaskSwipeAction.displayLabel(): String =
    when (this) {
        TaskSwipeAction.NONE -> "Disabled"
        TaskSwipeAction.COMPLETE -> "Complete"
        TaskSwipeAction.EDIT -> "Edit"
        TaskSwipeAction.START_STOP -> "Start/Stop"
        TaskSwipeAction.DELETE -> "Delete"
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeActionSetting(
    label: String,
    testTag: String,
    value: TaskSwipeAction,
    onValueChange: (TaskSwipeAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        TextField(
            value = value.displayLabel(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier =
                Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
                    .testTag(testTag),
            shape = MaterialTheme.shapes.medium,
            colors = FattoFieldDefaults.filledColors(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            TaskSwipeAction.entries.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.displayLabel()) },
                    modifier = Modifier.testTag("$testTag-${action.name}"),
                    onClick = {
                        onValueChange(action)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ThemeModeSetting(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    Text(
        text = "Theme",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compactLayout =
            maxWidth < FattoMetrics.compactLayoutWidth ||
                effectiveFontScale() >= FattoMetrics.largeFontScale
        val modes = ThemeMode.entries
        if (compactLayout) {
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
            ) {
                modes.forEach { mode ->
                    ThemeModeOption(
                        mode = mode,
                        selected = themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = FattoMetrics.minTouchTarget),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
            ) {
                modes.forEach { mode ->
                    ThemeModeOption(
                        mode = mode,
                        selected = themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        modifier = Modifier.weight(1f).heightIn(min = FattoMetrics.minTouchTarget),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeModeOption(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier =
            modifier.semantics {
                this.selected = selected
                this.role = Role.RadioButton
            },
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor =
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                contentColor =
                    if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
            ),
    ) {
        Text(
            text =
                when (mode) {
                    ThemeMode.SYSTEM -> "System"
                    ThemeMode.LIGHT -> "Light"
                    ThemeMode.DARK -> "Dark"
                },
        )
    }
}

@Composable
private fun FirstDayOfWeekSetting(
    firstDayOfWeek: Int,
    onFirstDayOfWeekChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
        Text(
            text = "First day of week",
            style = MaterialTheme.typography.titleMedium,
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactLayout =
                maxWidth < FattoMetrics.compactLayoutWidth ||
                    effectiveFontScale() >= FattoMetrics.largeFontScale
            val options =
                listOf(
                    java.util.Calendar.MONDAY to "Monday",
                    java.util.Calendar.SUNDAY to "Sunday",
                )

            @Composable
            fun WeekdayOption(
                day: Int,
                label: String,
                modifier: Modifier = Modifier,
            ) {
                Row(
                    modifier =
                        modifier
                            .heightIn(min = FattoMetrics.minTouchTarget)
                            .selectable(
                                selected = firstDayOfWeek == day,
                                onClick = { onFirstDayOfWeekChange(day) },
                                role = Role.RadioButton,
                            ),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = firstDayOfWeek == day,
                        onClick = null,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = FattoSpacing.small),
                    )
                }
            }

            if (compactLayout) {
                Column(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    options.forEach { (day, label) ->
                        WeekdayOption(day = day, label = label, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.large),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    options.forEach { (day, label) ->
                        WeekdayOption(day = day, label = label, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSettingsSection(
    scrollState: ScrollState,
    state: NotificationSettingsSectionState,
    actions: NotificationSettingsSectionActions,
) {
    SettingsSection(scrollState = scrollState) {
        Text(
            text = "Notifications",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        SettingsCheckboxRow(
            checked = state.dailyNotificationsEnabled,
            onCheckedChange = actions.onDailyNotificationsChange,
            label = "Enable daily notifications",
        )

        if (state.dailyNotificationsEnabled) {
            var expanded by remember { mutableStateOf(false) }
            val hours = (0..23).toList()

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextField(
                    value = String.format("%02d:00", state.notificationHour),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Daily notification time") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors =
                        FattoFieldDefaults.filledColors(),
                    shape = MaterialTheme.shapes.medium,
                    modifier =
                        Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    hours.forEach { hour ->
                        DropdownMenuItem(
                            text = { Text(String.format("%02d:00", hour)) },
                            onClick = {
                                actions.onNotificationHourChange(hour)
                                expanded = false
                            },
                        )
                    }
                }
            }

            SettingsCheckboxRow(
                checked = state.includeDueToday,
                onCheckedChange = actions.onIncludeDueTodayChange,
                label = "Include tasks due today",
            )

            SettingsCheckboxRow(
                checked = state.includeScheduledToday,
                onCheckedChange = actions.onIncludeScheduledTodayChange,
                label = "Include tasks scheduled today",
            )

            SettingsCheckboxRow(
                checked = state.includeOverdue,
                onCheckedChange = actions.onIncludeOverdueChange,
                label = "Include overdue tasks",
            )
        }
        NotificationDiagnostics(state.dailyNotificationsEnabled, state.notificationHour)
    }
}

@Composable
private fun BackupSettingsSection(
    scrollState: ScrollState,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    SettingsSection(scrollState = scrollState) {
        Text(
            text = "Settings backup",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(
            shape = MaterialTheme.shapes.medium,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text =
                    "Exports are unencrypted JSON. TSS and S3 credentials, including encryption secrets, " +
                        "are saved in plain text. Imported settings can overwrite your current sync configuration.",
                modifier = Modifier.padding(FattoSpacing.large),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackActions =
                maxWidth < FattoMetrics.compactLayoutWidth ||
                    effectiveFontScale() >= FattoMetrics.largeFontScale
            if (stackActions) {
                Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
                    Button(
                        onClick = onExport,
                        modifier = Modifier.fillMaxWidth().testTag("ExportSettingsButton"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Export settings")
                    }
                    OutlinedButton(
                        onClick = onImport,
                        modifier = Modifier.fillMaxWidth().testTag("ImportSettingsButton"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Import settings")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    Button(
                        onClick = onExport,
                        modifier = Modifier.weight(1f).testTag("ExportSettingsButton"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Export settings")
                    }
                    OutlinedButton(
                        onClick = onImport,
                        modifier = Modifier.weight(1f).testTag("ImportSettingsButton"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Import settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    scrollState: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = FattoSpacing.large)
                .padding(top = FattoSpacing.large, bottom = FattoSpacing.xxLarge),
        verticalArrangement = Arrangement.spacedBy(FattoSpacing.large),
        content = content,
    )
}

@Composable
private fun TaskrcImportSection(
    taskrcImportText: String,
    taskrcImportPreview: TaskrcImportPreview?,
    onTaskrcImportTextChange: (String) -> Unit,
    onPreviewTaskrcImport: () -> Unit,
    onApplyTaskrcImport: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
        Text(
            text = "Taskrc import",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        TextField(
            value = taskrcImportText,
            onValueChange = onTaskrcImportTextChange,
            label = { Text("Paste .taskrc") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = FattoFieldDefaults.filledColors(),
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactLayout =
                maxWidth < FattoMetrics.compactLayoutWidth ||
                    effectiveFontScale() >= FattoMetrics.largeFontScale
            if (compactLayout) {
                Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.small)) {
                    OutlinedButton(
                        onClick = onPreviewTaskrcImport,
                        enabled = taskrcImportText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Preview import")
                    }
                    Button(
                        onClick = onApplyTaskrcImport,
                        enabled = taskrcImportPreview != null && taskrcImportPreview.hasErrors == false,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Apply import")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FattoSpacing.small),
                ) {
                    OutlinedButton(
                        onClick = onPreviewTaskrcImport,
                        enabled = taskrcImportText.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Preview import")
                    }
                    Button(
                        onClick = onApplyTaskrcImport,
                        enabled = taskrcImportPreview != null && taskrcImportPreview.hasErrors == false,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Apply import")
                    }
                }
            }
        }

        taskrcImportPreview?.let { preview ->
            Column(verticalArrangement = Arrangement.spacedBy(FattoSpacing.xSmall)) {
                preview.actions.forEach { action ->
                    val color =
                        when (action.type) {
                            TaskrcImportResultType.ERROR -> MaterialTheme.colorScheme.error
                            TaskrcImportResultType.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    Text(
                        text =
                            if (action.lineNumber > 0) {
                                "Line ${action.lineNumber}: ${action.type} ${action.message}"
                            } else {
                                "${action.type} ${action.message}"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = color,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    onValueChange = onCheckedChange,
                    role = Role.Checkbox,
                )
                .heightIn(min = FattoMetrics.minTouchTarget)
                .padding(vertical = FattoSpacing.small),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors =
                CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = FattoSpacing.small),
        )
    }
}

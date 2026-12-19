package com.brokenpip3.fatto.data

import android.content.Context
import android.util.Log
import com.brokenpip3.fatto.data.model.Annotation
import com.brokenpip3.fatto.data.model.Task
import com.brokenpip3.fatto.data.model.TaskContext
import com.brokenpip3.fatto.data.model.toEditPatch
import com.brokenpip3.fatto.data.model.toModel
import com.brokenpip3.fatto.data.review.ReviewPolicy
import com.brokenpip3.fatto.data.review.ReviewTaskStore
import com.brokenpip3.fatto.widget.WidgetRefreshReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uniffi.taskchampion_android.IterationBaseline
import uniffi.taskchampion_android.IterationEdit
import uniffi.taskchampion_android.IterationRule
import uniffi.taskchampion_android.ReplicaWrapper
import uniffi.taskchampion_android.TaskAddProps
import uniffi.taskchampion_android.TaskStatus
import java.io.File

// The props overload preserves existing string-based callers.
@Suppress("TooManyFunctions")
class TaskRepository(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val baseDir: File = context.filesDir,
    private val requestCalendarExport: () -> Unit = { com.brokenpip3.fatto.data.calendar.CalendarExportScheduler.request(context) },
) : ReviewTaskStore {
    private val reportPublisher = com.brokenpip3.fatto.data.reports.ReportSourcePublisher()
    val reportSourceState = reportPublisher.state
    private var replica: ReplicaWrapper? = null
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    override val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()
    val manualSyncIntervalSeconds = settingsRepository.manualSyncIntervalSeconds
    val showCompleted: StateFlow<Boolean> = settingsRepository.showCompleted
    val showInternalTags: StateFlow<Boolean> = settingsRepository.showInternalTags
    val showEmptyProjects: StateFlow<Boolean> = settingsRepository.showEmptyProjects
    val tagsPerLine: StateFlow<Int> = settingsRepository.tagsPerLine
    val firstDayOfWeek: StateFlow<Int> = settingsRepository.firstDayOfWeek
    val hideBlockedTasksWaiting: StateFlow<Boolean> = settingsRepository.hideBlockedTasksWaiting
    val showWaitingTasks: StateFlow<Boolean> = settingsRepository.showWaitingTasks
    val autoWaiting: StateFlow<Boolean> = settingsRepository.autoWaiting
    val sortOrder: StateFlow<String> = settingsRepository.sortOrder
    val sortDirection: StateFlow<String> = settingsRepository.sortDirection
    val showPriorityBadge: StateFlow<Boolean> = settingsRepository.showPriorityBadge
    val showUrgencyBar: StateFlow<Boolean> = settingsRepository.showUrgencyBar
    val cardTintPercent: StateFlow<Int> = settingsRepository.cardTintPercent
    val taskContexts: StateFlow<List<TaskContext>> = settingsRepository.taskContexts
    val activeTaskContextId: StateFlow<String?> = settingsRepository.activeTaskContextId

    fun setSortOrder(order: String) {
        settingsRepository.setSortOrder(order)
    }

    fun setSortDirection(direction: String) {
        settingsRepository.setSortDirection(direction)
    }

    fun saveTaskContext(context: TaskContext) {
        settingsRepository.saveTaskContext(context)
    }

    fun replaceTaskContexts(contexts: List<TaskContext>) {
        settingsRepository.replaceTaskContexts(contexts)
    }

    fun deleteTaskContext(id: String) {
        settingsRepository.deleteTaskContext(id)
    }

    fun setActiveTaskContextId(id: String?) {
        settingsRepository.setActiveTaskContextId(id)
    }

    private val databasePath = File(baseDir, "taskchampion").absolutePath
    private val _recurrenceDiagnostics = MutableStateFlow<List<uniffi.taskchampion_android.RecurrenceDiagnostic>>(emptyList())
    val recurrenceDiagnostics = _recurrenceDiagnostics.asStateFlow()

    private var snapshotSequence = 0L // accessed under the database coordinator
    private var publishedSequence = 0L
    private val publicationLock = Any()
    private val _syncTransportError = MutableStateFlow<String?>(null)
    val syncTransportError = _syncTransportError.asStateFlow()

    private data class Snapshot(
        val sequence: Long,
        val tasks: List<Task>,
        val diagnostics: List<uniffi.taskchampion_android.RecurrenceDiagnostic>,
    )

    private fun readUnlocked(r: ReplicaWrapper) =
        Snapshot(
            ++snapshotSequence, r.allTaskData().map { it.toModel() }, r.recurrenceDiagnostics(),
        )

    private suspend fun <T> database(block: suspend () -> T): T {
        val reportRequest = reportPublisher.begin()
        try {
            val (result, snapshot) =
                TaskDatabaseCoordinator.withDatabase(databasePath) {
                    val result = block()
                    result to readUnlocked(requireReplica())
                }
            // The coordinator has finished native work and checked caller cancellation.
            synchronized(publicationLock) {
                if (snapshot.sequence > publishedSequence) {
                    publishedSequence = snapshot.sequence
                    _recurrenceDiagnostics.value = snapshot.diagnostics
                    _tasks.value = snapshot.tasks
                }
            }
            reportPublisher.succeed(reportRequest, snapshot.sequence, snapshot.tasks, _syncTransportError.value)
            return result
        } catch (e: kotlinx.coroutines.CancellationException) {
            reportPublisher.cancel(reportRequest)
            throw e
        } catch (e: Exception) {
            reportPublisher.fail(reportRequest, "Could not reload local tasks")
            throw e
        } finally {
            runCatching { requestCalendarExport() }.onFailure { Log.e("CalendarExport", "Could not request local calendar refresh", it) }
        }
    }

    private fun requireReplica(): ReplicaWrapper = replica ?: error("Replica not initialized")

    suspend fun init() =
        database {
            if (replica == null) replica = ReplicaWrapper.newOnDisk(databasePath)
        }

    suspend fun loadTasks() = database { Unit }

    override suspend fun refresh() = init()

    private fun notifyWidgetRefresh() = WidgetRefreshReceiver.sendRefresh(context)

    private suspend fun <T> mutate(
        sync: Boolean = true,
        block: (ReplicaWrapper) -> T,
    ): T {
        val result =
            database {
                val r = requireReplica()
                val result = block(r)
                if (sync) triggerSyncUnlocked(r)
                result
            }
        notifyWidgetRefresh()
        return result
    }

    suspend fun addTask(
        description: String,
        project: String?,
        tags: List<String>,
        wait: String?,
        due: String?,
        scheduled: String?,
        start: String? = null,
        priority: String? = null,
        dependencies: List<String> = emptyList(),
    ): Task =
        addTask(
            TaskAddProps(
                description, project, tags, due, wait, scheduled, start, priority, dependencies,
                com.brokenpip3.fatto.data.model.calendarDateModes(),
            ),
        )

    private fun resolveCreationProject(props: TaskAddProps): TaskAddProps =
        props.copy(
            project =
                resolveProject(
                    props.project, settingsRepository.defaultProjectEnabled.value, settingsRepository.defaultProject.value,
                ),
        )

    suspend fun addTask(props: TaskAddProps): Task = mutate { it.addTask(resolveCreationProject(props)).toModel() }

    suspend fun addRecurringTask(
        props: TaskAddProps,
        rule: com.brokenpip3.fatto.data.model.RecurrenceRule,
    ): Task = mutate { it.addRecurringTask(resolveCreationProject(props), rule.toNative()).toModel() }

    suspend fun addIterativeTask(
        props: TaskAddProps,
        rule: IterationRule,
    ): Task =
        mutate {
            check(settingsRepository.iterationWritingEnabled.value) { "Enable iterative tasks in Settings → Taskrc" }
            it.addIterativeTask(resolveCreationProject(props), rule).toModel()
        }

    suspend fun editIteration(
        patch: uniffi.taskchampion_android.TaskEditPatch,
        baseline: IterationBaseline,
        edit: IterationEdit,
    ) = mutate { replica ->
        check(settingsRepository.iterationWritingEnabled.value) { "Enable iterative tasks in Settings → Taskrc" }
        if (settingsRepository.getJournalTimeEnabled()) {
            replica.editIterationWithJournal(
                patch, baseline, edit,
                settingsRepository.getJournalStartAnnotation(),
                settingsRepository.getJournalStopAnnotation(),
            )
        } else {
            replica.editIteration(patch, baseline, edit)
        }
    }

    suspend fun convertTaskToRecurring(
        patch: uniffi.taskchampion_android.TaskEditPatch,
        rule: com.brokenpip3.fatto.data.model.RecurrenceRule,
    ) = mutate { it.convertTaskToRecurring(patch, rule.toNative()) }

    suspend fun updateRecurrenceTemplate(
        patch: uniffi.taskchampion_android.TaskEditPatch,
        rule: uniffi.taskchampion_android.RecurrenceRulePatch,
    ) = mutate { it.updateRecurrenceTemplate(patch, rule) }

    suspend fun replaceRecurrence(
        patch: uniffi.taskchampion_android.TaskEditPatch,
        rule: uniffi.taskchampion_android.RecurrenceRulePatch,
    ): Task = mutate { it.replaceRecurrence(patch.uuid, patch, rule).toModel() }

    suspend fun stopRecurrence(uuid: String) = mutate { it.stopRecurrence(uuid) }

    suspend fun updateTask(patch: uniffi.taskchampion_android.TaskEditPatch) =
        mutate { replica ->
            if (settingsRepository.getJournalTimeEnabled()) {
                replica.updateTaskWithJournal(
                    patch,
                    settingsRepository.getJournalStartAnnotation(),
                    settingsRepository.getJournalStopAnnotation(),
                )
            } else {
                replica.updateTask(patch)
            }
        }

    override suspend fun markReviewed(uuid: String) = mutate { it.markReviewed(uuid) }

    override suspend fun saveReviewEdit(patch: uniffi.taskchampion_android.TaskEditPatch) = mutate { it.updateTaskForReview(patch) }

    override suspend fun saveReviewDependencies(
        reviewedUuid: String,
        patch: uniffi.taskchampion_android.TaskEditPatch,
    ) = mutate { it.updateDependenciesForReview(reviewedUuid, patch) }

    override suspend fun complete(uuid: String) =
        mutate { r ->
            requireReviewPending(r, uuid)
            completeOccurrence(r, uuid)
        }

    override suspend fun delete(uuid: String) =
        mutate { r ->
            requireReviewPending(r, uuid)
            r.transitionOccurrence(uuid, TaskStatus.Deleted, false)
        }

    override suspend fun addReviewAnnotation(
        uuid: String,
        description: String,
    ): Annotation =
        mutate {
            val annotation = it.addAnnotationForReview(uuid, description)
            Annotation(annotation.entry, annotation.description)
        }

    override suspend fun removeReviewAnnotation(
        uuid: String,
        entry: String,
    ) = mutate { it.removeAnnotationForReview(uuid, entry) }

    suspend fun addDependencies(
        uuid: String,
        depUuids: List<String>,
    ) = mutate { r ->
        val current = r.getTask(uuid)?.toModel() ?: error("Task not found")
        r.updateTask(current.copy(dependencies = (current.dependencies + depUuids).distinct()).toEditPatch(current))
    }

    suspend fun removeDependency(
        uuid: String,
        depUuid: String,
    ) = mutate { r ->
        val current = r.getTask(uuid)?.toModel() ?: error("Task not found")
        r.updateTask(current.copy(dependencies = current.dependencies - depUuid).toEditPatch(current))
    }

    suspend fun completeTask(
        uuid: String,
        sync: Boolean = true,
    ) = mutate(sync) {
        completeOccurrence(it, uuid)
    }

    private fun completeOccurrence(
        replica: ReplicaWrapper,
        uuid: String,
    ) {
        val stopActive = settingsRepository.autoStopActiveOnComplete.value
        val annotation =
            if (stopActive && settingsRepository.getJournalTimeEnabled()) {
                settingsRepository.getJournalStopAnnotation()
            } else {
                null
            }
        replica.transitionOccurrenceWithJournal(uuid, TaskStatus.Completed, stopActive, annotation)
    }

    suspend fun restoreTask(uuid: String) = mutate { it.transitionOccurrence(uuid, TaskStatus.Pending, false) }

    suspend fun deleteTask(uuid: String) = mutate { it.transitionOccurrence(uuid, TaskStatus.Deleted, false) }

    suspend fun addAnnotation(
        uuid: String,
        description: String,
    ): Annotation =
        mutate {
            val ann = it.addAnnotation(uuid, description)
            Annotation(ann.entry, ann.description)
        }

    suspend fun removeAnnotation(
        uuid: String,
        entry: String,
    ) = mutate { it.removeAnnotation(uuid, entry) }

    suspend fun sync() {
        val failure = database { syncTransportUnlocked(requireReplica(), localChangesSaved = false) }
        notifyWidgetRefresh()
        // Transport failures do not invalidate the successful local snapshot above.
        failure?.let { throw it }
    }

    private fun triggerSyncUnlocked(r: ReplicaWrapper) {
        if (settingsRepository.hasCredentials()) syncTransportUnlocked(r, localChangesSaved = true)
    }

    private fun syncTransportUnlocked(
        r: ReplicaWrapper,
        localChangesSaved: Boolean,
    ): Exception? {
        return try {
            check(settingsRepository.hasCredentials()) { "No sync credentials configured" }
            Syncer.sync(r, settingsRepository)
            _syncTransportError.value = null
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val prefix = if (localChangesSaved) "Local changes saved; sync failed" else "Sync failed"
            _syncTransportError.value = "$prefix: ${safeSyncError(e)}"
            Log.e("TaskRepository", _syncTransportError.value!!)
            e
        }
    }

    fun safeSyncError(error: Throwable): String {
        val serverCredentials = settingsRepository.getCredentials()
        val s3Credentials = settingsRepository.getS3Credentials()
        val sensitiveValues =
            setOfNotNull(
                serverCredentials?.clientId, serverCredentials?.secret,
                s3Credentials?.accessKeyId, s3Credentials?.secretAccessKey, s3Credentials?.secret,
            )
        return SyncDiagnosticsFormatter.safeError(error, sensitiveValues)
    }
}

private fun requireReviewPending(
    r: ReplicaWrapper,
    uuid: String,
) {
    check(r.getTask(uuid)?.toModel()?.let(ReviewPolicy::isPending) == true) { "Task changed elsewhere; reload the review" }
}

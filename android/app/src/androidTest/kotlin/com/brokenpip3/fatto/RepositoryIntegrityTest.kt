package com.brokenpip3.fatto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.TaskRepository
import com.brokenpip3.fatto.data.TaskrcImporter
import com.brokenpip3.fatto.data.model.RecurrenceRule
import com.brokenpip3.fatto.data.model.calendarDateModes
import com.brokenpip3.fatto.data.model.toEditPatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.taskchampion_android.RecurrenceRulePatch
import uniffi.taskchampion_android.StringEdit
import uniffi.taskchampion_android.TaskAddProps
import uniffi.taskchampion_android.TaskStatus
import java.io.File
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class RepositoryIntegrityTest {
    private lateinit var repository: TaskRepository
    private lateinit var settingsRepository: SettingsRepositoryImpl

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testDir = File(context.filesDir, "test_repos")
        testDir.deleteRecursively()
        testDir.mkdirs()

        settingsRepository = SettingsRepositoryImpl(context)
        repository = TaskRepository(context, settingsRepository, testDir)
    }

    @Test
    fun iterationWritingOptInGatesWritesAndKeepsCompletionAvailable() =
        runBlocking {
            val previous = settingsRepository.iterationWritingEnabled.value
            settingsRepository.setIterationWritingEnabled(false)
            try {
                repository.init()
                val props =
                    TaskAddProps(
                        "Water plants", null, emptyList(), "2030-01-01T12:00:00Z",
                        null, null, null, null, emptyList(), calendarDateModes(),
                    )
                val rule =
                    uniffi.taskchampion_android.IterationRule(
                        "daily", uniffi.taskchampion_android.IterationMode.FIXED,
                    )
                assertTrue(runCatching { repository.addIterativeTask(props, rule) }.isFailure)
                assertTrue(repository.tasks.value.isEmpty())

                settingsRepository.setIterationWritingEnabled(true)
                val task = repository.addIterativeTask(props, rule)
                assertEquals(TaskStatus.Iterative, task.status)

                settingsRepository.setIterationWritingEnabled(false)
                val patch =
                    task.toEditPatch(task).copy(
                        due = StringEdit.Check(task.nativeDates["due"]),
                        scheduled = StringEdit.Check(null),
                        wait = StringEdit.Check(null),
                    )
                val baseline = uniffi.taskchampion_android.IterationBaseline("daily", "fixed")
                assertTrue(
                    runCatching {
                        repository.editIteration(patch, baseline, uniffi.taskchampion_android.IterationEdit.Stop)
                    }.isFailure,
                )
                repository.completeTask(task.uuid, sync = false)
                assertEquals(1, repository.tasks.value.count { it.status == TaskStatus.Iterative })
                assertEquals(1, repository.tasks.value.count { it.status == TaskStatus.Completed })
            } finally {
                settingsRepository.setIterationWritingEnabled(previous)
            }
        }

    @Test
    fun testRepositoryCrud() =
        runBlocking {
            repository.init()

            // Add
            val desc = "Integration test task"
            repository.addTask(desc, "ProjectA", listOf("tag1"), null, null, null)

            var tasks = repository.tasks.value
            assertEquals(1, tasks.size)
            assertEquals(desc, tasks[0].description)

            // Update
            val task = tasks[0]
            val updatedTask = task.copy(description = "Updated desc", project = "ProjectB")
            repository.updateTask(updatedTask.toEditPatch(task))

            tasks = repository.tasks.value
            assertEquals("Updated desc", tasks[0].description)
            assertEquals("ProjectB", tasks[0].project)

            // Complete
            repository.completeTask(task.uuid)
            tasks = repository.tasks.value
            assertEquals(TaskStatus.Completed, tasks[0].status)

            // Restore
            repository.restoreTask(task.uuid)
            tasks = repository.tasks.value
            assertEquals(TaskStatus.Pending, tasks[0].status)

            // Delete
            repository.deleteTask(task.uuid)
            tasks = repository.tasks.value
            assertEquals(TaskStatus.Deleted, tasks[0].status)
        }

    @Test
    fun testCompletingActiveTaskClearsStartWhenHookEnabled() =
        runBlocking {
            repository.init()
            settingsRepository.setAutoStopActiveOnComplete(true)
            val activeTask =
                repository.addTask(
                    "Active completion hook",
                    null,
                    emptyList(),
                    null,
                    null,
                    null,
                    start = Instant.now().minusSeconds(60).toString(),
                )

            repository.completeTask(activeTask.uuid, sync = false)

            val completedTask = repository.tasks.value.single()
            assertEquals(TaskStatus.Completed, completedTask.status)
            assertNull(completedTask.start)
        }

    @Test
    fun testCompletingActiveTaskRetainsStartWhenHookDisabled() =
        runBlocking {
            repository.init()
            settingsRepository.setAutoStopActiveOnComplete(false)
            val activeTask =
                repository.addTask(
                    "Active completion hook disabled",
                    null,
                    emptyList(),
                    null,
                    null,
                    null,
                    start = Instant.now().minusSeconds(60).toString(),
                )

            repository.completeTask(activeTask.uuid, sync = false)

            val completedTask = repository.tasks.value.single()
            assertEquals(TaskStatus.Completed, completedTask.status)
            assertEquals(activeTask.start, completedTask.start)
        }

    @Test
    fun testCompletingInactiveTaskWithHookEnabledRemainsCompleted() =
        runBlocking {
            repository.init()
            settingsRepository.setAutoStopActiveOnComplete(true)
            val task = repository.addTask("Inactive completion", null, emptyList(), null, null, null)

            repository.completeTask(task.uuid, sync = false)

            val completedTask = repository.tasks.value.single()
            assertEquals(TaskStatus.Completed, completedTask.status)
            assertNull(completedTask.start)
        }

    @Test
    fun testImportedJournalSettingsAnnotateStartAndCompletion() =
        runBlocking {
            repository.init()
            val oldEnabled = settingsRepository.getJournalTimeEnabled()
            val oldStart = settingsRepository.getJournalStartAnnotation()
            val oldStop = settingsRepository.getJournalStopAnnotation()
            val oldAutoStop = settingsRepository.autoStopActiveOnComplete.value
            try {
                val preview =
                    TaskrcImporter.preview(
                        text = "journal.time=1\njournal.time.start.annotation=Began\njournal.time.stop.annotation=Paused",
                        existingContexts = settingsRepository.getTaskContexts(),
                        currentActiveContextId = settingsRepository.getActiveTaskContextId(),
                        currentFirstDayOfWeek = settingsRepository.getFirstDayOfWeek(),
                        currentDefaultProjectEnabled = settingsRepository.getDefaultProjectEnabled(),
                        currentDefaultProject = settingsRepository.getDefaultProject(),
                        currentSyncType = settingsRepository.getSyncType(),
                    )
                settingsRepository.applyTaskrcImport(preview)
                settingsRepository.setAutoStopActiveOnComplete(true)
                val created = repository.addTask("Journaled task", null, emptyList(), null, null, null)
                val started = created.copy(start = Instant.now().minusSeconds(60).toString())

                repository.updateTask(started.toEditPatch(created))
                assertEquals(listOf("Began"), repository.tasks.value.single().annotations.map { it.description })

                repository.completeTask(created.uuid, sync = false)
                val completed = repository.tasks.value.single()
                assertNull(completed.start)
                assertEquals(listOf("Began", "Paused"), completed.annotations.map { it.description })
            } finally {
                settingsRepository.setAutoStopActiveOnComplete(oldAutoStop)
                settingsRepository.setJournalTimeEnabled(oldEnabled)
                settingsRepository.setJournalStartAnnotation(oldStart)
                settingsRepository.setJournalStopAnnotation(oldStop)
            }
        }

    @Test
    fun testAddTaskReturnsCreatedTask() =
        runBlocking {
            repository.init()
            val created = repository.addTask("Returned task", null, emptyList(), null, null, null)

            assertEquals("Returned task", created.description)
            assertTrue(created.uuid.isNotBlank())
            assertEquals(created.uuid, repository.tasks.value.single().uuid)
        }

    @Test
    fun testLargeDataVolume() =
        runBlocking {
            repository.init()
            val count = 100
            for (i in 1..count) {
                repository.addTask("Task $i", "Project", emptyList(), null, null, null)
            }

            val tasks = repository.tasks.value
            assertEquals(count, tasks.size)
        }

    @Test(expected = Exception::class)
    fun testInvalidDateFormatRejection() =
        runBlocking {
            repository.init()
            // Rust side should throw when parsing this date
            repository.addTask("Bad date task", null, emptyList(), null, "not-a-date", null)
            Unit
        }

    @Test(expected = Exception::class)
    fun testInvalidTagFormatRejection() =
        runBlocking {
            repository.init()
            // Tags with spaces are invalid in TaskChampion
            repository.addTask("Bad tag task", null, listOf("tag with space"), null, null, null)
            Unit
        }

    @Test
    fun testDependencyRoundtrip() =
        runBlocking {
            repository.init()
            repository.addTask("Dep A", null, emptyList(), null, null, null)
            repository.addTask("Dep B", null, emptyList(), null, null, null)

            val a = repository.tasks.value.find { it.description == "Dep A" }!!
            val b = repository.tasks.value.find { it.description == "Dep B" }!!

            repository.addDependencies(a.uuid, listOf(b.uuid))

            var tasks = repository.tasks.value
            var aAfter = tasks.find { it.uuid == a.uuid }!!
            var bAfter = tasks.find { it.uuid == b.uuid }!!
            assertEquals(listOf(b.uuid), aAfter.dependencies)
            assertTrue(aAfter.isBlocked)
            assertTrue(bAfter.isBlocking)

            repository.removeDependency(a.uuid, b.uuid)

            tasks = repository.tasks.value
            aAfter = tasks.find { it.uuid == a.uuid }!!
            bAfter = tasks.find { it.uuid == b.uuid }!!
            assertTrue(aAfter.dependencies.isEmpty())
            assertFalse(aAfter.isBlocked)
            assertFalse(bAfter.isBlocking)
        }

    @Test
    fun testAddDependenciesDedupes() =
        runBlocking {
            repository.init()
            repository.addTask("Dup A", null, emptyList(), null, null, null)
            repository.addTask("Dup B", null, emptyList(), null, null, null)

            val a = repository.tasks.value.find { it.description == "Dup A" }!!
            val b = repository.tasks.value.find { it.description == "Dup B" }!!

            repository.addDependencies(a.uuid, listOf(b.uuid, b.uuid))

            val aAfter = repository.tasks.value.find { it.uuid == a.uuid }!!
            assertEquals(1, aAfter.dependencies.size)
            assertEquals(listOf(b.uuid), aAfter.dependencies)
        }

    @Test
    fun recurringTemplateLifecycleUsesNativeBindingsAndPublishesWithoutGeneratingChildren() =
        runBlocking {
            repository.init()
            val due = "2030-01-01T00:00:00Z"
            val parent =
                repository.addRecurringTask(
                    TaskAddProps(
                        "Native series", null, listOf("home"), due, null, null, null, "H", emptyList(),
                        dateModes = calendarDateModes(),
                    ),
                    RecurrenceRule("daily", "2030-02-01T00:00:00Z"),
                )
            assertEquals(TaskStatus.Recurring, parent.status)
            assertEquals("periodic", parent.recurrence?.rtype)
            assertEquals(1, repository.tasks.value.size)
            assertNull(parent.recurrence?.mask)
            val baseline = repository.tasks.value.single()
            val patch = baseline.copy(description = "Edited native series").toEditPatch(baseline)
            val rules = RecurrenceRulePatch(StringEdit.Unchanged, StringEdit.Unchanged)
            repository.updateRecurrenceTemplate(patch, rules)
            assertEquals("Edited native series", repository.tasks.value.single().description)
            val current = repository.tasks.value.single()
            val fresh = repository.replaceRecurrence(current.toEditPatch(current), rules)
            assertTrue(fresh.uuid != current.uuid)
            assertEquals(2, repository.tasks.value.size)
            assertEquals(TaskStatus.Deleted, repository.tasks.value.first { it.uuid == current.uuid }.status)
            assertEquals(listOf("home"), fresh.userTags)
            repository.stopRecurrence(fresh.uuid)
            assertEquals(2, repository.tasks.value.size)
            assertTrue(repository.tasks.value.all { it.status == TaskStatus.Deleted })
            assertTrue(repository.tasks.value.none { it.recurrence?.parent != null })
        }
}

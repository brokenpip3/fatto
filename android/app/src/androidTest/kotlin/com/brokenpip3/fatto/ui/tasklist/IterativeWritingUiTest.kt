package com.brokenpip3.fatto.ui.tasklist

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.platform.app.InstrumentationRegistry
import com.brokenpip3.fatto.data.SettingsRepository
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.TaskRepository
import com.brokenpip3.fatto.data.TaskSwipeAction
import com.brokenpip3.fatto.data.model.Task
import com.brokenpip3.fatto.data.model.TaskEditResult
import com.brokenpip3.fatto.data.model.calendarDateModes
import com.brokenpip3.fatto.ui.theme.NordicTheme
import com.brokenpip3.fatto.vm.TaskViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uniffi.taskchampion_android.IterationBaseline
import uniffi.taskchampion_android.IterationEdit
import uniffi.taskchampion_android.IterationMode
import uniffi.taskchampion_android.IterationRule
import uniffi.taskchampion_android.ReplicaWrapper
import uniffi.taskchampion_android.StringEdit
import uniffi.taskchampion_android.TaskAddProps
import uniffi.taskchampion_android.TaskEditPatch
import uniffi.taskchampion_android.TaskStatus
import java.io.File
import java.nio.file.Files

class IterativeWritingUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun newIterationAppliesWeeklyFixedBeforeChoosingTaskDates() {
        compose.setContent {
            NordicTheme {
                AddTaskDialog(
                    emptyList(), emptyList(), initial = InitialTaskFields(description = "Weekly review"),
                    onDismiss = {}, onConfirm = { _, _, _ -> },
                    onCreateIterative = { _, _, _, _ -> error("An iterative task needs a date") },
                )
            }
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        compose.onNodeWithTag("RepeatTypeITERATIVE").performClick()
        compose.onNodeWithText("Frequency: Weekly").assertExists()
        compose.onNodeWithText("Type: Fixed").assertExists()
        compose.onNodeWithText("Due: Select date").assertDoesNotExist()
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.onNodeWithText("Set a due, scheduled, or wait date.").assertExists()
        compose.onNodeWithText("Create").assertIsNotEnabled()
    }

    @Test fun cancelingIterationKeepsTheTaskDraft() {
        compose.setContent {
            NordicTheme {
                AddTaskDialog(
                    emptyList(), emptyList(), initial = InitialTaskFields(description = "Keep this title"),
                    onDismiss = {}, onConfirm = { _, _, _ -> },
                    onCreateIterative = { _, _, _, _ -> TaskEditResult.Success },
                )
            }
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        compose.onNodeWithTag("RepeatTypeITERATIVE").performScrollTo().performClick()
        compose.onNodeWithTag("RepeatSettingsSheet").assertExists()
        compose.onNodeWithText("Edit iteration").assertDoesNotExist()
        compose.onNodeWithText("Taskwarrior 3.5", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("IterationFrequency").performScrollTo().performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithTag("IterationInterval").performScrollTo().performTextReplacement("2 weeks")
        compose.onNodeWithTag("RepeatTypeRECURRING").performScrollTo().performClick()
        compose.onNodeWithText("Frequency: Weekly").assertExists()
        compose.onNodeWithTag("IterationInterval").assertDoesNotExist()
        compose.onNodeWithTag("RepeatTypeITERATIVE").performScrollTo().performClick()
        compose.onNodeWithTag("IterationInterval").assertTextContains("2 weeks")
        compose.onNodeWithTag("RepeatSheetCancel").performScrollTo().performClick()
        compose.onNodeWithTag("DescriptionInput").assertTextContains("Keep this title")
        compose.onNodeWithTag("RepeatControl").performScrollTo().assertExists()
    }

    @Test fun restoredRuleDraftStillChecksTheOriginalReplicaValues() {
        val task = mutableStateOf(iterativeTask())
        val restoration = StateRestorationTester(compose)
        var submitted: Pair<TaskEditPatch, IterationBaseline>? = null
        restoration.setContent {
            NordicTheme {
                TaskDetailBottomSheet(
                    task.value, onDismiss = {}, onSave = { TaskEditResult.Success },
                    availableProjects = emptyList(), availableTags = emptyList(),
                    onEditIteration = { patch, baseline, edit ->
                        assertEquals(IterationEdit.Set("weekly", null), edit)
                        submitted = patch to baseline
                        TaskEditResult.Failure("Iteration changed on another replica")
                    },
                )
            }
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        compose.onNodeWithTag("IterationFrequency").performScrollTo().performClick()
        compose.onNodeWithText("Weekly").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { task.value = task.value.copy(udas = mapOf("iter" to "monthly", "iter_type" to "fx")) }
        compose.onNodeWithTag("IterationFrequency").performScrollTo().assertTextContains("Frequency: Weekly")
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.onNodeWithText("Save task").performScrollTo().performClick()
        compose.waitUntil(5_000) { submitted != null }
        compose.runOnIdle {
            assertEquals(IterationBaseline("daily", "fx"), submitted?.second)
            assertEquals(StringEdit.Check("1893456000"), submitted?.first?.due)
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        compose.onNodeWithTag("IterationFrequency").performScrollTo().assertTextContains("Frequency: Weekly")
    }

    @Test fun stopRequiresConfirmationAndSubmitsOnlyChecks() {
        var dismissed = false
        var action: IterationEdit? = null
        compose.setContent {
            NordicTheme {
                TaskDetailBottomSheet(
                    iterativeTask(), onDismiss = { dismissed = true }, onSave = { TaskEditResult.Success },
                    availableProjects = emptyList(), availableTags = emptyList(),
                    onEditIteration = { patch, _, edit ->
                        assertEquals(StringEdit.Check("1893456000"), patch.due)
                        assertEquals(StringEdit.Unchanged, patch.description)
                        action = edit
                        TaskEditResult.Success
                    },
                )
            }
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        val actions =
            listOf("Stop", "Cancel", "Apply").map {
                compose.onNodeWithText(it).getUnclippedBoundsInRoot()
            }
        actions.zipWithNext().forEach { (first, second) ->
            assertEquals(first.top, second.top)
            assertTrue(first.right <= second.left)
        }
        compose.onNodeWithText("Stop").performScrollTo().performClick()
        compose.onNodeWithText("Keep repeating").performClick()
        compose.runOnIdle {
            assertNull(action)
            assertFalse(dismissed)
        }
        compose.onNodeWithText("Stop").performScrollTo().performClick()
        compose.onNodeWithTag("ConfirmStopIteration").performClick()
        compose.waitUntil(5_000) { dismissed }
        compose.runOnIdle { assertEquals(IterationEdit.Stop, action) }
    }

    @Test fun iterativeControlShowsReadOnlyDetailsWhenWritingIsOff() {
        compose.setContent {
            NordicTheme {
                TaskDetailBottomSheet(
                    iterativeTask(), onDismiss = {}, onSave = { TaskEditResult.Success },
                    availableProjects = emptyList(), availableTags = emptyList(),
                )
            }
        }
        compose.onNodeWithText("Iterative").assertExists()
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        compose.onNodeWithText("daily · fx").assertExists()
        compose.onNodeWithTag("IterationFrequency").assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun listCompletionWorksWithIterationWritingOff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "iteration-row-").toFile()
        val settings =
            object : SettingsRepository by SettingsRepositoryImpl(context) {
                override val iterationWritingEnabled = MutableStateFlow(false)

                override fun hasCredentials() = false
            }
        try {
            val writer = ReplicaWrapper.newOnDisk(File(directory, "taskchampion").absolutePath)
            val source =
                try {
                    writer.addIterativeTask(
                        TaskAddProps(
                            "Put out the bins", null, emptyList(), "2030-01-01T12:00:00Z",
                            null, null, null, null, emptyList(), calendarDateModes(),
                        ),
                        IterationRule("4w", IterationMode.CHAINED),
                    )
                } finally {
                    writer.destroy()
                }
            val repository = TaskRepository(context, settings, directory, requestCalendarExport = {})
            val viewModel = TaskViewModel(repository)
            compose.setContent {
                NordicTheme {
                    TaskListScreen(
                        viewModel, onTaskClick = {}, onAddTaskClick = {}, onManageContexts = {},
                        confirmActions = true,
                        swipeStartToEndAction = TaskSwipeAction.NONE,
                        swipeEndToStartAction = TaskSwipeAction.NONE,
                    )
                }
            }
            compose.waitUntil(10_000) { viewModel.activeTasks.value.any { it.uuid == source.uuid } }
            compose.onNodeWithContentDescription("Iterative occurrence", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("TaskCompleteAction").assertExists().performClick()
            compose.onNodeWithText("Confirm").performClick()
            compose.waitUntilAtLeastOneExists(hasText("Iterative occurrence completed"), 10_000)
            compose.waitUntil(10_000) {
                val tasks = repository.tasks.value
                tasks.any { it.uuid == source.uuid && it.status == TaskStatus.Completed } &&
                    tasks.count { it.status == TaskStatus.Iterative && it.uuid != source.uuid } == 1
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun iterativeTask() =
        Task(
            uuid = "10000000-0000-4000-8000-000000000022",
            description = "Water plants",
            status = TaskStatus.Iterative,
            tags = emptyList(),
            due = "2030-01-01T00:00:00Z",
            entry = null,
            project = null,
            wait = null,
            scheduled = null,
            start = null,
            priority = null,
            urgency = 0f,
            isBlocked = false,
            isBlocking = false,
            dependencies = emptyList(),
            udas = mapOf("iter" to "daily", "iter_type" to "fx"),
            nativeDates = mapOf("due" to "1893456000"),
        )
}

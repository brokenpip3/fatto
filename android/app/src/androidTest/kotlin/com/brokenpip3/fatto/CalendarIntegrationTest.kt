package com.brokenpip3.fatto

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.TaskRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CalendarIntegrationTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun clearDatabase() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val dbDir = File(context.filesDir, "taskchampion")
        if (dbDir.exists()) {
            dbDir.deleteRecursively()
        }
        context.getSharedPreferences("sync_settings", android.content.Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun overdueDayIsAnnounced() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val overdueDate = LocalDate.now().withDayOfMonth(1).minusDays(1)
        runBlocking {
            val repository = TaskRepository(context, SettingsRepositoryImpl(context))
            repository.init()
            repository.addTask("Overdue calendar task", null, emptyList(), null, "${overdueDate}T00:00:00Z", null)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.onNodeWithText("Calendar").performClick()
        composeTestRule.onNodeWithContentDescription("Previous Month").performClick()
        val formattedDate = overdueDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))
        composeTestRule.waitUntilAtLeastOneExists(
            hasContentDescription("$formattedDate, tasks available, overdue tasks"),
            15000,
        )
    }

    @After
    fun closeActivity() {
        if (::scenario.isInitialized) scenario.close()
    }

    @Test
    fun createsTaskWithSelectedCalendarDate() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val date = LocalDate.now()
        val formattedDate = date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))
        composeTestRule.onNodeWithText("Calendar").performClick()
        composeTestRule.onNodeWithContentDescription("$formattedDate, no tasks, today").performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText("New Task"), 10000)
        composeTestRule.onNodeWithText("Description").performTextInput("Created from Calendar")
        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasText("New Task"), 10000)

        val populatedDay = "$formattedDate, tasks available, today"
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription(populatedDay), 15000)
        composeTestRule.onNodeWithContentDescription(populatedDay).performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText("Created from Calendar"), 5000)
        composeTestRule.onNodeWithText("Add task").performClick()
        composeTestRule.waitUntilAtLeastOneExists(
            hasText(date.toString()) and hasAnyAncestor(hasTestTag("AddTaskDialog")),
            10000,
        )
    }

    @Test
    fun testDueDateRoundTrip() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val description = "Due date test ${System.currentTimeMillis()}"
        val todayStr = LocalDate.now().toString()

        // Create a task
        composeTestRule.onNodeWithContentDescription("Add Task").performClick()
        composeTestRule.onNodeWithText("Description").performTextInput(description)
        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasText("New Task"), 10000)
        composeTestRule.waitUntilAtLeastOneExists(
            hasText(description) and hasAnyAncestor(hasTestTag("TaskList")),
            15000,
        )

        // Open the detail bottom sheet
        composeTestRule.onNode(
            hasText(description) and hasAnyAncestor(hasTestTag("TaskList")),
        ).performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasTestTag("TaskDetailBottomSheet"), 15000)

        // Click the Due date icon to open the DatePicker
        composeTestRule.onNode(
            hasClickAction() and hasAnyDescendant(hasContentDescription("Due")),
            useUnmergedTree = true,
        ).performScrollTo().performClick()

        // Tap today's day cell in the DatePicker (day buttons are labeled as "Today, ..." or "...")
        composeTestRule.waitUntilAtLeastOneExists(
            hasText("Today", substring = true),
            5000,
        )
        composeTestRule.onNodeWithText("Today", substring = true).performClick()

        // Click OK to confirm the date selection
        composeTestRule.onNodeWithText("OK").performClick()
        composeTestRule.waitForIdle()

        // Verify the due date now shows today's date in the bottom sheet
        composeTestRule.waitUntilAtLeastOneExists(
            hasText(todayStr) and hasAnyAncestor(hasTestTag("TaskDetailBottomSheet")),
            5000,
        )

        // Save and close
        composeTestRule.onNode(
            hasTestTag("CloseButton"),
            useUnmergedTree = true,
        ).performScrollTo().performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("TaskDetailBottomSheet"), 15000)
        composeTestRule.waitForIdle()

        // Navigate to Calendar and verify task appears
        composeTestRule.onNodeWithText("Calendar").performClick()
        composeTestRule.waitForIdle()

        // Tap today's day number in the calendar grid to open the bottom sheet
        val todayDayNumber = LocalDate.now().dayOfMonth.toString()
        composeTestRule.waitUntilAtLeastOneExists(hasText(todayDayNumber), 5000)
        composeTestRule.onNodeWithText(todayDayNumber).performClick()
        composeTestRule.waitForIdle()

        val selectedDateDescription =
            "${LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))}, " +
                "tasks available, today"
        val selectedCalendarDay = composeTestRule.onNodeWithContentDescription(selectedDateDescription)
        selectedCalendarDay.assertIsSelected()
        val density =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .targetContext.resources.displayMetrics.density
        assertTrue(
            "Calendar date hit area should be at least 48dp high",
            selectedCalendarDay.fetchSemanticsNode().boundsInRoot.height >= 48f * density,
        )

        // Verify the calendar's bottom sheet shows the task
        composeTestRule.waitUntilAtLeastOneExists(
            hasText(description),
            5000,
        )
    }
}

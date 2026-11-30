package com.brokenpip3.fatto.ui.tasklist

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.brokenpip3.fatto.MainActivity
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.TaskRepository
import com.brokenpip3.fatto.vm.SortDirection
import com.brokenpip3.fatto.vm.SortOrder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Regression test for the bug where selecting a sort method kept the list
 * scrolled at its previous position instead of jumping back to the top.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SortScrollResetTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @get:Rule
    val permissionRule: GrantPermissionRule =
        GrantPermissionRule.grant(android.Manifest.permission.POST_NOTIFICATIONS)

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun cleanState() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbDir = File(context.filesDir, "taskchampion")
        if (dbDir.exists()) {
            dbDir.deleteRecursively()
        }
        context.getSharedPreferences("sync_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val settings = SettingsRepositoryImpl(context)
        settings.setSortOrder(SortOrder.DUE_DATE.name)
        settings.setSortDirection(SortDirection.ASCENDING.name)
        val repository = TaskRepository(context, settings)
        runBlocking {
            repository.init()
            repeat(16) { index ->
                val number = (index + 1).toString().padStart(2, '0')
                val due = Instant.parse("2030-01-01T00:00:00Z").plus(index.toLong(), ChronoUnit.DAYS)
                repository.addTask("Task $number", null, emptyList(), null, due.toString(), null)
            }
        }
    }

    @After
    fun closeScenario() {
        scenario?.close()
        scenario = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbDir = File(context.filesDir, "taskchampion")
        if (dbDir.exists()) {
            dbDir.deleteRecursively()
        }
    }

    private fun launchActivity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        scenario = ActivityScenario.launch<MainActivity>(android.content.Intent(context, MainActivity::class.java))
    }

    @Test
    fun testSelectingSortMethodScrollsBackToTop() {
        launchActivity()
        composeTestRule.waitUntilAtLeastOneExists(hasTestTag("TaskList"), 15000)

        // Both sorts place Task 01 first, so a reorder alone cannot bring it into view.
        // Scroll to the very bottom of the list: the top item must no longer
        // be composed, proving we are no longer at the top.
        composeTestRule.onNodeWithTag("TaskList").performScrollToIndex(15)
        composeTestRule.waitForIdle()
        composeTestRule.onNode(
            hasText("Task 01") and hasAnyAncestor(hasTestTag("TaskList")),
        ).assertDoesNotExist()
        composeTestRule.onNode(
            hasText("Task 16") and hasAnyAncestor(hasTestTag("TaskList")),
        ).assertExists()

        // Switch to alphabetical sorting: the list must jump back to the top,
        // where "Task 01" (alphabetically first) is now visible.
        composeTestRule.onNodeWithContentDescription("Sort").performClick()
        composeTestRule.onNodeWithText("Alphabetical").performClick()

        composeTestRule.waitUntilAtLeastOneExists(
            hasText("Task 01") and hasAnyAncestor(hasTestTag("TaskList")),
            15000,
        )
    }
}

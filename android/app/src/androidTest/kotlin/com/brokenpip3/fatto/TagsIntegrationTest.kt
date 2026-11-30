package com.brokenpip3.fatto

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.io.File

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TagsIntegrationTest {
    /**
     * Clears the taskchampion database and sync prefs BEFORE the activity launches.
     *
     * createAndroidComposeRule launches MainActivity inside its own before(), and the
     * repository loads tasks asynchronously from disk. A plain @Before clearDatabase()
     * races with that load, so tasks left behind by a previous test class can end up
     * in the UI. Declaring this rule before composeTestRule makes it the outermost
     * rule, so it runs first.
     */
    private val clearDatabaseRule: ExternalResource =
        object : ExternalResource() {
            override fun before() {
                clearDatabase()
            }
        }

    private val composeTestRule = createAndroidComposeRule<MainActivity>()

    private val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule
    val testRule: TestRule = RuleChain.outerRule(clearDatabaseRule).around(permissionRule).around(composeTestRule)

    private fun clearDatabase() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext

        // Clear taskchampion database
        val dbDir = File(context.filesDir, "taskchampion")
        if (dbDir.exists()) {
            dbDir.deleteRecursively()
        }

        // Clear shared preferences
        context.getSharedPreferences("sync_settings", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        SettingsRepositoryImpl(context).setConfirmActions(true)
    }

    private fun ensureConfirmActionsEnabled() {
        composeTestRule.onNodeWithText("Settings").performClick()
        composeTestRule.onNodeWithTag("SettingsTabDisplay").performScrollTo().performClick()
        val confirmActions = composeTestRule.onNodeWithText("Confirm complete/delete")
        if (confirmActions.fetchSemanticsNode().config[SemanticsProperties.ToggleableState] != ToggleableState.On) {
            confirmActions.performClick()
        }
        confirmActions.assertIsOn()
        composeTestRule.onNodeWithText("Tasks").performClick()
    }

    private fun dismissTaskCreatedSnackbar() {
        composeTestRule.waitUntilAtLeastOneExists(hasText("Task created"), 15000)
        composeTestRule.onNodeWithText("Edit").performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasTestTag("TaskDetailBottomSheet"), 15000)
        composeTestRule.onNodeWithTag("CloseButton", useUnmergedTree = true).performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("TaskDetailBottomSheet"), 15000)
    }

    @Test
    fun testInternalTagsFiltering() {
        // Wait for the app to load
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription("Add Task"), 30000)
        ensureConfirmActionsEnabled()

        val taskDescription = "Internal Tag Test ${System.currentTimeMillis()}"

        // 1. Add a task with a regular tag
        composeTestRule.onNodeWithContentDescription("Add Task").performClick()
        composeTestRule.onNodeWithText("Description").performTextInput(taskDescription)

        // Add regular tag
        composeTestRule.onNode(hasContentDescription("TagInput")).performTextInput("regular-tag")
        composeTestRule.onNodeWithContentDescription("AddTagButton").performClick()

        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasText("New Task"), 15000)

        // Ensure we are on the tasks list
        composeTestRule.waitUntilAtLeastOneExists(hasText(taskDescription), 15000)

        // 2. Start the task to naturally add the ACTIVE internal tag
        composeTestRule.onNode(hasText(taskDescription)).performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription("Start"), 15000)
        composeTestRule.onNode(hasContentDescription("Start")).performScrollTo().performClick()

        // Close bottom sheet
        composeTestRule.waitUntilAtLeastOneExists(hasTestTag("CloseButton"), 15000)
        composeTestRule.onNode(hasTestTag("CloseButton"), useUnmergedTree = true).performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("TaskDetailBottomSheet"), 15000)

        // 3. Verify regular-tag is visible and ACTIVE is hidden by default
        composeTestRule.onNodeWithText("regular-tag").assertExists()
        composeTestRule.onNodeWithText("ACTIVE").assertDoesNotExist()
    }

    @Test
    fun testTagsAlphabeticalSorting() {
        // Wait for the app to load
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription("Add Task"), 30000)
        ensureConfirmActionsEnabled()

        val taskDescription = "Sorting Test ${System.currentTimeMillis()}"

        composeTestRule.onNodeWithContentDescription("Add Task").performClick()
        composeTestRule.onNodeWithText("Description").performTextInput(taskDescription)

        val tagInput = composeTestRule.onNode(hasContentDescription("TagInput"))
        val addTag = composeTestRule.onNodeWithContentDescription("AddTagButton")
        for (tag in listOf("zebra", "apple", "banana")) {
            tagInput.performScrollTo().performTextInput(tag)
            addTag.performScrollTo().performClick()
            composeTestRule.onNodeWithContentDescription("Remove $tag").assertExists()
        }

        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("AddTaskDialog"), 15000)
        composeTestRule.waitUntilAtLeastOneExists(hasText(taskDescription), 15000)

        val tagNodes =
            composeTestRule.onAllNodes(
                hasAnyAncestor(hasContentDescription(taskDescription)) and (hasText("apple") or hasText("banana") or hasText("zebra")),
                useUnmergedTree = true,
            )
        assertEquals(
            listOf("apple", "banana", "zebra"),
            tagNodes.fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].single().text },
        )
    }

    @Test
    fun testStaleTagChipRemovedAfterComplete() {
        // Wait for the app to load
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription("Add Task"), 30000)
        ensureConfirmActionsEnabled()

        val staleTag = "stale-complete-${System.currentTimeMillis()}"
        val taskDescription = "Complete me ${System.currentTimeMillis()}"

        // Create a task carrying a tag
        composeTestRule.onNodeWithContentDescription("Add Task").performClick()
        composeTestRule.onNode(hasTestTag("DescriptionInput")).performTextInput(taskDescription)
        composeTestRule.onNode(hasContentDescription("TagInput")).performTextInput(staleTag)
        composeTestRule.onNodeWithContentDescription("AddTagButton").performClick()
        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("AddTaskDialog"), 15000)
        dismissTaskCreatedSnackbar()

        // Open the Filters panel and verify the tag chip appears
        composeTestRule.onNodeWithContentDescription("Toggle Filters").performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText(staleTag), 15000)

        // Complete the task with confirmations enabled by the test setup.
        composeTestRule.onNodeWithTag("TaskCompleteAction", useUnmergedTree = true).assertHasClickAction().performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText("Confirm"), 15000)
        composeTestRule.onNodeWithText("Confirm").performClick()

        // The chip must disappear once no pending task carries the tag
        composeTestRule.waitUntilDoesNotExist(hasText(staleTag), 15000)
    }

    @Test
    fun testStaleTagChipRemovedAfterDelete() {
        // Wait for the app to load
        composeTestRule.waitUntilAtLeastOneExists(hasContentDescription("Add Task"), 30000)
        ensureConfirmActionsEnabled()

        val staleTag = "stale-delete-${System.currentTimeMillis()}"
        val taskDescription = "Delete me ${System.currentTimeMillis()}"

        // 1. Create a task carrying a tag
        composeTestRule.onNodeWithContentDescription("Add Task").performClick()
        composeTestRule.onNode(hasTestTag("DescriptionInput")).performTextInput(taskDescription)
        composeTestRule.onNode(hasContentDescription("TagInput")).performTextInput(staleTag)
        composeTestRule.onNodeWithContentDescription("AddTagButton").performClick()
        composeTestRule.onNodeWithText("Create").performClick()
        composeTestRule.waitUntilDoesNotExist(hasTestTag("AddTaskDialog"), 15000)
        dismissTaskCreatedSnackbar()

        // 2. Open the Filters panel and verify the tag chip appears
        composeTestRule.onNodeWithContentDescription("Toggle Filters").performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText(staleTag), 15000)

        // 3. Delete the task with confirmations enabled by the test setup.
        composeTestRule.onNodeWithTag("TaskDeleteAction", useUnmergedTree = true).assertHasClickAction().performClick()
        composeTestRule.waitUntilAtLeastOneExists(hasText("Confirm"), 15000)
        composeTestRule.onNodeWithText("Confirm").performClick()

        // 4. The chip must disappear once no pending task carries the tag
        composeTestRule.waitUntilDoesNotExist(hasText(staleTag), 15000)
    }
}

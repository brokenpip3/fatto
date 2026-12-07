package com.brokenpip3.fatto.ui.tasklist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.brokenpip3.fatto.data.model.RecurrenceRule
import com.brokenpip3.fatto.data.model.TaskEditResult
import com.brokenpip3.fatto.ui.theme.NordicTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class RecurrenceCreationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun creationControlsFitOneRowAt256DpInBothThemes() {
        val dark = mutableStateOf(false)
        compose.setContent {
            NordicTheme(darkTheme = dark.value) {
                Box(Modifier.width(256.dp)) {
                    TaskDateAndPriorityControls(
                        priority = null, due = null, scheduled = null, wait = null,
                        onPriorityChange = {}, onDateClick = {},
                        trailingControl = { RecurrenceFields(null, null, {}) },
                    )
                }
            }
        }
        for (theme in listOf(false, true)) {
            compose.runOnIdle { dark.value = theme }
            val repeatTop = compose.onNodeWithText("Repeat", useUnmergedTree = true).getUnclippedBoundsInRoot().top
            for (label in listOf("Priority", "Due", "Sch", "Wait")) {
                assertEquals(compose.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot().top, repeatTop)
            }
            val repeatBounds = compose.onNodeWithTag("RepeatControl").getUnclippedBoundsInRoot()
            assertEquals(48.dp, repeatBounds.right - repeatBounds.left)
        }
    }

    @Test fun narrowRepeatCalendarShowsTheWholeWeekWithoutPanning() {
        compose.setContent {
            NordicTheme {
                Box(Modifier.width(320.dp).testTag("CalendarViewport")) {
                    RepeatDatePicker("Due", "2026-12-09T00:00:00Z", java.util.Calendar.SUNDAY, {}, {})
                }
            }
        }
        compose.onNodeWithText("Due").assertIsDisplayed()
        compose.onNodeWithText("Select date").assertDoesNotExist()
        val viewport = compose.onNodeWithTag("CalendarViewport").fetchSemanticsNode().layoutInfo.coordinates
        val left = viewport.positionInWindow().x
        val right = left + viewport.size.width
        for (day in 13..19) {
            val date = LocalDate.of(2026, 12, day)
            val label = date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, uuuu", Locale.US))
            val cell = compose.onNodeWithText(label, substring = true).assertIsDisplayed().fetchSemanticsNode().layoutInfo.coordinates
            val x = cell.positionInWindow().x
            assertTrue("$label outside 320dp calendar", x >= left && x + cell.size.width <= right)
        }
    }

    @Test fun recurringCreationSetsDueAndUntilWithIterativeDisabled() = createRecurringWithDates(iterativeEnabled = false)

    @Test fun recurringCreationSetsDueAndUntilWithIterativeEnabled() = createRecurringWithDates(iterativeEnabled = true)

    private fun createRecurringWithDates(iterativeEnabled: Boolean) {
        var createdRule: RecurrenceRule? = null
        var createdDue: String? = null
        compose.setContent {
            NordicTheme {
                AddTaskDialog(
                    emptyList(), emptyList(), initial = InitialTaskFields(description = "New series"),
                    onDismiss = {}, onConfirm = { _, _, _ -> },
                    onCreate = { props, rule, _, _ ->
                        createdRule = rule
                        createdDue = props.due
                        TaskEditResult.Success
                    },
                    onCreateIterative =
                        if (iterativeEnabled) {
                            { _, _, _, _ -> error("Expected to create a recurring series") }
                        } else {
                            null
                        },
                )
            }
        }
        compose.onNodeWithTag("RepeatControl").performScrollTo().performClick()
        if (iterativeEnabled) {
            compose.onNodeWithTag("RepeatTypeRECURRING").performClick()
            compose.onNodeWithText("Frequency: Weekly").performClick()
        } else {
            compose.onNodeWithText("Repeat: None").performClick()
        }
        compose.onNodeWithText("Daily", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Due: Select date").assertDoesNotExist()

        val due = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(15)
        val until = due.plusDays(5).with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        val calendarLabel = DateTimeFormatter.ofPattern("EEEE, MMMM d, uuuu", Locale.US)
        compose.onNodeWithText("Until: Select date").performScrollTo().performClick()
        compose.onNodeWithText(until.format(calendarLabel)).performScrollTo().performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.onNodeWithText("A recurring series requires Due").assertExists()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        compose.onNode(hasContentDescription("Due") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText(due.format(calendarLabel)).performScrollTo().performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Create").performClick()

        compose.runOnIdle {
            assertEquals("daily", createdRule?.interval)
            assertEquals("${due}T00:00:00Z", createdDue)
            assertEquals("${until}T00:00:00Z", createdRule?.until)
        }
    }

    @Test fun createFailureKeepsEnteredDescription() {
        compose.setContent {
            NordicTheme {
                AddTaskDialog(
                    emptyList(), emptyList(), initial = InitialTaskFields(description = "Draft"), onDismiss = {}, onConfirm = { _, _, _ ->
                    },
                    onCreate = { _, _, _, _ -> TaskEditResult.Failure("Storage unavailable") },
                )
            }
        }
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithText("Storage unavailable").assertExists()
        compose.onNodeWithText("Draft").assertExists()
    }

    @Test fun customIntervalAndClearUntilChangeOnlyTheRequestedRule() {
        val rule = mutableStateOf<RecurrenceRule?>(RecurrenceRule("daily", "2030-01-01T00:00:00Z"))
        compose.setContent { NordicTheme { RecurrenceFields(rule.value, "2030-01-01T00:00:00Z", { rule.value = it }) } }
        compose.onNodeWithTag("RepeatControl").performClick()
        compose.onNodeWithText("Repeat: Daily").performClick()
        compose.onNodeWithText("Custom", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("RecurrenceIntervalInput").performTextReplacement("3")
        compose.onNodeWithText("Days").performClick()
        compose.onNodeWithText("Months", useUnmergedTree = true).performClick()
        val clearUntil = compose.onNodeWithText("Clear Until")
        clearUntil.performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        clearUntil.assertDoesNotExist()
        compose.runOnIdle { assertEquals(RecurrenceRule("daily", "2030-01-01T00:00:00Z"), rule.value) }
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(RecurrenceRule("3months", null), rule.value) }
    }

    @Test fun untilBeforeDueIsExplainedAndExplicitClearingRestoresValidRule() {
        val rule = mutableStateOf<RecurrenceRule?>(RecurrenceRule("daily", "2030-01-01T00:00:00Z"))
        val due = "2030-02-01T00:00:00Z"
        compose.setContent {
            NordicTheme { RecurrenceFields(rule.value, due, { rule.value = it }) }
        }
        compose.onNodeWithTag("RepeatControl").performClick()
        compose.onNodeWithText("Until cannot be earlier than Due").assertExists()
        compose.onNodeWithText("Clear Until").performClick()
        compose.onNodeWithText("Until cannot be earlier than Due").assertDoesNotExist()
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(null, rule.value?.creationError(due)) }
    }

    @Test fun creationRepeatControlsRemainReachableAtCombinedFontScaleInBothThemes() {
        val dark = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                NordicTheme(darkTheme = dark.value, fontSizePercent = 150) {
                    AddTaskDialog(
                        emptyList(), emptyList(), initial = InitialTaskFields(description = "A long description that wraps across lines"),
                        onDismiss = {}, onConfirm = { _, _, _ -> },
                    )
                }
            }
        }
        for (theme in listOf(false, true)) {
            compose.runOnIdle { dark.value = theme }
            compose.onNodeWithTag("RepeatControl").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Create").assertIsDisplayed()
        }
    }
}

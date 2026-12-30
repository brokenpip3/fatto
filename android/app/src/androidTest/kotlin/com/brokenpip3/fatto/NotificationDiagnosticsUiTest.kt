package com.brokenpip3.fatto

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.brokenpip3.fatto.ui.settings.NotificationDiagnostics
import com.brokenpip3.fatto.ui.theme.NordicTheme
import org.junit.Rule
import org.junit.Test

class NotificationDiagnosticsUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test fun independentTestAvailableWhileSummariesDisabled() {
        compose.setContent {
            NordicTheme(darkTheme = false, fontSizePercent = 150) { NotificationDiagnostics(false, 9) }
        }
        compose.onNodeWithTag("NotificationDiagnostics").performClick()
        compose.onNodeWithText("Send test notification").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Run daily summary now").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Permissions & channel").performScrollTo().performClick()
        compose.onNodeWithText("Android notification settings").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Schedule details").performScrollTo().performClick()
        compose.onNodeWithText("WorkManager").performScrollTo().assertExists()
        compose.onNodeWithText("Recent attempts").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Copy").performScrollTo().assertIsEnabled()
        compose.onNodeWithContentDescription("More options").performScrollTo().performClick()
        compose.onNodeWithText("Share").assertIsEnabled()
        compose.onNodeWithText("Clear history").assertExists()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText("Close").performClick()
    }

    @Test fun enabledInDarkTheme() {
        compose.setContent {
            NordicTheme(darkTheme = true) { NotificationDiagnostics(true, 9) }
        }
        compose.onNodeWithTag("NotificationDiagnostics").performClick()
        compose.onNodeWithText("Last scheduled run").performScrollTo().assertExists()
        compose.onNodeWithText("Run daily summary now").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Last scheduled run").assertDoesNotExist()
    }
}

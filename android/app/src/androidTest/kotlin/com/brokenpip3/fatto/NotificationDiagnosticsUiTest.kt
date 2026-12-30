package com.brokenpip3.fatto

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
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
            NordicTheme(fontSizePercent = 150) { NotificationDiagnostics(false, 9) }
        }
        compose.onNodeWithTag("NotificationDiagnostics").performClick()
        compose.onNodeWithText("Send test notification").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Run daily summary now").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Copy").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Share").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Close").performClick()
    }
}

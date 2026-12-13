package sr.app.mylenses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.settings.SettingsScreen
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.preferences.AppTheme

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun readRetryAndBlockedNotificationsAreActionableAndSavingDisablesTime() {
        var readFailed by mutableStateOf(true)
        var notificationsEnabled by mutableStateOf(false)
        val app = MyLensesApp.instance
        compose.setContent {
            IndacoScreen {
                SettingsScreen(
                    autoRotate = true, onRotate = {},
                    theme = AppTheme.SYSTEM,
                    time = if (readFailed) null else "09:30",
                    saving = !readFailed,
                    readFailed = readFailed,
                    notificationsEnabled = notificationsEnabled,
                    onTheme = {},
                    onTime = { readFailed = false },
                    onNotifications = { notificationsEnabled = true },
                    onBack = {}
                )
            }
        }
        compose.onNodeWithText(app.getString(R.string.reminder_retry_read))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("09:30").assertIsNotEnabled()
        val blocked = compose.onNodeWithText(app.getString(R.string.reminder_disabled))
        blocked.performScrollTo().assertIsDisplayed().performClick()
        blocked.assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.reminder_silence_info))
            .performScrollTo().assertIsDisplayed()
    }
}

package sr.app.mylenses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
import sr.app.mylenses.utils.preferences.MotionPreferences

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun reducedMotionAndMissingHardwareDisableControlsWithoutOverwritingPreferences() {
        var preferences by mutableStateOf(MotionPreferences())
        var hardware by mutableStateOf(true)
        var allowed by mutableStateOf(true)
        val app = MyLensesApp.instance
        compose.setContent {
            IndacoScreen {
                SettingsScreen(
                    theme = AppTheme.SYSTEM, time = "10:00", saving = false,
                    readFailed = false, notificationsEnabled = true,
                    motion = preferences, hasTilt = hardware, systemMotion = allowed,
                    onAnimations = { preferences = preferences.copy(animations = it) },
                    onTilt = { preferences = preferences.copy(tilt = it) },
                    autoRotate = true, onRotate = {}, onTheme = {}, onTime = {}, onNotifications = {}, onBack = {}
                )
            }
        }
        val animation = compose.onNodeWithText(app.getString(R.string.settings_animations))
        val tilt = compose.onNodeWithText(app.getString(R.string.settings_tilt))
        animation.assertIsOn()
        tilt.performScrollTo().assertIsOff().performClick()
        tilt.assertIsOn()
        animation.performScrollTo().performClick()
        tilt.assertIsNotEnabled().assertIsOff()
        animation.performScrollTo().performClick()
        tilt.assertIsOn()
        compose.runOnIdle { hardware = false }
        tilt.assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText(app.getString(R.string.settings_no_tilt)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { allowed = false }
        animation.assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText(app.getString(R.string.settings_motion_reduced)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.settings_rotate)).assertIsOn()
        compose.runOnIdle {
            hardware = true
            allowed = true
        }
        animation.assertIsOn()
        tilt.assertIsOn()
    }

    @Test
    fun readRetryAndBlockedNotificationsAreActionableAndSavingDisablesTime() {
        var readFailed by mutableStateOf(true)
        var notificationsEnabled by mutableStateOf(false)
        val app = MyLensesApp.instance
        compose.setContent {
            IndacoScreen {
                SettingsScreen(
                    motion = MotionPreferences(), hasTilt = true, systemMotion = true,
                    onAnimations = {}, onTilt = {},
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

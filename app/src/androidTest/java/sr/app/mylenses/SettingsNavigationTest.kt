package sr.app.mylenses

import android.app.TimePickerDialog
import android.content.DialogInterface
import android.content.res.Configuration
import android.widget.TimePicker
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.allViews
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.settings.ReminderTimeDialog
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.UiPreferences
import sr.app.mylenses.utils.preferences.uiDataStore
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SettingsNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule(ComposeUiTestConfig())

    private val app get() = MyLensesApp.instance
    private val reminders get() = RepositoryManager.reminders

    @Before
    fun setUp() = grantNotificationPermission()

    @Test
    fun openReminderSettingsFromHome() {
        val original = runBlocking { reminders.time.first() }
        val next = original.plusHours(1)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openSettings()
                openPicker()
                scenario.withPicker { _, picker ->
                    picker.hour = next.hour
                    picker.minute = next.minute
                }
                scenario.recreate()
                scenario.withPicker { dialog, picker ->
                    assertEquals(next, LocalTime.of(picker.hour, picker.minute))
                    dialog.clickButton(DialogInterface.BUTTON_NEGATIVE)
                }
                scenario.awaitPickerDismissal()
                assertEquals(original, runBlocking { reminders.time.first() })
                openPicker()
                scenario.withPicker { dialog, picker ->
                    assertEquals(original, LocalTime.of(picker.hour, picker.minute))
                    picker.hour = next.hour
                    picker.minute = next.minute
                    dialog.clickButton(DialogInterface.BUTTON_POSITIVE)
                }
                scenario.awaitPickerDismissal()
                runBlocking { withTimeout(10_000) { reminders.time.first { it == next } } }
                compose.onNodeWithContentDescription(app.getString(R.string.reminder_back)).performClick()
                compose.onNodeWithContentDescription(app.getString(R.string.settings_title)).assertIsDisplayed()
            }
        } finally {
            runBlocking { reminders.setTime(original) }
        }
    }

    @Test
    fun themeChangesSurviveRecreationAndReturnToSystemWithoutChangingReminderTime() {
        val time = runBlocking { reminders.time.first() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openSettings()
            val systemMode = requireNotNull(resumedNightMode())
            // Return to System from the opposite appearance so an override left in place fails the test.
            val systemDark = systemMode == Configuration.UI_MODE_NIGHT_YES
            if (systemDark) {
                selectTheme(AppTheme.DARK, R.string.theme_dark, Configuration.UI_MODE_NIGHT_YES)
                selectTheme(AppTheme.LIGHT, R.string.theme_light, Configuration.UI_MODE_NIGHT_NO)
            } else {
                selectTheme(AppTheme.LIGHT, R.string.theme_light, Configuration.UI_MODE_NIGHT_NO)
                selectTheme(AppTheme.DARK, R.string.theme_dark, Configuration.UI_MODE_NIGHT_YES)
            }
            scenario.recreate()
            val opposite = if (systemDark) R.string.theme_light else R.string.theme_dark
            compose.onNodeWithText(app.getString(opposite)).assertIsSelected()
            selectTheme(AppTheme.SYSTEM, R.string.theme_system, systemMode)
            assertEquals(time, runBlocking { reminders.time.first() })
            pressBack()
            compose.onNodeWithContentDescription(app.getString(R.string.settings_title)).assertIsDisplayed()
        }
    }

    @Test
    fun automaticFactsCanBeDisabledWithoutChangingReminders() {
        val time = runBlocking { reminders.time.first() }
        val original = runBlocking { app.autoRotateCuriosities.first() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openSettings()
                val label = app.getString(R.string.settings_rotate)
                val switch = compose.onNodeWithText(label)
                fun awaitSwitch() = compose.waitUntil(10_000) {
                    compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().size == 1
                }
                awaitSwitch()
                switch.performScrollTo().assertIsEnabled().performClick()
                runBlocking { withTimeout(10_000) { app.autoRotateCuriosities.first { it != original } } }
                scenario.recreate()
                awaitSwitch()
                switch.performScrollTo().assertIsEnabled()
                if (original) switch.assertIsOff() else switch.assertIsOn()
                assertEquals(time, runBlocking { reminders.time.first() })
            }
        } finally {
            runBlocking { UiPreferences(app.uiDataStore).setAutoRotateCuriosities(original) }
        }
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription(app.getString(R.string.settings_title)).assertIsDisplayed().performClick()
        compose.onNodeWithText(app.getString(R.string.settings_title)).assertIsDisplayed()
    }

    private fun openPicker() {
        val label = app.getString(R.string.reminder_time)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
    }

    private fun selectTheme(theme: AppTheme, labelId: Int, expectedMode: Int) {
        val label = app.getString(labelId)
        compose.onNodeWithText(label).assertIsEnabled().performClick()
        compose.waitUntil(10_000) {
            app.appTheme.value == theme && resumedNightMode() == expectedMode &&
                compose.onAllNodes(hasText(label) and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(theme, runBlocking { UiPreferences(app.uiDataStore).readTheme() })
    }

    private fun resumedNightMode(): Int? = compose.runOnUiThread {
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            .filterIsInstance<MainActivity>().singleOrNull { it.hasWindowFocus() }?.let {
                it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            }
    }

    private fun MainActivity.timeDialog(): TimePickerDialog? {
        val host = supportFragmentManager.findFragmentById(R.id.main_activity_nav_host_fragment)
        val screen = host?.childFragmentManager?.primaryNavigationFragment ?: return null
        return screen.childFragmentManager.fragments.filterIsInstance<ReminderTimeDialog>()
            .singleOrNull()?.dialog as? TimePickerDialog
    }

    // Espresso can pick the unfocused Activity while the restored dialog owns the window.
    private fun ActivityScenario<MainActivity>.withPicker(action: (TimePickerDialog, TimePicker) -> Unit) {
        compose.waitUntil(10_000) {
            var handled = false
            onActivity { activity ->
                val dialog = activity.timeDialog() ?: return@onActivity
                val decor = dialog.window?.decorView ?: return@onActivity
                if (!dialog.isShowing || !decor.hasWindowFocus()) return@onActivity
                val picker = decor.allViews.filterIsInstance<TimePicker>().single()
                assertTrue(picker.isShown && picker.isEnabled)
                action(dialog, picker)
                handled = true
            }
            handled
        }
    }

    private fun TimePickerDialog.clickButton(which: Int) {
        val button = getButton(which)
        assertTrue(button.isShown && button.isEnabled)
        assertTrue(button.performClick())
    }

    private fun ActivityScenario<MainActivity>.awaitPickerDismissal() {
        compose.waitUntil(10_000) {
            var dismissed = false
            onActivity { dismissed = it.timeDialog() == null && it.hasWindowFocus() }
            dismissed
        }
    }
}

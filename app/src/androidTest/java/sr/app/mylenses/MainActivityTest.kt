package sr.app.mylenses

import android.Manifest
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Before
    fun grantNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @Test
    fun openReminderSettingsFromHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.settingsButton)).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.time)).check(matches(isDisplayed()))
            onView(withId(R.id.back)).perform(click())
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun openNewLensesAndReturnHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.tabLayout)).check(matches(isDisplayed()))
            pressBack()
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed()))
        }
    }
}

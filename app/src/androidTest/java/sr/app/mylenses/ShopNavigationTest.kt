package sr.app.mylenses

import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.navigation.safeNavController

@RunWith(AndroidJUnit4::class)
class ShopNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule(ComposeUiTestConfig())

    @Before
    fun setUp() = grantNotificationPermission()

    @Test
    fun shopSurvivesRecreationAndBothBackActionsReturnToHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.shop)).perform(scrollTo(), click())
            checkShop()
            scenario.recreate()
            checkShop()
            pressBack()
            scenario.checkHome()

            onView(withId(R.id.shop)).perform(scrollTo(), click())
            checkShop()
            val back = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.reminder_back)
            compose.onNodeWithContentDescription(back).assertHasClickAction().performClick()
            scenario.checkHome()
        }
    }

    private fun checkShop() {
        compose.onNodeWithText(StringsManager.get("store")).assertIsDisplayed()
        compose.onNodeWithText(StringsManager.get("comingSoon")).assertIsDisplayed().assertHasNoClickAction()
    }

    private fun ActivityScenario<MainActivity>.checkHome() {
        onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed()))
        onActivity { activity ->
            val nav = requireNotNull(activity.safeNavController)
            assertEquals(R.id.homeFragment, nav.currentDestination?.id)
            assertNull(nav.previousBackStackEntry)
        }
    }
}

package sr.app.mylenses

import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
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
            compose.onNodeWithContentDescription(StringsManager.get("store")).performClick()
            checkShop()
            scenario.recreate()
            checkShop()
            pressBack()
            scenario.checkHome()

            compose.onNodeWithContentDescription(StringsManager.get("store")).performClick()
            checkShop()
            val back = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.reminder_back)
            compose.onNodeWithContentDescription(back).assertHasClickAction().performClick()
            scenario.checkHome()
        }
    }

    @Test
    fun secondaryTabsShareOneHomeAndAddingReturnsToTheOrigin() {
        val app = MyLensesApp.instance
        val stats = StringsManager.get("stats")
        val shop = StringsManager.get("store")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (label in listOf(stats, shop, stats)) {
                val tab = compose.onNodeWithContentDescription(label)
                tab.performClick()
                tab.assertIsSelected().performClick()
                scenario.onActivity { activity ->
                    val nav = requireNotNull(activity.safeNavController)
                    val destination = if (label == stats) R.id.chartsFragment else R.id.comingSoonFragment
                    assertEquals(destination, nav.currentDestination?.id)
                    assertEquals(R.id.homeFragment, nav.previousBackStackEntry?.destination?.id)
                }
                compose.onNodeWithContentDescription(app.getString(R.string.editor_add)).performClick()
                val close = compose.onNodeWithContentDescription(app.getString(R.string.sheet_close))
                compose.waitUntil(10_000) {
                    var ready = false
                    scenario.onActivity {
                        ready = it.safeNavController?.currentDestination?.id == R.id.lensEditor && !it.hasWindowFocus()
                    }
                    val save = hasText(app.getString(R.string.editor_save_new)) and isEnabled()
                    ready && compose.onAllNodes(save).fetchSemanticsNodes().isNotEmpty()
                }
                close.performClick()
                compose.waitUntil(10_000) {
                    var focused = false
                    scenario.onActivity { focused = it.hasWindowFocus() && it.safeNavController?.currentDestination?.id != R.id.lensEditor }
                    focused
                }
                tab.assertIsSelected()
            }
            compose.onNodeWithContentDescription(app.getString(R.string.nav_home)).performClick()
            scenario.checkHome()
        }
    }

    private fun checkShop() {
        compose.onNodeWithText(StringsManager.get("store")).assertIsDisplayed()
        compose.onNodeWithText(StringsManager.get("comingSoon")).assertIsDisplayed().assertHasNoClickAction()
    }

    private fun ActivityScenario<MainActivity>.checkHome() {
        compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_home))
            .assertIsSelected().assertIsDisplayed()
        onActivity { activity ->
            val nav = requireNotNull(activity.safeNavController)
            assertEquals(R.id.homeFragment, nav.currentDestination?.id)
            assertNull(nav.previousBackStackEntry)
        }
    }
}

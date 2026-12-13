package sr.app.mylenses

import androidx.activity.BackEventCompat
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.lang.StringsManager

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
                compose.onNodeWithContentDescription(app.getString(R.string.editor_add)).performClick()
                val close = compose.onNodeWithContentDescription(app.getString(R.string.sheet_close))
                compose.waitUntil(10_000) {
                    var ready = false
                    scenario.onActivity {
                        ready = !it.hasWindowFocus()
                    }
                    val save = hasText(app.getString(R.string.editor_save_new)) and isEnabled()
                    ready && compose.onAllNodes(save).fetchSemanticsNodes().isNotEmpty()
                }
                if (label == shop) pressBack() else close.performClick()
                compose.waitUntil(10_000) {
                    var focused = false
                    scenario.onActivity { focused = it.hasWindowFocus() }
                    focused
                }
                tab.assertIsSelected()
            }
            pressBack()
            scenario.checkHome()
            compose.onNodeWithContentDescription(shop).performClick()
            compose.onNodeWithContentDescription(app.getString(R.string.nav_home)).performClick()
            scenario.checkHome()
        }
    }

    @Test
    fun cancelledBackKeepsShopUntilTheNextCompletedBack() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription(StringsManager.get("store")).performClick()
            checkShop()
            scenario.onActivity {
                it.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 60f, 0f, BackEventCompat.EDGE_LEFT))
            }
            compose.waitForIdle()
            scenario.onActivity {
                it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(90f, 60f, 0.6f, BackEventCompat.EDGE_LEFT))
            }
            compose.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            checkShop()
            pressBack()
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
        // Play services can attach a headless Fragment. No Fragment should host the UI.
        onActivity { activity ->
            assertTrue(activity.supportFragmentManager.fragments.none { it.view != null })
        }
        compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.settings_title))
            .assertIsDisplayed()
    }
}

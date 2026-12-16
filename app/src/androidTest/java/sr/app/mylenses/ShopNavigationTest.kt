package sr.app.mylenses

import androidx.activity.BackEventCompat
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.Espresso.pressBackUnconditionally
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShopNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule(ComposeUiTestConfig())

    @Before
    fun setUp() = grantNotificationPermission()

    @Test
    fun shopSurvivesRecreationAndHomeTabReturnsToHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
            checkShop()
            scenario.recreate()
            checkShop()
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_home)).performClick()
            scenario.checkHome()
        }
    }

    @Test
    fun addingReturnsToTheOriginAndBackFromStatsExits() {
        val app = MyLensesApp.instance
        val stats = MyLensesApp.instance.getString(R.string.nav_stats)
        val shop = MyLensesApp.instance.getString(R.string.nav_shop)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (label in listOf(stats, shop, stats)) {
                val tab = compose.onNodeWithContentDescription(label)
                tab.performClick()
                checkTabWithoutHeader(label)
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
            scenario.checkBackExits()
        }
    }

    @Test
    fun cancelledBackKeepsShopAndCompletedBackExits() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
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
            scenario.checkBackExits()
        }
    }

    @Test
    fun dealSearchFollowsTheUserAcrossTabsAndClears() {
        assumeTrue(BuildConfig.STORE_PILOT && BuildConfig.DEBUG)
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
            compose.onNodeWithText(app.getString(R.string.shop_italy)).performScrollTo().performClick()
            val search = compose.onNode(hasSetTextAction())
            search.performTextReplacement("no match")
            compose.onNodeWithText(app.getString(R.string.shop_no_matches)).assertExists()
            search.performTextReplacement("toric luma")
            search.performImeAction()
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.shop_catalog)).performClick()
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
            compose.onNodeWithContentDescription(app.getString(R.string.shop_clear)).performClick()
            compose.onNodeWithText("Aria Daily").assertExists()
        }
    }

    @Test
    fun offlinePilotComparesOneFormatAndFiltersCatalogAfterRecreation() {
        assumeTrue(BuildConfig.STORE_PILOT && BuildConfig.DEBUG)
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
            compose.onNodeWithText(app.getString(R.string.shop_italy)).performScrollTo().performClick()
            compose.onNodeWithText("Aria Daily").assertIsDisplayed().performClick()
            val close = compose.onNodeWithContentDescription(app.getString(R.string.sheet_close))
            close.assertIsDisplayed()
            compose.onNodeWithText("Corallo").performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            pressBack()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Corallo")).fetchSemanticsNodes().isEmpty()
            }
            val catalog = app.getString(R.string.shop_catalog)
            compose.onNodeWithText(catalog).performClick()
            scenario.recreate()
            compose.onNodeWithText(catalog).assertIsSelected()
            compose.onNode(hasSetTextAction()).performTextReplacement("Vela")
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        }
    }

    private fun ActivityScenario<MainActivity>.checkBackExits() {
        pressBackUnconditionally()
        // Android can either finish the root activity or move the task to the background.
        compose.waitUntil(10_000) { state <= Lifecycle.State.CREATED }
    }

    private fun checkShop() {
        checkTabWithoutHeader(MyLensesApp.instance.getString(R.string.nav_shop))
        if (BuildConfig.STORE_PILOT) {
            compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_headline)).assertIsDisplayed()
            compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_coming_soon)).assertDoesNotExist()
        } else {
            compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_coming_soon)).assertIsDisplayed().assertHasNoClickAction()
        }
    }

    private fun checkTabWithoutHeader(label: String) {
        compose.onNodeWithContentDescription(label).assertIsSelected().assertIsDisplayed()
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.reminder_back)).assertDoesNotExist()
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

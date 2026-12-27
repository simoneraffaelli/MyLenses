package sr.app.mylenses

import androidx.activity.BackEventCompat
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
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
                if (label == shop) checkShop() else checkTabWithoutHeader(label)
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
                if (label == shop) {
                    compose.onNodeWithTag("shop-opening").assertDoesNotExist()
                    compose.onNodeWithTag("shop-catalog").assertExists()
                    pressBack()
                } else close.performClick()
                compose.waitUntil(10_000) {
                    var focused = false
                    scenario.onActivity { focused = it.hasWindowFocus() }
                    focused
                }
                tab.assertIsSelected()
                if (label == shop) compose.onNodeWithTag("shop-catalog").assertIsDisplayed()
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
    fun catalogSearchSurvivesVisitingFavoritesAndClears() {
        assumeTrue(BuildConfig.DEBUG)
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
            checkShop()
            val search = compose.onNode(hasSetTextAction())
            search.performTextReplacement("no match")
            awaitText(app.getString(R.string.shop_no_matches))
            compose.onNodeWithText(app.getString(R.string.shop_no_matches)).assertExists()
            search.performTextReplacement("toric luma")
            search.performImeAction()
            awaitText("Vela Toric")
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.favorite_tab)).performClick()
            compose.onNodeWithText(app.getString(R.string.shop_catalog)).performClick()
            awaitText("Vela Toric")
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
            compose.onNodeWithContentDescription(app.getString(R.string.shop_clear)).performClick()
            awaitText("Aria Daily")
            compose.onNodeWithText("Aria Daily").assertExists()
        }
    }

    @Test
    fun offlineDemoComparesOneFormatAndFiltersCatalogAfterRecreation() {
        assumeTrue(BuildConfig.DEBUG)
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription(MyLensesApp.instance.getString(R.string.nav_shop)).performClick()
            checkShop()
            compose.onNodeWithTag("shop-catalog").performScrollToNode(hasText("Aria Daily"))
            compose.onNodeWithText("Aria Daily").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription(app.getString(R.string.reminder_back)).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.shop_estimate)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Corallo").performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText("Laguna").performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText(app.getString(R.string.shop_price_recheck), substring = true)
                .performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            pressBack()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Corallo")).fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithTag("shop-catalog").performScrollToIndex(0)
            val catalog = app.getString(R.string.shop_catalog)
            compose.onNodeWithText(catalog).performClick()
            scenario.recreate()
            compose.onNodeWithText(catalog).assertIsSelected()
            compose.onNode(hasSetTextAction()).performTextReplacement("Vela")
            awaitText("Vela Toric")
            compose.onNodeWithText("Vela Toric").assertExists()
            compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        }
    }

    @Test
    fun shopDisclosureCanBeReadFromBothTabsAndClosedWithoutChangingThem() {
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(app.getString(R.string.nav_shop)).performClick()
            for (id in listOf(R.string.shop_catalog, R.string.favorite_tab)) {
                val tab = compose.onNodeWithText(app.getString(id))
                tab.performClick()
                compose.onNodeWithContentDescription(app.getString(R.string.catalog_info_open)).performClick()
                compose.onNodeWithText(app.getString(R.string.catalog_disclosure)).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(app.getString(R.string.shop_comparison_rules)).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(app.getString(R.string.catalog_verify)).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(app.getString(R.string.catalog_ok)).performScrollTo().performClick()
                tab.assertIsSelected()
            }
        }
    }

    @Test
    fun combinedTypeFiltersAndSpecificPackComparison() {
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(app.getString(R.string.nav_shop)).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag("shop-filters") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(app.getString(R.string.catalog_filters)).performClick()
            for (id in listOf(R.string.catalog_toric, R.string.catalog_multifocal)) {
                awaitText(app.getString(id))
                compose.onNodeWithText(app.getString(id)).performScrollTo().performClick()
            }
            val result = app.getString(R.string.catalog_apply, 1)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(result) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(result).performScrollTo().performClick()
            awaitText("Luce Toric Multifocal")
            compose.onNodeWithText("Luce Toric Multifocal").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.catalog_reset)).performScrollTo().performClick()
            awaitText("Aria Daily")
            compose.onNodeWithText("Aria Daily").performScrollTo().performClick()
            val ninety = app.resources.getQuantityString(R.plurals.shop_lenses, 90, 90)
            compose.onNodeWithText(ninety).performScrollTo().performClick()
            compose.onNodeWithText(app.getString(R.string.catalog_formats)).performScrollTo().performClick()
            val row = app.getString(
                R.string.shop_format, app.resources.getQuantityString(R.plurals.shop_boxes, 2, 2),
                app.resources.getQuantityString(R.plurals.shop_lenses, 30, 30)
            )
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.onNodeWithText(row, substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    private fun ActivityScenario<MainActivity>.checkBackExits() {
        pressBackUnconditionally()
        // Android can either finish the root activity or move the task to the background.
        compose.waitUntil(10_000) { state <= Lifecycle.State.CREATED }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun checkShop() {
        val app = MyLensesApp.instance
        compose.onNodeWithContentDescription(app.getString(R.string.nav_shop)).assertIsSelected()
        compose.onNodeWithText(app.getString(R.string.nav_shop)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.catalog_market)).assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText(app.getString(R.string.shop_catalog)).assertIsSelected()
        compose.onNodeWithText(app.getString(R.string.shop_demo)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.shop_click_choice)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.shop_coming_soon)).assertDoesNotExist()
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

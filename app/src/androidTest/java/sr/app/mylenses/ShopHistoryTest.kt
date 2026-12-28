package sr.app.mylenses

import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShopHistoryTest {
    @get:Rule
    val compose = createEmptyComposeRule(ComposeUiTestConfig())

    @Test
    fun offlineHistoryIsSeparateFromTheSellerLinkAndSupportsDailyNavigation() {
        assumeTrue(BuildConfig.DEBUG)
        grantNotificationPermission()
        val app = MyLensesApp.instance
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(app.getString(R.string.nav_shop)).performClick()
            compose.onNodeWithText("Aria Daily").performScrollTo().performClick()
            compose.onNodeWithText("Iris").assertHasNoClickAction()
            val disclosures = compose.onAllNodes(hasText(app.getString(R.string.shop_history)))
            val title = compose.onNodeWithText(app.getString(R.string.shop_history_product))
            title.assertDoesNotExist()
            disclosures[0].performScrollTo().performClick()
            title.assertExists()
            val last = app.getString(R.string.shop_history_last, "").trim()
            val minimum = app.getString(R.string.shop_history_minimum, "").trim()
            compose.onNodeWithText(last, substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(minimum, substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            val next = compose.onNodeWithContentDescription(app.getString(R.string.shop_history_next))
            next.performScrollTo().assertIsNotEnabled()
            compose.onNodeWithContentDescription(app.getString(R.string.shop_history_previous)).performClick()
            next.assertIsEnabled().performClick()
            next.assertIsNotEnabled()
            disclosures[0].performScrollTo().performClick()
            title.assertDoesNotExist()
        }
    }
}

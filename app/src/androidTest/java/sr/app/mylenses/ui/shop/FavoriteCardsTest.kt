package sr.app.mylenses.ui.shop

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.store.StoreFormat

@RunWith(AndroidJUnit4::class)
class FavoriteCardsTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun unavailablePackCanBeUnlinkedAndRemovedWithoutOpeningAComparison() {
        val app = MyLensesApp.instance
        val saved = FavoriteFormat("aria", "Aria Daily", "Luma", StoreFormat(30, 1))
        val writes = mutableListOf<Pair<FavoriteFormat, Boolean>>()
        val controls = FavoriteControls(FavoriteList(listOf(saved), saved), 1,
            save = { item, enabled -> writes.add(item to enabled) },
            link = { item, enabled -> writes.add(item to enabled) })
        compose.setContent {
            IndacoScreen {
                LazyColumn {
                    favoriteItems(controls, ShopState(entered = true), "") { error("Unavailable") }
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.favorite_unavailable)).performScrollTo()
        compose.onNodeWithText(app.getString(R.string.shop_compare)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.favorite_link)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.favorite_remove)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(saved to false, saved to false), writes) }
    }
}

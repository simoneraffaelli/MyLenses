package sr.app.mylenses.ui.shop

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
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
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreResult

@RunWith(AndroidJUnit4::class)
class FavoriteCardsTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    private val variant = "fadc8305-d8bf-4807-acea-04eab67cd894"
    private val saved = FavoriteFormat(variant, "Aria Daily", "Luma",
        StoreFormat(30, 1, "ed529d9b-3aa5-43ac-94c0-daa03421227c"))

    @Test
    fun redirectComparesTheNewIdButRemovalStillUsesTheSavedId() {
        val app = MyLensesApp.instance
        val option = StoreOption(30, 1, 1, 0, "e9de189d-f974-4c15-8b48-2faa565d14e5", listOf(saved.format.formatId))
        val product = StoreProduct(variant, "Aria Plus", "Luma", listOf(option), variant,
            "477d61cc-4d8a-4800-aa7c-79d8b5a5ff51", "daily", "spherical")
        var compared: Comparison? = null
        var removed: FavoriteFormat? = null
        val controls = FavoriteControls(FavoriteList(listOf(saved), saved), 2,
            save = { item, enabled -> if (!enabled) removed = item },
            link = { _, _ -> error("Unexpected stock change") })
        val state = ShopState(targeted = listOf(product))
        compose.setContent {
            IndacoScreen {
                LazyColumn {
                    favoriteItems(controls, state, "") { compared = it }
                }
            }
        }
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.favorite_low, 2, 2)).performScrollTo()
        compose.onNodeWithText(app.getString(R.string.shop_compare)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.favorite_remove)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(product.select(option), compared)
            assertEquals(saved, removed)
        }
    }

    @Test
    fun unavailablePackCanBeUnlinkedAndRemovedWithoutOpeningAComparison() {
        val app = MyLensesApp.instance
        val writes = mutableListOf<Pair<FavoriteFormat, Boolean>>()
        val controls = FavoriteControls(FavoriteList(listOf(saved), saved), 1,
            save = { item, enabled -> writes.add(item to enabled) },
            link = { item, enabled -> writes.add(item to enabled) })
        compose.setContent {
            IndacoScreen {
                LazyColumn {
                    favoriteItems(controls, ShopState(missingIds = setOf(variant)), "") { error("Unavailable") }
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.favorite_unavailable)).performScrollTo()
        compose.onNodeWithText(app.getString(R.string.shop_compare)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.favorite_link)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.favorite_remove)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(saved to false, saved to false), writes) }
    }

    @Test
    fun offWindowFavoriteWaitsForProofAndDistinguishesRetiredPack() {
        val app = MyLensesApp.instance
        val controls = FavoriteControls(FavoriteList(listOf(saved), saved), 1,
            save = { _, _ -> error("Unexpected favorite change") },
            link = { _, _ -> error("Unexpected stock change") })
        val state = mutableStateOf(ShopState(favoriteLoading = true))
        compose.setContent {
            val current = state.value
            IndacoScreen {
                LazyColumn {
                    favoriteItems(controls, current, "") { error("Unavailable") }
                }
            }
        }
        val absent = compose.onNodeWithText(app.getString(R.string.favorite_unavailable))
        val withdrawn = compose.onNodeWithText(app.getString(R.string.catalog_format_withdrawn))
        compose.onNodeWithText(saved.name).assertExists()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.favorite_low, 1, 1)).performScrollTo()
        compose.mainClock.advanceTimeBy(250)
        val loading = compose.onNodeWithContentDescription(app.getString(R.string.shop_loading))
        loading.performScrollTo()
        absent.assertDoesNotExist()
        withdrawn.assertDoesNotExist()

        compose.runOnIdle {
            state.value = ShopState(favoriteFailure = StoreResult.Failure(StoreError.NETWORK))
        }
        compose.onNodeWithText(app.getString(R.string.shop_error)).performScrollTo()
        loading.assertDoesNotExist()
        absent.assertDoesNotExist()
        withdrawn.assertDoesNotExist()

        // Same units and boxes, different format UUID and no explicit redirect.
        val changed = StoreOption(30, 1, 1, 0, "e9de189d-f974-4c15-8b48-2faa565d14e5", emptyList())
        val product = StoreProduct(variant, "Aria Daily", "Luma", listOf(changed), variant,
            "477d61cc-4d8a-4800-aa7c-79d8b5a5ff51", "daily", "spherical")
        compose.runOnIdle { state.value = ShopState(targeted = listOf(product)) }
        withdrawn.performScrollTo()
        absent.assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.shop_compare)).assertDoesNotExist()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.favorite_low, 1, 1)).performScrollTo()
    }
}

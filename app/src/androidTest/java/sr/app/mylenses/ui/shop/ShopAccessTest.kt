package sr.app.mylenses.ui.shop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionPolicy
import sr.app.mylenses.ui.settings.SettingsScreen
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.MotionPreferences

@RunWith(AndroidJUnit4::class)
class ShopAccessTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    private fun ariaCard() = compose.onNodeWithText("Aria Daily").also {
        compose.onNodeWithTag("shop-catalog").performScrollToNode(hasText("Aria Daily"))
    }

    @Test
    fun remoteSwitchClosesAnOpenComparisonAndReopensWithoutStaleOffers() {
        val access = MutableStateFlow(false)
        val model = ShopViewModel(AppShopSource)
        compose.setContent {
            IndacoScreen { ShopDestination(access) { model } }
        }
        val comingSoon = compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_coming_soon))
        comingSoon.assertIsDisplayed()
        compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        compose.runOnIdle { access.value = true }
        ariaCard().performScrollTo().performClick()
        compose.onNodeWithText("Iris").assertExists()
        compose.runOnIdle { access.value = false }
        comingSoon.assertIsDisplayed()
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle {
            check(model.uiState.value.context == null)
            access.value = true
        }
        ariaCard().assertExists()
        compose.onNodeWithText("Iris").assertDoesNotExist()
    }

    @Test
    fun slowOpeningAndRetryNeverExposeControlsBeforeTheAccessDecision() {
        val first = CompletableDeferred<Unit>()
        val retry = CompletableDeferred<Unit>()
        val source = object : ShopSource by AppShopSource {
            var reads = 0
            override suspend fun markets(revision: String?): StoreResult<StoreMarkets> {
                if (++reads == 1) {
                    first.await()
                    return StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
                }
                retry.await()
                return AppShopSource.markets(revision)
            }
        }
        val model = ShopViewModel(source)
        val app = MyLensesApp.instance
        val placeholder = compose.onNodeWithTag("shop-opening")
        fun noControls() {
            for (tag in listOf("shop-all", "shop-favorites", "shop-search", "shop-filters")) {
                compose.onNodeWithTag(tag, useUnmergedTree = true).assertDoesNotExist()
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(1f)) {
                IndacoScreen(darkTheme = true) { ShopRoute(model) }
            }
        }
        compose.mainClock.advanceTimeBy(64)
        noControls()
        placeholder.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(200)
        placeholder.assertIsDisplayed().assertHasNoClickAction()
            .assertContentDescriptionEquals(app.getString(R.string.shop_loading))
        noControls()
        compose.runOnUiThread { first.complete(Unit) }
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(app.getString(R.string.shop_paused)).assertIsDisplayed()
        placeholder.assertDoesNotExist()
        noControls()
        compose.onNodeWithTag("shop-retry").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(250)
        placeholder.assertIsDisplayed()
        noControls()
        compose.runOnIdle { retry.complete(Unit) }
        ariaCard().assertExists()
        placeholder.assertDoesNotExist()
        compose.runOnIdle { check(source.reads == 2) }
    }

    @Test
    fun pauseReplacesComparisonAndRetryReopensCatalog() {
        val source = object : ShopSource by AppShopSource {
            var paused = false
            override suspend fun markets(revision: String?): StoreResult<StoreMarkets> = if (paused) {
                StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
            } else AppShopSource.markets(revision)
        }
        val model = ShopViewModel(source)
        val app = MyLensesApp.instance
        compose.setContent { IndacoScreen { ShopRoute(model) } }
        ariaCard().performScrollTo().performClick()
        compose.onNodeWithText("Iris").assertExists()
        compose.runOnIdle {
            source.paused = true
            model.refresh()
        }
        compose.onNodeWithText(app.getString(R.string.shop_paused)).assertIsDisplayed()
        compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle { source.paused = false }
        compose.onNodeWithText(app.getString(R.string.shop_try)).performScrollTo().performClick()
        ariaCard().assertExists()
    }

    @Test
    fun foregroundChecksBeforeDisplayingAnythingAfterARevocation() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val source = object : ShopSource by AppShopSource {
            var denied = false
            override suspend fun markets(revision: String?): StoreResult<StoreMarkets> =
                if (denied) StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE) else AppShopSource.markets(revision)
        }
        val model = ShopViewModel(source)
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { IndacoScreen { ShopRoute(model) } }
        }
        ariaCard().performScrollTo().performClick()
        compose.onNodeWithText("Iris").assertExists()
        compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            check(model.uiState.value.context == null)
            source.denied = true
        }
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_paused)).assertIsDisplayed()
        compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        compose.onNodeWithText("Iris").assertDoesNotExist()
    }

    @Test
    fun repeatedDetailConflictHidesTheCatalogUntilAnExplicitRetry() {
        val source = object : ShopSource by AppShopSource {
            var attempts = 0
            override suspend fun detail(request: StoreRequest<StoreDetail>): StoreResult<StoreDetail> {
                attempts++
                return StoreResult.Failure(StoreError.CATALOG_CHANGED)
            }
        }
        val model = ShopViewModel(source)
        compose.setContent { IndacoScreen { ShopRoute(model) } }
        ariaCard().performScrollTo().performClick()
        compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_changed)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle { check(source.attempts == 2) }
        compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_try)).performScrollTo().performClick()
        ariaCard().assertExists()
    }

    @Test
    fun liveRenewalStallRemovesAnOpenComparisonAtTheFirstDeadline() {
        var elapsed = 0L
        val gate = CompletableDeferred<Unit>()
        val source = object : ShopSource {
            override val mode = "catalog"
            @Volatile var marketsRead = 0

            private fun <T> live(result: StoreResult<T>, ttl: Long = 30_000): StoreResult.Loaded<T> {
                check(result is StoreResult.Loaded<T>)
                return result.copy(context = result.context.copy(mode = mode, publishable = true), ttlMillis = ttl)
            }

            override suspend fun markets(revision: String?): StoreResult<StoreMarkets> {
                if (++marketsRead > 1) gate.await()
                val checked = live(AppShopSource.markets(revision))
                return checked.copy(data = checked.data.copy(publishable = true))
            }

            override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) =
                live(AppShopSource.products(request))

            override suspend fun detail(request: StoreRequest<StoreDetail>) = live(AppShopSource.detail(request), 11_000)

            override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) =
                live(AppShopSource.offers(request))
        }
        val model = ShopViewModel(source, elapsedMillis = { elapsed })
        compose.setContent { IndacoScreen { ShopRoute(model) } }
        ariaCard().performScrollTo().performClick()
        compose.onNodeWithText("Iris").assertExists()
        compose.waitUntil(8_000) { source.marketsRead == 2 }
        compose.runOnIdle {
            check(model.uiState.value.offers.isNotEmpty())
            // Hold the clock one second before the 11 s deadline, including while drawing.
            elapsed = 10_000
        }
        compose.waitUntil(8_000) { model.uiState.value.failure?.reason == StoreError.EXPIRED }
        gate.complete(Unit)
        compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle {
            check(source.marketsRead == 2)
            elapsed = 11_000
            check(model.uiState.value.context == null)
        }
        compose.onNodeWithText(MyLensesApp.instance.getString(R.string.shop_changed)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun clickChoiceStartsOffAndCanBeRevokedInSettingsEvenWithShopDisabled() {
        val app = MyLensesApp.instance
        val preferences = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(data.value).also { data.value = it }
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val clicks = remember {
                StoreClicks(preferences, { error("Unexpected token") }, { _, _, _, _ -> error("Unexpected click") },
                    scope, storeEnabled = { false })
            }
            IndacoScreen {
                SettingsScreen(
                    theme = AppTheme.SYSTEM, time = "10:00", saving = false,
                    readFailed = false, notificationsEnabled = true, motion = MotionPreferences(),
                    hasTilt = true, systemMotion = true, onAnimations = {}, onTilt = {},
                    autoRotate = true, onRotate = {}, onTheme = {}, onTime = {}, onNotifications = {},
                    onBack = {}, shopClicks = clicks
                )
            }
        }
        val toggle = compose.onNodeWithText(app.getString(R.string.shop_click_choice))
        toggle.performScrollTo().assertIsOff().performClick()
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()
    }
}

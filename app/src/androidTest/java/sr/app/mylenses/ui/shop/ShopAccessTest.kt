package sr.app.mylenses.ui.shop

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.settings.SettingsScreen
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.MotionPreferences

@RunWith(AndroidJUnit4::class)
class ShopAccessTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun pauseReplacesComparisonAndRetryReopensDeals() {
        val source = object : ShopSource by PilotSource {
            var paused = false
            override suspend fun markets(): StoreResult<StoreMarkets> = if (paused) {
                StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
            } else PilotSource.markets()
        }
        val model = ShopViewModel(source, SavedStateHandle())
        val app = MyLensesApp.instance
        compose.setContent { IndacoScreen { ShopRoute(model) } }
        compose.onNodeWithText("Aria Daily").performScrollTo().performClick()
        compose.onNodeWithText("Iris").assertExists()
        compose.runOnIdle {
            source.paused = true
            model.refresh()
        }
        compose.onNodeWithText(app.getString(R.string.shop_paused)).assertIsDisplayed()
        compose.onNodeWithText("Aria Daily").assertDoesNotExist()
        compose.onNodeWithText("Iris").assertDoesNotExist()
        compose.runOnIdle { source.paused = false }
        compose.onNodeWithText(app.getString(R.string.shop_try)).performClick()
        compose.onNodeWithText("Aria Daily").assertExists()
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
                StoreClicks(preferences, { error("Unexpected token") }, { _, _, _ -> error("Unexpected click") },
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

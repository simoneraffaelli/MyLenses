package sr.app.mylenses

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.text.NumberFormat
import java.util.Locale
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.home.CuriosityCard
import sr.app.mylenses.ui.home.HomeLabels
import sr.app.mylenses.ui.home.HomeScreen
import sr.app.mylenses.ui.home.HomeUiState
import sr.app.mylenses.ui.home.IndacoOrb
import sr.app.mylenses.ui.home.rememberPairFill
import sr.app.mylenses.ui.motion.Artwork
import sr.app.mylenses.ui.motion.HomeMotion
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionPolicy
import sr.app.mylenses.ui.motion.motionTarget
import sr.app.mylenses.ui.motion.motionTouch
import sr.app.mylenses.ui.motion.rememberHomeMotion
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.curiosities.Curiosity

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    private val app get() = MyLensesApp.instance

    @Test
    fun pillsFillOnEntryAndForANewPairOnlyOnceHomeIsVisible() {
        compose.mainClock.autoAdvance = false
        var id by mutableStateOf(1L)
        var ready by mutableStateOf(true)
        var enabled by mutableStateOf(true)
        lateinit var fill: State<Float>
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(if (enabled) 1f else 0f)) {
                fill = rememberPairFill(id, ready)
            }
        }
        fun after(ms: Long): Float {
            compose.mainClock.advanceTimeBy(ms)
            return compose.runOnUiThread { fill.value }
        }
        assertTrue(after(240) in 0.01f..0.99f)
        assertEquals(1f, after(600), 0f)
        compose.runOnUiThread { ready = false }
        assertEquals(1f, after(100), 0f)
        compose.runOnUiThread { ready = true }
        assertEquals(1f, after(100), 0f)
        compose.runOnUiThread {
            ready = false
            id = 2L
        }
        assertEquals(0f, after(900), 0f)
        compose.runOnUiThread { ready = true }
        assertTrue(after(240) in 0.01f..0.99f)
        assertEquals(1f, after(600), 0f)
        compose.runOnUiThread {
            enabled = false
            id = 3L
        }
        assertEquals(1f, after(32), 0f)
    }

    @Test
    fun visibleOrbKeepsAdvancingWhenASheetCapsHomeAtStarted() {
        compose.mainClock.autoAdvance = false
        var state by mutableStateOf(Lifecycle.State.RESUMED)
        lateinit var motion: HomeMotion
        compose.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides rememberLifecycleOwner(maxLifecycle = state),
                LocalMotion provides MotionPolicy(1f)
            ) {
                motion = rememberHomeMotion()
            }
        }
        compose.runOnUiThread { motion.visible(Artwork.Orb, true) }
        fun elapsedAfterFrames(): Float {
            compose.mainClock.advanceTimeBy(320)
            return compose.runOnUiThread { motion.frame.seconds }
        }
        val before = elapsedAfterFrames()
        assertTrue(before > 0f)
        compose.runOnUiThread { state = Lifecycle.State.STARTED }
        val covered = elapsedAfterFrames()
        assertTrue(covered > before + 0.2f)
        compose.runOnUiThread { state = Lifecycle.State.RESUMED }
        assertTrue(elapsedAfterFrames() > covered + 0.2f)
    }

    @Test
    fun setaDrawsLightRespondsToTouchAndStopsWithAnimationsDisabled() {
        compose.mainClock.autoAdvance = false
        var enabled by mutableStateOf(true)
        lateinit var motion: HomeMotion
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(if (enabled) 1f else 0f)) {
                motion = rememberHomeMotion()
                IndacoOrb(motion, true, Modifier.size(200.dp).background(Color.Black).testTag("seta"))
            }
        }
        val orb = compose.onNodeWithTag("seta")
        compose.mainClock.advanceTimeBy(320)
        orb.assertIsDisplayed().assertHasNoClickAction()
        val pixels = orb.captureToImage().toPixelMap()
        var highlights = 0
        for (x in 0 until pixels.width step 2) for (y in 0 until pixels.height step 2) {
            val pixel = pixels[x, y]
            if (pixel.blue > 0.9f && pixel.green > 0.8f) highlights++
        }
        assertTrue("Missing luminous threads", highlights > 10)
        orb.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(160)
        compose.runOnUiThread {
            assertTrue(motion.orbFrame.lift > 0f)
            assertTrue(motion.orbFrame.travel > motion.orbFrame.seconds)
            enabled = false
        }
        compose.mainClock.advanceTimeBy(64)
        val paused = compose.runOnUiThread { motion.orbFrame }
        compose.mainClock.advanceTimeBy(320)
        compose.runOnUiThread { assertEquals(paused, motion.orbFrame) }
    }

    @Test
    fun verticalGestureOverArtworkScrollsAndStopsVisibilityTracking() {
        lateinit var motion: HomeMotion
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(1f, true)) {
                motion = remember { HomeMotion() }
                Column(Modifier.height(180.dp).testTag("scroll").verticalScroll(rememberScrollState())) {
                    Box(
                        Modifier.size(160.dp).testTag("orb")
                            .motionTarget(motion, Artwork.Orb).motionTouch(motion, true)
                    )
                    Spacer(Modifier.height(480.dp))
                }
            }
        }
        compose.waitUntil(5_000) { motion.inViewport }
        val orb = compose.onNodeWithTag("orb")
        orb.assertIsDisplayed().performTouchInput { swipeUp(durationMillis = 120) }
        // Even a display that suppresses fling must carry the item completely out of the viewport.
        compose.onNodeWithTag("scroll").performTouchInput { swipeUp() }
        compose.waitUntil(5_000) { !motion.inViewport }
        orb.assertIsNotDisplayed()
        orb.performScrollTo()
        compose.waitUntil(5_000) { motion.inViewport }
        orb.assertIsDisplayed()
    }

    @Test
    fun swissItalianUsesItalianLabelsAndPluralForms() {
        val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("it-CH")) }
        val resources = app.createConfigurationContext(config).resources
        assertEquals("Prossimo cambio", resources.getString(R.string.home_next))
        assertEquals("1 lente", resources.getQuantityString(R.plurals.home_stock, 1, 1))
        assertEquals("2 lenti", resources.getQuantityString(R.plurals.home_stock, 2, 2))
        assertEquals("Impostazioni", resources.getString(R.string.settings_title))
    }

    @Test
    fun activePairRendersBothExpiryLabelsAcrossLocaleChanges() {
        val opened = DateTime(2026, 12, 10, 8, 0, DateTimeZone.UTC)
        val pair = LensPair(
            Lens(Type.Left, Duration.monthly, opened),
            Lens(Type.Right, Duration.monthly, opened),
            true, 42L
        )
        var selectedLocale by mutableStateOf(Locale.forLanguageTag("fa-IR"))
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply { setLocale(selectedLocale) }
            CompositionLocalProvider(LocalConfiguration provides config) {
                IndacoScreen {
                    HomeScreen(
                        HomeUiState(pair, 8), opened.toLocalDate(), HomeLabels("Left", "Right", "Facts"),
                        emptyList(), false, onSettings = {}, onStocks = {}, onAdd = {}, onEdit = { _, _ -> }
                    )
                }
            }
        }
        for (tag in listOf("fa-IR", "dz-BT", "it-IT", "en-US")) {
            compose.runOnIdle { selectedLocale = Locale.forLanguageTag(tag) }
            compose.onNodeWithText("Left").assertExists()
            compose.onNodeWithText("Right").assertExists()
        }
        compose.onNodeWithText("January 10").assertExists()
    }

    @Test
    fun summaryTracksBothExpiriesWhenLeftExpiresFirst() = checkStaggeredExpiries(Type.Left)

    @Test
    fun summaryTracksBothExpiriesWhenRightExpiresFirst() = checkStaggeredExpiries(Type.Right)

    private fun checkStaggeredExpiries(first: Type) {
        val opened = DateTime(2026, 12, 10, 8, 0, DateTimeZone.UTC)
        fun lens(eye: Type) = Lens(eye, Duration.weekly, if (eye == first) opened else opened.plusDays(1))
        val pair = LensPair(lens(Type.Left), lens(Type.Right), true, 42L)
        var day by mutableStateOf(opened.plusDays(6).toLocalDate())
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply { setLocale(Locale.US) }
            CompositionLocalProvider(LocalConfiguration provides config) {
                IndacoScreen {
                    HomeScreen(
                        HomeUiState(pair, 8), day, HomeLabels("Left", "Right", "Facts"),
                        emptyList(), false, onSettings = {}, onStocks = {}, onAdd = {}, onEdit = { _, _ -> }
                    )
                }
            }
        }

        val expires17 = app.getString(R.string.home_expires, "Dec 17")
        val expires18 = app.getString(R.string.home_expires, "Dec 18")
        val expired17 = app.getString(R.string.home_expired, "Dec 17")
        val expired18 = app.getString(R.string.home_expired, "Dec 18")
        val today = app.getString(R.string.editor_expires_today)
        val single = if (first == Type.Left) R.string.home_left else R.string.home_right

        fun checkDay(date: Int, caption: Int, title: Int, detail: Int, earlier: String, later: String) {
            compose.runOnIdle { day = day.withDayOfMonth(date) }
            compose.onNode(
                hasText(app.getString(caption)) and hasText(app.getString(title)) and hasText(app.getString(detail))
            ).assertExists()
            compose.onNode(hasText("Left") and hasText(if (first == Type.Left) earlier else later)).assertExists()
            compose.onNode(hasText("Right") and hasText(if (first == Type.Right) earlier else later)).assertExists()
        }

        checkDay(16, R.string.home_next, R.string.home_tomorrow, single, expires17, expires18)
        checkDay(17, R.string.home_next, R.string.editor_today, single, today, expires18)
        checkDay(18, R.string.home_your_lenses, R.string.home_replace, R.string.home_both, expired17, today)
        for (date in listOf(19, 27)) {
            checkDay(date, R.string.home_late, R.string.home_replace, R.string.home_both, expired17, expired18)
        }
    }

    @Test
    fun onlyPencilsEditAndChangingTheDayRefreshesBothCards() {
        val opened = DateTime(2026, 12, 10, 8, 0, DateTimeZone.UTC)
        val pair = LensPair(
            Lens(Type.Left, Duration.monthly, opened),
            Lens(Type.Right, Duration.monthly, opened),
            true, 42L
        )
        var day by mutableStateOf(opened.plusDays(3).toLocalDate())
        var state by mutableStateOf(HomeUiState())
        val edits = mutableListOf<Pair<Long, Type>>()
        var adds = 0
        compose.setContent {
            IndacoScreen {
                HomeScreen(
                    state, day, HomeLabels("Left", "Right", "Facts"), emptyList(), true,
                    onSettings = {}, onStocks = {}, onAdd = { adds++ },
                    onEdit = { id, eye -> edits.add(id to eye) }
                )
            }
        }
        val empty = compose.onNodeWithText(app.getString(R.string.home_add))
        compose.onNodeWithText(app.getString(R.string.home_loading)).assertIsDisplayed()
        empty.assertDoesNotExist()
        compose.onNodeWithText("Facts").assertDoesNotExist()
        compose.runOnIdle { state = HomeUiState(stocks = 0) }
        empty.performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, adds)
            state = HomeUiState(pair, 8)
        }
        empty.assertDoesNotExist()
        val days = NumberFormat.getIntegerInstance(app.resources.configuration.locales[0]).format(28)
        val card = compose.onNode(hasText("Left") and hasText(days))
        card.assertHasNoClickAction().performScrollTo().performTouchInput {
            click(center)
            swipeLeft()
        }
        compose.onNode(hasText("Right") and hasText(days)).assertHasNoClickAction()
        compose.onNodeWithText(app.getString(R.string.home_both)).assertExists()
        compose.runOnIdle { assertEquals(emptyList<Pair<Long, Type>>(), edits) }
        for (label in listOf(R.string.home_edit_left, R.string.home_edit_right)) {
            compose.onNodeWithContentDescription(app.getString(label)).performScrollTo().performClick()
        }
        compose.runOnIdle {
            assertEquals(listOf(42L to Type.Left, 42L to Type.Right), edits)
            day = opened.plusDays(30).toLocalDate()
        }
        compose.onNodeWithText(app.getString(R.string.home_tomorrow)).assertExists()
        compose.runOnIdle { day = day.plusDays(1) }
        compose.onNodeWithText(app.getString(R.string.editor_today)).assertExists()
        compose.runOnIdle { day = day.plusDays(1) }
        compose.onNodeWithText(app.getString(R.string.home_late)).assertExists()
    }

    @Test
    fun manualFactsStillWorkWhenRotationIsOffAndSingleFactsHaveNoAction() {
        var facts by mutableStateOf(listOf(Curiosity("cur-1", "One"), Curiosity("cur-2", "Two")))
        compose.setContent {
            IndacoScreen { CuriosityCard("Facts", facts, autoRotate = false) }
        }
        val first = if (compose.onAllNodes(hasText("One")).fetchSemanticsNodes().isEmpty()) "Two" else "One"
        val next = if (first == "One") "Two" else "One"
        compose.onNodeWithText(first).performClick()
        compose.onNodeWithText(next).assertIsDisplayed().performTouchInput { swipeLeft() }
        compose.onNodeWithText(first).assertIsDisplayed()
        compose.runOnIdle { facts = listOf(Curiosity("cur-50", "Only one")) }
        compose.onNodeWithText("Only one").assertIsDisplayed().assertHasNoClickAction()
        compose.runOnIdle { facts = emptyList() }
        compose.onNodeWithText("Facts").assertDoesNotExist()
    }

    @Test
    fun longFactIsReachableAtDoubleTextSize() {
        val long = "An example from the catalog. ".repeat(10).trim()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                IndacoScreen {
                    HomeScreen(
                        HomeUiState(stocks = 1), DateTime.now().toLocalDate(),
                        HomeLabels("Left", "Right", "Facts"), listOf(Curiosity("cur-123", long)), false,
                        onSettings = {}, onStocks = {}, onAdd = {}, onEdit = { _, _ -> }
                    )
                }
            }
        }
        compose.onNodeWithText(long).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.home_stock, 1, 1))
            .performScrollTo().assertIsDisplayed()
    }
}

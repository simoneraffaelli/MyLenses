package sr.app.mylenses

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.joda.time.DateTime
import org.joda.time.LocalDate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.addnewlenses.LensEditorBottomSheetFragment
import sr.app.mylenses.ui.charts.ChartsFragment
import sr.app.mylenses.ui.stocks.StocksBottomSheetFragment
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.view.CarouselTextView
import java.text.NumberFormat

internal fun grantNotificationPermission() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
    }
}

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule(ComposeUiTestConfig())

    private val app get() = MyLensesApp.instance

    @Before
    fun setUp() = grantNotificationPermission()

    @Test
    fun detachingTheCarouselLeavesUnrelatedCallbacksAlone() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val callback = java.util.concurrent.CountDownLatch(1)
            scenario.onActivity { activity ->
                val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                val carousel = CarouselTextView(activity)
                carousel.textList = emptyArray()
                assertEquals("", carousel.randomText)
                root.addView(carousel)
                root.post { callback.countDown() }
                root.removeView(carousel)
            }
            assertTrue(callback.await(5, java.util.concurrent.TimeUnit.SECONDS))
            scenario.recreate()
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun openNewLensesAndReturnHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed())).perform(click())
            scenario.awaitEditor(R.string.editor_save_new)
            compose.onNodeWithText(app.getString(R.string.editor_remove)).assertDoesNotExist()
            compose.onNodeWithContentDescription(app.getString(R.string.editor_calendar)).performClick()
            val cancel = compose.onNodeWithText(app.getString(R.string.editor_cancel))
            cancel.performClick()
            // Let Compose dispose the calendar window before checking native dialog focus.
            cancel.assertDoesNotExist()
            scenario.awaitEditor(R.string.editor_save_new)
            eye("left").assertIsSelected()
            pressBack()
            scenario.await("closed editor") { it.editor() == null && it.hasWindowFocus() }
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed()))
        }
    }

    private val MainActivity.screens
        get() = supportFragmentManager.findFragmentById(R.id.main_activity_nav_host_fragment)
            ?.childFragmentManager?.fragments.orEmpty()

    private fun ActivityScenario<MainActivity>.await(description: String, ready: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10000
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(50)
        }
        fail("Timed out waiting for $description")
    }

    private fun MainActivity.sheet() = screens.filterIsInstance<StocksBottomSheetFragment>()
        .firstOrNull { it.isResumed }?.view

    private fun ActivityScenario<MainActivity>.awaitStockInput() {
        await("focused stock dialog") { it.sheet()?.hasWindowFocus() == true }
        val label = app.getString(R.string.stocks_available)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasContentDescription(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun ActivityScenario<MainActivity>.openStockSheet() {
        onActivity { it.findViewById<View>(R.id.stocks).performClick() }
        awaitStockInput()
    }

    private fun MainActivity.editor() = screens.filterIsInstance<LensEditorBottomSheetFragment>()
        .singleOrNull { it.isResumed }

    private fun ActivityScenario<MainActivity>.awaitEditor(action: Int) {
        compose.waitUntil(10_000) {
            var focused = false
            onActivity { focused = it.editor()?.view?.hasWindowFocus() == true }
            focused
        }
        val label = app.getString(action)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun ActivityScenario<MainActivity>.editPair() {
        onActivity {
            if (!it.findViewById<View>(R.id.actionArea).isShown) {
                it.findViewById<View>(R.id.lensesArea).performClick()
            }
            it.findViewById<View>(R.id.editBtn).performClick()
        }
        awaitEditor(R.string.editor_save_changes)
    }

    private fun eye(key: String) = compose.onNodeWithText(StringsManager.get(key))

    private fun day(date: LocalDate) = compose.onNodeWithContentDescription(
        date.toString("d MMMM yyyy", app.resources.configuration.locales[0])
    )

    private fun durationLabel(duration: Duration) =
        app.resources.getQuantityString(
            R.plurals.editor_duration, duration.days, Duration.labels[duration.ordinal], duration.days
        )

    private fun chooseDuration(duration: Duration) {
        val label = durationLabel(duration)
        if (compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()) return
        compose.onNodeWithContentDescription(app.getString(R.string.editor_type)).performScrollTo().performClick()
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().size == 1 }
    }

    private fun clickEditorAction(label: Int) =
        compose.onNodeWithText(app.getString(label)).performScrollTo().performClick()

    private fun MainActivity.hasStock(count: Int) =
        findViewById<TextView>(R.id.stockAdditonalInfo)?.text?.toString()?.startsWith(count.toString()) == true

    @Test
    fun stockAndLensDraftsSurviveRecreationAndSaveOnce() {
        val lenses = RepositoryManager.lensesRepository
        // Exercise writes only on the fresh test installation.
        runBlocking {
            assertNull(lenses.getActiveLensPair())
            assertEquals(0, lenses.stocks.first())
            assertTrue(lenses.historyBetween(DateTime(0L).toLocalDate(), DateTime.now().toLocalDate()).first().isEmpty())
        }
        val leftDay = DateTime.now().minusDays(2).toLocalDate()
        val rightDay = leftDay.plusDays(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.await("home stock") { it.hasStock(0) }
            scenario.openStockSheet()
            val field = compose.onNodeWithContentDescription(app.getString(R.string.stocks_available))
            val minus = compose.onNodeWithContentDescription(app.getString(R.string.stocks_decrease))
            val plus = compose.onNodeWithContentDescription(app.getString(R.string.stocks_increase))
            val save = compose.onNodeWithText(app.getString(R.string.stocks_save))
            minus.assertIsNotEnabled()
            plus.performClick()
            field.assertTextEquals("1")
            minus.performClick()
            field.assertTextEquals("0")
            plus.performClick()
            compose.onNodeWithContentDescription(app.getString(R.string.sheet_close)).performClick()
            scenario.await("discarded stock draft") { it.sheet() == null && it.hasWindowFocus() }
            assertEquals(0, runBlocking { lenses.stocks.first() })

            scenario.openStockSheet()
            field.assertTextEquals("0").performClick().performTextClearance()
            save.assertIsNotEnabled()
            field.performTextReplacement("8")
            field.performImeAction()
            field.assertTextEquals("8")
            scenario.recreate()
            scenario.awaitStockInput()
            field.assertTextEquals("8")
            save.assertIsEnabled().performScrollTo().performClick()
            scenario.await("saved stock") { it.hasStock(8) && it.sheet() == null && it.hasWindowFocus() }
            onView(withId(R.id.addNewLensesButton)).perform(click())
            scenario.awaitEditor(R.string.editor_save_new)
            eye("left").assertIsSelected()
            day(leftDay).performClick()
            chooseDuration(Duration.biWeekly)
            eye("right").performScrollTo().performClick()
            day(rightDay).performClick()
            chooseDuration(Duration.monthly)
            scenario.recreate()
            scenario.awaitEditor(R.string.editor_save_new)
            eye("right").assertIsSelected()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.monthly)).assertExists()
            eye("left").performScrollTo().performClick()
            day(leftDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.biWeekly)).assertExists()
            clickEditorAction(R.string.editor_save_new)
            scenario.await("one committed pair") { it.hasStock(6) && it.editor() == null && it.hasWindowFocus() }
            scenario.recreate()
            scenario.await("home after recreation") { it.hasStock(6) && it.findViewById<View>(R.id.lensesArea).isClickable }
            val original = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(Duration.biWeekly, original.leftLens.duration)
            assertEquals(Duration.monthly, original.rightLens.duration)
            assertEquals(leftDay, original.leftLens.initDate.toLocalDate())
            assertEquals(rightDay, original.rightLens.initDate.toLocalDate())

            scenario.editPair()
            day(leftDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.biWeekly)).assertExists()
            eye("right").performClick()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.monthly)).assertExists()
            chooseDuration(Duration.quarterly)
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            clickEditorAction(R.string.editor_cancel)
            scenario.awaitEditor(R.string.editor_save_changes)
            eye("right").assertIsSelected()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.quarterly)).assertExists()
            assertEquals(original.id, runBlocking { lenses.getActiveLensPair()?.id })
            clickEditorAction(R.string.editor_save_changes)
            scenario.await("editor closed") { it.editor() == null && it.hasWindowFocus() }
            val edited = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(original.id, edited.id)
            assertEquals(Duration.biWeekly, edited.leftLens.duration)
            assertEquals(Duration.quarterly, edited.rightLens.duration)
            assertEquals(rightDay, edited.rightLens.initDate.toLocalDate())
            scenario.onActivity { it.findViewById<View>(R.id.history).performClick() }
            scenario.await("statistics screen") {
                it.screens.any { screen -> screen is ChartsFragment && screen.isResumed }
            }
            val locale = app.resources.configuration.locales[0]
            val numbers = NumberFormat.getIntegerInstance(locale)
            val total = hasText(app.getString(R.string.charts_total)) and hasText(numbers.format(2))
            compose.waitUntil(10_000) { compose.onAllNodes(total).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(app.getString(R.string.charts_within)) and hasText(numbers.format(2))).assertExists()
            compose.onNode(hasText(app.getString(R.string.charts_overdue)) and hasText(numbers.format(0))).assertExists()
            val percent = NumberFormat.getPercentInstance(locale)
            compose.onNodeWithText(percent.format(1.0)).assertExists()
            for (duration in listOf(Duration.biWeekly, Duration.quarterly)) {
                val label = StringsManager.get(duration.name.lowercase())
                compose.onNode(hasText(label) and hasText(numbers.format(1))).assertExists()
            }
            pressBack()
            scenario.await("home after charts") {
                it.hasStock(6) && it.findViewById<View>(R.id.lensesArea).isClickable &&
                    it.editor() == null && it.sheet() == null && it.hasWindowFocus()
            }
            scenario.editPair()
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            pressBack()
            scenario.awaitEditor(R.string.editor_save_changes)
            assertEquals(original.id, runBlocking { lenses.getActiveLensPair()?.id })
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            clickEditorAction(R.string.editor_remove)
            scenario.await("deactivated pair") {
                it.editor() == null && it.hasWindowFocus() && !it.findViewById<View>(R.id.lensesArea).isClickable
            }
            assertEquals(6, runBlocking { lenses.stocks.first() })
            scenario.openStockSheet()
            compose.onNodeWithText(app.getString(R.string.stocks_reset)).performScrollTo().performClick()
            scenario.await("stock reset") { it.sheet() == null && it.hasStock(0) && it.hasWindowFocus() }
        }
        runBlocking {
            assertNull(lenses.getActiveLensPair())
            val today = DateTime.now().toLocalDate()
            val history = lenses.historyBetween(today.minusDays(89), today).first()
            assertEquals(2, history.size)
            assertTrue(history.all { it.endDate != null })
            assertEquals(0, lenses.stocks.first())
        }
    }
}

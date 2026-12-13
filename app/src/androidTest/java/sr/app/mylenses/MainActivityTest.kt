package sr.app.mylenses

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.Spinner
import android.widget.TextView
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.badoualy.datepicker.DatePickerTimeline
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.joda.time.DateTime
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.addnewlenses.LensEditorBottomSheetFragment
import sr.app.mylenses.ui.addnewlenses.LensFragment
import sr.app.mylenses.ui.addnewlenses.LensFragmentArgs
import sr.app.mylenses.ui.stocks.StocksBottomSheetFragment
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.view.CarouselTextView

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
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.addNewLensesButton)).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.tabLayout)).check(matches(isDisplayed()))
            pressBack()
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

    private fun MainActivity.pages(): Map<Type, View> {
        val editor = screens.filterIsInstance<LensEditorBottomSheetFragment>()
            .firstOrNull { it.isResumed } ?: return emptyMap()
        return editor.childFragmentManager.fragments.filterIsInstance<LensFragment>()
            .filter { it.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && it.view != null }
            .associate { LensFragmentArgs.fromBundle(it.requireArguments()).lensTypeArgKey to it.requireView() }
    }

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
            scenario.await("both lens pages") { activity ->
                val pages = activity.pages()
                pages.size == 2 && pages.values.all { it.findViewById<Spinner>(R.id.spinner).adapter != null }
            }
            scenario.onActivity { activity ->
                activity.pages().forEach { (eye, page) ->
                    val day = if (eye == Type.Left) leftDay else rightDay
                    val duration = if (eye == Type.Left) Duration.biWeekly else Duration.monthly
                    page.findViewById<Spinner>(R.id.spinner).setSelection(duration.ordinal)
                    page.findViewById<DatePickerTimeline>(R.id.datepicker)
                        .setSelectedDate(day.year, day.monthOfYear - 1, day.dayOfMonth)
                }
            }
            scenario.await("editor selections") { activity ->
                val state = activity.screens.filterIsInstance<LensEditorBottomSheetFragment>()
                    .single().viewModel.uiState.value
                state.left?.duration == Duration.biWeekly && state.right?.duration == Duration.monthly &&
                    state.left.start.toLocalDate() == leftDay && state.right.start.toLocalDate() == rightDay
            }
            scenario.recreate()
            scenario.await("restored controls") { activity ->
                val pages = activity.pages()
                pages.size == 2 && pages.all { (eye, page) ->
                    val date = page.findViewById<DatePickerTimeline>(R.id.datepicker)
                    val day = if (eye == Type.Left) leftDay else rightDay
                    val duration = if (eye == Type.Left) Duration.biWeekly else Duration.monthly
                    date.selectedYear == day.year && date.selectedMonth + 1 == day.monthOfYear &&
                        date.selectedDay == day.dayOfMonth &&
                        page.findViewById<Spinner>(R.id.spinner).selectedItemPosition == duration.ordinal
                }
            }
            onView(withId(R.id.saveButton)).perform(click())
            scenario.await("one committed pair") { it.hasStock(6) && it.pages().isEmpty() }
            scenario.recreate()
            scenario.await("home after recreation") { it.hasStock(6) && it.findViewById<View>(R.id.lensesArea).isClickable }
            val original = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(Duration.biWeekly, original.leftLens.duration)
            assertEquals(Duration.monthly, original.rightLens.duration)
            assertEquals(leftDay, original.leftLens.initDate.toLocalDate())
            assertEquals(rightDay, original.rightLens.initDate.toLocalDate())

            scenario.onActivity {
                it.findViewById<View>(R.id.lensesArea).performClick()
                it.findViewById<View>(R.id.editBtn).performClick()
            }
            scenario.await("edit existing pair") { activity ->
                val pages = activity.pages()
                pages[Type.Left]?.findViewById<Spinner>(R.id.spinner)?.selectedItemPosition == Duration.biWeekly.ordinal &&
                    pages[Type.Right]?.findViewById<Spinner>(R.id.spinner)?.selectedItemPosition == Duration.monthly.ordinal
            }
            scenario.onActivity {
                it.pages().getValue(Type.Right).findViewById<Spinner>(R.id.spinner).setSelection(Duration.quarterly.ordinal)
            }
            scenario.await("new right duration") {
                it.screens.filterIsInstance<LensEditorBottomSheetFragment>().single()
                    .viewModel.uiState.value.right?.duration == Duration.quarterly
            }
            onView(withId(R.id.saveButton)).perform(click())
            scenario.await("editor closed") { it.screens.none { screen -> screen is LensEditorBottomSheetFragment } }
            val edited = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(original.id, edited.id)
            assertEquals(Duration.biWeekly, edited.leftLens.duration)
            assertEquals(Duration.quarterly, edited.rightLens.duration)
            assertEquals(rightDay, edited.rightLens.initDate.toLocalDate())
            scenario.onActivity { it.findViewById<View>(R.id.history).performClick() }
            scenario.await("history chart") { it.findViewById<View>(R.id.barChart)?.isShown == true }
            pressBack()
            scenario.await("home after charts") {
                it.hasStock(6) && it.findViewById<View>(R.id.lensesArea).isClickable
            }
            scenario.onActivity {
                if (!it.findViewById<View>(R.id.actionArea).isShown) {
                    it.findViewById<View>(R.id.lensesArea).performClick()
                }
                it.findViewById<View>(R.id.deatcivateBtn).performClick()
            }
            scenario.await("deactivated pair") { !it.findViewById<View>(R.id.lensesArea).isClickable }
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

package sr.app.mylenses

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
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
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.text.NumberFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.joda.time.DateTime
import org.joda.time.LocalDate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.repository.RepositoryManager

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

    private fun addButton() = compose.onNodeWithContentDescription(app.getString(R.string.editor_add))

    @Test
    fun openNewLensesAndReturnHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            addButton().assertIsDisplayed().performClick()
            scenario.awaitEditor(R.string.editor_save_new)
            compose.onNodeWithText(app.getString(R.string.editor_remove)).assertDoesNotExist()
            compose.onNodeWithContentDescription(app.getString(R.string.editor_calendar)).performClick()
            val cancel = compose.onNodeWithText(app.getString(R.string.editor_cancel))
            cancel.performClick()
            // Let Compose dispose the calendar window before checking the editor.
            cancel.assertDoesNotExist()
            scenario.awaitEditor(R.string.editor_save_new)
            eye(R.string.eye_left).assertIsSelected()
            eye(R.string.eye_right).performScrollTo().performClick()
            eye(R.string.eye_right).assertIsSelected()
            pressBack()
            scenario.await("closed editor") { it.hasWindowFocus() }
            addButton().assertIsDisplayed().performClick()
            scenario.awaitEditor(R.string.editor_save_new)
            eye(R.string.eye_left).assertIsSelected()
            compose.onNodeWithContentDescription(app.getString(R.string.sheet_close)).performClick()
            scenario.await("second editor closed") { it.hasWindowFocus() }
        }
    }

    private fun ActivityScenario<MainActivity>.await(description: String, ready: (MainActivity) -> Boolean) {
        compose.waitUntil(description, 10_000) {
            var done = false
            onActivity { done = ready(it) }
            done
        }
    }

    private fun ActivityScenario<MainActivity>.awaitStockInput() {
        val label = app.getString(R.string.stocks_available)
        compose.waitUntil(10_000) {
            var focused = false
            onActivity { focused = !it.hasWindowFocus() }
            focused && compose.onAllNodes(hasContentDescription(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun ActivityScenario<MainActivity>.openStockSheet() {
        compose.onNodeWithText(app.getString(R.string.stocks_title)).performScrollTo().performClick()
        awaitStockInput()
    }

    private fun ActivityScenario<MainActivity>.awaitEditor(action: Int) {
        compose.waitUntil(10_000) {
            var focused = false
            onActivity { focused = !it.hasWindowFocus() }
            focused
        }
        val label = app.getString(action)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun ActivityScenario<MainActivity>.editPair(right: Boolean = false) {
        val label = if (right) R.string.home_edit_right else R.string.home_edit_left
        compose.onNodeWithContentDescription(app.getString(label)).performScrollTo().performClick()
        awaitEditor(R.string.editor_save_changes)
        eye(if (right) R.string.eye_right else R.string.eye_left).assertIsSelected()
    }

    private fun eye(key: Int) = compose.onNode(hasText(app.getString(key)) and hasClickAction())

    private fun day(date: LocalDate) = compose.onNodeWithContentDescription(
        date.toString("d MMMM yyyy", app.resources.configuration.locales[0])
    )

    private fun durationLabel(duration: Duration) =
        app.resources.getQuantityString(
            R.plurals.editor_duration, duration.days, app.resources.getStringArray(R.array.lens_durations)[duration.ordinal], duration.days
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

    private fun ActivityScenario<MainActivity>.awaitHome(count: Int, active: Boolean) {
        await("focused Home without sheets") { it.hasWindowFocus() }
        val stock = hasText(app.resources.getQuantityString(R.plurals.home_stock, count, count))
        val edit = hasContentDescription(app.getString(R.string.home_edit_left))
        val add = hasText(app.getString(R.string.home_add))
        compose.waitUntil(10_000) {
            compose.onAllNodes(stock).fetchSemanticsNodes().size == 1 &&
                compose.onAllNodes(if (active) edit else add).fetchSemanticsNodes().size == 1
        }
        compose.onNode(if (active) add else edit).assertDoesNotExist()
    }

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
            scenario.awaitHome(0, false)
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
            scenario.await("discarded stock draft") { it.hasWindowFocus() }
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
            scenario.awaitHome(8, false)
            addButton().performClick()
            scenario.awaitEditor(R.string.editor_save_new)
            eye(R.string.eye_left).assertIsSelected()
            day(leftDay).performClick()
            chooseDuration(Duration.biWeekly)
            eye(R.string.eye_right).performScrollTo().performClick()
            day(rightDay).performClick()
            chooseDuration(Duration.monthly)
            scenario.recreate()
            scenario.awaitEditor(R.string.editor_save_new)
            eye(R.string.eye_right).assertIsSelected()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.monthly)).assertExists()
            eye(R.string.eye_left).performScrollTo().performClick()
            day(leftDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.biWeekly)).assertExists()
            clickEditorAction(R.string.editor_save_new)
            scenario.awaitHome(6, true)
            scenario.recreate()
            scenario.awaitHome(6, true)
            val original = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(Duration.biWeekly, original.leftLens.duration)
            assertEquals(Duration.monthly, original.rightLens.duration)
            assertEquals(leftDay, original.leftLens.initDate.toLocalDate())
            assertEquals(rightDay, original.rightLens.initDate.toLocalDate())

            scenario.editPair()
            day(leftDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.biWeekly)).assertExists()
            eye(R.string.eye_right).performClick()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.monthly)).assertExists()
            chooseDuration(Duration.quarterly)
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            clickEditorAction(R.string.editor_cancel)
            scenario.awaitEditor(R.string.editor_save_changes)
            eye(R.string.eye_right).assertIsSelected()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.quarterly)).assertExists()
            assertEquals(original.id, runBlocking { lenses.getActiveLensPair()?.id })
            clickEditorAction(R.string.editor_save_changes)
            scenario.await("editor closed") { it.hasWindowFocus() }
            val edited = runBlocking { requireNotNull(lenses.getActiveLensPair()) }
            assertEquals(original.id, edited.id)
            assertEquals(Duration.biWeekly, edited.leftLens.duration)
            assertEquals(Duration.quarterly, edited.rightLens.duration)
            assertEquals(rightDay, edited.rightLens.initDate.toLocalDate())
            compose.onNodeWithContentDescription(app.getString(R.string.nav_stats)).performClick()
            compose.onNodeWithContentDescription(app.getString(R.string.nav_stats)).assertIsSelected()
            val locale = app.resources.configuration.locales[0]
            val numbers = NumberFormat.getIntegerInstance(locale)
            val total = hasText(app.getString(R.string.charts_total)) and hasText(numbers.format(2))
            compose.waitUntil(10_000) { compose.onAllNodes(total).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(app.getString(R.string.charts_within)) and hasText(numbers.format(2))).assertExists()
            compose.onNode(hasText(app.getString(R.string.charts_overdue)) and hasText(numbers.format(0))).assertExists()
            val percent = NumberFormat.getPercentInstance(locale)
            compose.onNodeWithText(percent.format(1.0)).assertExists()
            for (duration in listOf(Duration.biWeekly, Duration.quarterly)) {
                val label = app.resources.getStringArray(R.array.lens_durations)[duration.ordinal]
                compose.onNode(hasText(label) and hasText(numbers.format(1))).assertExists()
            }
            compose.onNodeWithContentDescription(app.getString(R.string.nav_home)).performClick()
            scenario.awaitHome(6, true)
            scenario.editPair(right = true)
            scenario.recreate()
            scenario.awaitEditor(R.string.editor_save_changes)
            eye(R.string.eye_right).assertIsSelected()
            day(rightDay).assertIsSelected()
            compose.onNodeWithText(durationLabel(Duration.quarterly)).assertExists()
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            pressBack()
            scenario.awaitEditor(R.string.editor_save_changes)
            assertEquals(original.id, runBlocking { lenses.getActiveLensPair()?.id })
            clickEditorAction(R.string.editor_remove)
            compose.onNodeWithText(app.getString(R.string.editor_remove_title)).assertExists()
            clickEditorAction(R.string.editor_remove)
            scenario.awaitHome(6, false)
            assertEquals(6, runBlocking { lenses.stocks.first() })
            scenario.openStockSheet()
            compose.onNodeWithText(app.getString(R.string.stocks_reset)).performScrollTo().performClick()
            scenario.awaitHome(0, false)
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

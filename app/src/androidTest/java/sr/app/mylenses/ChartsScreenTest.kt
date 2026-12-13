package sr.app.mylenses

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.charts.ChartsScreen
import sr.app.mylenses.ui.charts.ChartsUiState
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.enums.Duration
import java.text.NumberFormat

@RunWith(AndroidJUnit4::class)
class ChartsScreenTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    private val app get() = MyLensesApp.instance
    private val locale get() = app.resources.configuration.locales[0]

    @Test
    fun emptyHistoryHasNoPercentageAndLiveUpdatesKeepCountsAccessible() {
        var state by mutableStateOf(ChartsUiState())
        var backCount = 0
        compose.setContent {
            IndacoScreen {
                ChartsScreen(
                    state = state,
                    title = "Statistics",
                    emptyMessage = "No history",
                    durationName = { it.name },
                    onBack = { backCount++ }
                )
            }
        }
        val empty = compose.onNodeWithText("No history")
        val caption = app.getString(R.string.charts_on_time)
        val within = app.getString(R.string.charts_within)
        val overdue = app.getString(R.string.charts_overdue)
        val total = app.getString(R.string.charts_total)
        val numbers = NumberFormat.getIntegerInstance(locale)
        val percent = NumberFormat.getPercentInstance(locale)
        empty.assertIsDisplayed()
        compose.onNodeWithText(caption).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.charts_by_duration)).assertDoesNotExist()

        for ((used, onTime, displayed) in listOf(
            Triple(2, 1, 50), Triple(2, 0, 0), Triple(2, 2, 100), Triple(3, 2, 67), Triple(8, 1, 13)
        )) {
            compose.runOnIdle {
                state = ChartsUiState(used, onTime, mapOf(Duration.annual to used))
            }
            empty.assertDoesNotExist()
            compose.onNode(hasText(caption) and hasText(percent.format(displayed / 100.0))).assertExists()
            compose.onNode(hasText(within) and hasText(numbers.format(onTime))).assertExists()
            compose.onNode(hasText(overdue) and hasText(numbers.format(used - onTime))).assertExists()
            compose.onNode(hasText(total) and hasText(numbers.format(used))).assertExists()
            compose.onNode(hasText(Duration.annual.name) and hasText(numbers.format(used))).assertExists()
        }
        compose.runOnIdle { state = ChartsUiState() }
        empty.assertIsDisplayed()
        compose.onNodeWithText(total).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.getString(R.string.reminder_back)).performClick()
        assertEquals(1, compose.runOnIdle { backCount })
    }

    @Test
    fun largeTextKeepsFullDurationLabelsAndCountsIncludingLegacyValues() {
        val durations = Duration.entries.associateWith { it.ordinal + 1 }
        val state = ChartsUiState(durations.values.sum(), 1, durations)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                IndacoScreen {
                    ChartsScreen(
                        state = state,
                        title = "Statistics",
                        emptyMessage = "No history",
                        durationName = { "Full duration name " + it.name },
                        onBack = {}
                    )
                }
            }
        }
        val numbers = NumberFormat.getIntegerInstance(locale)
        for ((duration, count) in durations) {
            val label = if (duration == Duration.undefined) {
                app.getString(R.string.charts_unknown_duration)
            } else {
                "Full duration name " + duration.name
            }
            compose.onNode(hasText(label) and hasText(numbers.format(count))).performScrollTo().assertIsDisplayed()
        }
    }
}

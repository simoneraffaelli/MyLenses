package sr.app.mylenses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.stocks.StocksSheetContent
import sr.app.mylenses.ui.stocks.StocksUiState
import sr.app.mylenses.ui.theme.IndacoTheme

@RunWith(AndroidJUnit4::class)
class StocksSheetTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    private val app get() = MyLensesApp.instance

    @Test
    fun invalidInputAndIntegerLimitPreserveTheDraftAndPreventOverflow() {
        var state by mutableStateOf(StocksUiState(stocks = 1))
        compose.setContent {
            IndacoTheme {
                StocksSheetContent(
                    state = state,
                    onEdit = { state = state.copy(draft = it) },
                    onStep = {}, onSave = {}, onReset = {}, onClose = {}
                )
            }
        }
        val field = compose.onNodeWithContentDescription(app.getString(R.string.stocks_available))
        val save = compose.onNodeWithText(app.getString(R.string.stocks_save))
        val minus = compose.onNodeWithContentDescription(app.getString(R.string.stocks_decrease))
        val plus = compose.onNodeWithContentDescription(app.getString(R.string.stocks_increase))
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.stocks_unit, 1)).assertIsDisplayed()
        for (invalid in listOf("-1", "2147483648", "")) {
            field.performTextReplacement(invalid)
            assertEquals(invalid, compose.runOnIdle { state.draft })
            compose.onNodeWithText(app.getString(R.string.stocks_invalid)).assertExists()
            minus.assertIsNotEnabled()
            plus.assertIsNotEnabled()
            save.assertIsNotEnabled()
        }
        field.performTextReplacement(Int.MAX_VALUE.toString())
        field.assertTextEquals(Int.MAX_VALUE.toString())
        minus.assertIsEnabled()
        plus.assertIsNotEnabled()
        save.assertIsEnabled()
        compose.onNodeWithText(app.getString(R.string.stocks_invalid)).assertDoesNotExist()
    }

    @Test
    fun retryKeepsTheFailedValueAndLocksControlsDuringTheWrite() {
        var state by mutableStateOf(StocksUiState(stocks = 1, draft = "8", failed = true))
        var submitted: Int? = null
        compose.setContent {
            IndacoTheme {
                StocksSheetContent(
                    state = state,
                    onSave = {
                        submitted = state.value
                        state = state.copy(failed = false, saving = true)
                    },
                    onEdit = {}, onStep = {}, onReset = {}, onClose = {}
                )
            }
        }
        val field = compose.onNodeWithContentDescription(app.getString(R.string.stocks_available))
        field.assertTextEquals("8")
        compose.onNodeWithText(app.getString(R.string.save_error)).assertIsDisplayed()
        val save = compose.onNodeWithText(app.getString(R.string.stocks_save))
        save.performScrollTo().performClick()
        assertEquals(8, compose.runOnIdle { submitted })
        compose.onNodeWithText(app.getString(R.string.save_error)).assertDoesNotExist()
        field.assertIsNotEnabled()
        save.assertIsNotEnabled()
        compose.onNodeWithText(app.getString(R.string.stocks_reset)).assertIsNotEnabled()
        for (label in listOf(R.string.stocks_decrease, R.string.stocks_increase, R.string.sheet_close)) {
            compose.onNodeWithContentDescription(app.getString(label)).assertIsNotEnabled()
        }
    }
}

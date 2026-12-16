package sr.app.mylenses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.joda.time.DateTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.addnewlenses.EditorLabels
import sr.app.mylenses.ui.addnewlenses.LensDraft
import sr.app.mylenses.ui.addnewlenses.LensEditorSheet
import sr.app.mylenses.ui.addnewlenses.LensEditorUiState
import sr.app.mylenses.ui.theme.IndacoTheme
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type

@RunWith(AndroidJUnit4::class)
class LensEditorSheetTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun rightEyeCanOpenFirstAndChangingSidesDoesNotNormalizeAStoredFutureDate() {
        val app = MyLensesApp.instance
        val locale = app.resources.configuration.locales[0]
        val now = DateTime(2026, 12, 13, 12, 0)
        val future = now.plusDays(1)
        var state by mutableStateOf(
            LensEditorUiState(
                left = LensDraft(Duration.monthly, now.minusDays(3), null),
                right = LensDraft(Duration.annual, future, future.toLocalDate())
            )
        )
        compose.setContent {
            IndacoTheme {
                LensEditorSheet(
                    state = state,
                    editing = true,
                    initialEye = Type.Right,
                    today = now.toLocalDate(),
                    labels = EditorLabels("Left", "Right", "Opening date", app.resources.getStringArray(R.array.lens_durations).toList()),
                    onDay = { _, _ -> error("Switching eyes must not write a date") },
                    onDuration = { _, _ -> error("Switching eyes must not write a duration") },
                    onSave = {}, onRemove = {}, onCancelRemoval = {}, onConfirmRemoval = {}, onClose = {}
                )
            }
        }
        compose.onNodeWithText("Right").assertIsSelected()
        compose.onNodeWithContentDescription(future.toString("d MMMM yyyy", locale))
            .assertIsSelected().assertIsNotEnabled()
        compose.onNodeWithText(future.plusDays(365).toString("d MMMM yyyy", locale)).assertExists()
        compose.onNodeWithText("Left").performClick().assertIsSelected()
        val expiry = DateTime(2027, 1, 10, 12, 0)
        compose.onNodeWithText(expiry.toString("d MMMM yyyy", locale)).assertExists()
        compose.runOnIdle { state = state.copy(stale = true) }
        compose.onNodeWithText(app.getString(R.string.pair_changed)).assertExists()
        compose.onNodeWithText(app.getString(R.string.editor_save_changes)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.editor_remove)).assertDoesNotExist()
    }
}

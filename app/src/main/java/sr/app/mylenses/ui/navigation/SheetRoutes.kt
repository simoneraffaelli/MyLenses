package sr.app.mylenses.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.joda.time.LocalDate
import sr.app.mylenses.R
import sr.app.mylenses.ui.addnewlenses.EditorLabels
import sr.app.mylenses.ui.addnewlenses.LensEditorSheet
import sr.app.mylenses.ui.addnewlenses.LensEditorViewModel
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.editorViewModels
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.stocks.StocksSheetContent
import sr.app.mylenses.ui.stocks.StocksViewModel
import sr.app.mylenses.utils.data.enums.Type

@Composable
internal fun StocksRoute(close: () -> Unit) {
    val model = viewModel<StocksViewModel>(factory = screenViewModels)
    val state by model.uiState.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val dismiss = { if (!model.uiState.value.saving) close() }
    SheetWindow(state.saving, state.saved, dismiss) {
        StocksSheetContent(
            state = state,
            onEdit = model::edit,
            onStep = { delta ->
                // Read the latest value even if another tap arrived before rendering.
                model.uiState.value.value?.let { current ->
                    val next = current.toLong() + delta
                    if (next in 0L..Int.MAX_VALUE.toLong()) model.edit(String.format(locale, "%d", next))
                }
            },
            onSave = { model.save() },
            onReset = model::reset,
            onClose = dismiss
        )
    }
}

@Composable
internal fun EditorRoute(route: Route.Editor, close: () -> Unit) {
    val factory = remember(route) { editorViewModels(route) }
    val model = viewModel<LensEditorViewModel>(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    val today by remember { calendarDays() }.collectAsStateWithLifecycle(LocalDate.now())
    val labels = EditorLabels(
        stringResource(R.string.eye_left), stringResource(R.string.eye_right),
        stringResource(R.string.editor_open_date), stringArrayResource(R.array.lens_durations).toList()
    )
    val dismiss = {
        val latest = model.uiState.value
        when {
            latest.saving -> Unit
            latest.confirmingRemoval && !latest.saved -> model.cancelRemoval()
            else -> close()
        }
    }
    SheetWindow(state.saving || state.confirmingRemoval, state.saved, dismiss) {
        BackHandler(enabled = state.confirmingRemoval && !state.saving) { model.cancelRemoval() }
        LensEditorSheet(
            state = state,
            editing = model.editing,
            initialEye = if (route is Route.Edit && route.right) Type.Right else Type.Left,
            today = today,
            labels = labels,
            onDay = model::selectDay,
            onDuration = model::selectDuration,
            onSave = model::save,
            onRemove = model::requestRemoval,
            onCancelRemoval = model::cancelRemoval,
            onConfirmRemoval = model::confirmRemoval,
            onClose = dismiss
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetWindow(
    locked: Boolean,
    saved: Boolean,
    dismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    // Don't pop a stopped Activity. A completed write will close only its own entry on resume.
    LifecycleResumeEffect(saved) {
        if (saved) dismiss()
        onPauseOrDispose {}
    }
    val blocked by rememberUpdatedState(locked)
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !blocked }
    )
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        sheetGesturesEnabled = !locked,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !locked,
            shouldDismissOnClickOutside = !locked
        ),
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        content()
    }
}

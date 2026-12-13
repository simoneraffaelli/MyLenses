package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import androidx.activity.addCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.fragment.navArgs
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.joda.time.LocalDate
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.databinding.AddNewLensesBottomSheetFragmentBinding
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.theme.IndacoTheme
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.lang.StringsManager

class LensEditorBottomSheetFragment :
    BaseBottomSheetDialog<AddNewLensesBottomSheetFragmentBinding>(
        AddNewLensesBottomSheetFragmentBinding::inflate,
        useCard = false
    ) {
    private val viewModel: LensEditorViewModel by viewModels { screenViewModels }
    private val args by navArgs<LensEditorBottomSheetFragmentArgs>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val sheet = requireDialog() as BottomSheetDialog
        val back = sheet.onBackPressedDispatcher.addCallback(viewLifecycleOwner, enabled = false) {
            viewModel.cancelRemoval()
        }
        collectState(viewModel.uiState, Lifecycle.State.RESUMED) { state ->
            if (state.saved) {
                dismiss()
                return@collectState
            }
            // The confirmation belongs to this sheet. Back cancels it, never the draft.
            val locked = state.saving || state.confirmingRemoval
            isCancelable = !locked
            sheet.behavior.isDraggable = !locked
            back.isEnabled = locked
        }

        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val today by remember { calendarDays() }.collectAsStateWithLifecycle(LocalDate.now())
            val labels = remember {
                EditorLabels(
                    StringsManager.get("left"), StringsManager.get("right"),
                    StringsManager.get("openDate"), Duration.labels.toList()
                )
            }
            IndacoTheme {
                LensEditorSheet(
                    state = state,
                    editing = viewModel.editing,
                    initialEye = args.initialEye,
                    today = today,
                    labels = labels,
                    onDay = viewModel::selectDay,
                    onDuration = viewModel::selectDuration,
                    onSave = viewModel::save,
                    onRemove = viewModel::requestRemoval,
                    onCancelRemoval = viewModel::cancelRemoval,
                    onConfirmRemoval = viewModel::confirmRemoval,
                    onClose = { if (isCancelable && !viewModel.uiState.value.saving) dismiss() }
                )
            }
        }
    }
}

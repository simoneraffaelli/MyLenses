package sr.app.mylenses.ui.stocks

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialog
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.databinding.StocksBottomSheetFragmentBinding
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.theme.IndacoTheme

class StocksBottomSheetFragment :
    BaseBottomSheetDialog<StocksBottomSheetFragmentBinding>(
        StocksBottomSheetFragmentBinding::inflate,
        useCard = false
    ) {

    private val viewModel: StocksViewModel by viewModels { screenViewModels }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            IndacoTheme {
                StocksSheetContent(
                    state = state,
                    onEdit = viewModel::edit,
                    onStep = ::step,
                    onSave = { viewModel.save() },
                    onReset = viewModel::reset,
                    onClose = { if (isCancelable && !viewModel.uiState.value.saving) dismiss() }
                )
            }
        }

        collectState(viewModel.uiState, Lifecycle.State.RESUMED) { state ->
            if (state.saved) {
                dismiss()
                return@collectState
            }
            isCancelable = !state.saving
            (dialog as? BottomSheetDialog)?.behavior?.isDraggable = !state.saving
        }
    }

    private fun step(delta: Int) {
        // Several taps can arrive before Compose renders the next frame.
        val current = viewModel.uiState.value.value ?: return
        val next = current.toLong() + delta
        if (next in 0L..Int.MAX_VALUE.toLong()) {
            viewModel.edit(String.format(resources.configuration.locales[0], "%d", next))
        }
    }
}

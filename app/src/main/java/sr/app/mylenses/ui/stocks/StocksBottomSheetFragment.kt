package sr.app.mylenses.ui.stocks

import android.os.Bundle
import android.view.View
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.R
import sr.app.mylenses.databinding.StocksBottomSheetFragmentBinding
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels

class StocksBottomSheetFragment :
    BaseBottomSheetDialog<StocksBottomSheetFragmentBinding>(StocksBottomSheetFragmentBinding::inflate) {

    private val viewModel: StocksViewModel by viewModels { screenViewModels }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.save.isEnabled = false
        binding.reset.isEnabled = false
        binding.stocks.isEnabled = false
        var rendering = false
        binding.stocks.doAfterTextChanged { if (!rendering) viewModel.edit(it.toString()) }
        binding.reset.setOnClickListener { viewModel.reset() }
        binding.save.setOnClickListener { viewModel.save() }

        collectState(viewModel.uiState, Lifecycle.State.RESUMED) { state ->
            if (state.saved) {
                dismiss()
                return@collectState
            }
            val text = state.draft ?: state.stocks?.let {
                String.format(resources.configuration.locales[0], "%d", it)
            }.orEmpty()
            if (binding.stocks.text.toString() != text) {
                rendering = true
                binding.stocks.setText(text)
                rendering = false
            }
            binding.stocks.isEnabled = state.editable
            binding.stocks.error = if (state.failed) getString(R.string.save_error) else null
            binding.save.isEnabled = state.editable && state.value != null
            binding.reset.isEnabled = state.editable
            isCancelable = !state.saving
        }
    }
}

package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import com.google.android.material.tabs.TabLayoutMediator
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.R
import sr.app.mylenses.databinding.AddNewLensesBottomSheetFragmentBinding
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.view.viewpager.LensPagerAdapter

class LensEditorBottomSheetFragment :
    BaseBottomSheetDialog<AddNewLensesBottomSheetFragmentBinding>(AddNewLensesBottomSheetFragmentBinding::inflate) {

    internal val viewModel: LensEditorViewModel by viewModels { screenViewModels }
    private var tabs: TabLayoutMediator? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.saveButton.isEnabled = false
        binding.saveButton.setOnClickListener { viewModel.save() }
        binding.pager.apply {
            adapter = LensPagerAdapter(this@LensEditorBottomSheetFragment)
            offscreenPageLimit = 1
            isUserInputEnabled = false
        }
        tabs = TabLayoutMediator(binding.tabLayout, binding.pager) { tab, position ->
            tab.text = StringsManager.get(if (position == 0) "leftLens" else "rightLens")
        }.also { it.attach() }

        collectState(viewModel.uiState, Lifecycle.State.RESUMED) { state ->
            if (state.saved) {
                dismiss()
                return@collectState
            }
            binding.progressBar.isVisible = state.saving || (!state.ready && !state.failed && !state.stale)
            binding.saveButton.isEnabled = !state.saving && !state.stale && (state.ready || state.failed)
            isCancelable = !state.saving
            if (state.stale || state.failed) {
                val message = if (state.stale) R.string.pair_changed else R.string.save_error
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        tabs?.detach()
        tabs = null
        binding.pager.adapter = null
        super.onDestroyView()
    }
}

package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.navigation.navGraphViewModels
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.R
import sr.app.mylenses.databinding.AddNewLensesBottomSheetFragmentBinding
import sr.app.mylenses.ui.MainNavGraphViewModel
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.notifications.local.NotificationScheduler
import sr.app.mylenses.view.gone
import sr.app.mylenses.view.viewpager.EditLensesFragmentAdapter
import sr.app.mylenses.view.visible

class EditLensesBottomSheetFragment :
    BaseBottomSheetDialog<AddNewLensesBottomSheetFragmentBinding>(
        AddNewLensesBottomSheetFragmentBinding::inflate
    ) {

    private val viewModel: MainNavGraphViewModel by navGraphViewModels(R.id.main_nav_graph)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.progressBar.visible()
        viewModel.activeLenses.observe(viewLifecycleOwner) { pair ->
            if (pair == null) {
                dismiss()
            } else if (binding.pager.adapter == null) {
                setupPager(EditLensesFragmentAdapter(this, pair))
            }
        }
    }

    private fun setupPager(adapter: EditLensesFragmentAdapter) {
        binding.pager.apply {
            this.adapter = adapter
            offscreenPageLimit = 1
            isUserInputEnabled = false
            isNestedScrollingEnabled = true
        }
        TabLayoutMediator(binding.tabLayout, binding.pager) { tab, position ->
            tab.text = when (position) {
                0 -> StringsManager.get("leftLens")
                1 -> StringsManager.get("rightLens")
                else -> null
            }
        }.attach()
        binding.saveButton.setOnClickListener {
            val pair = adapter.newLenses ?: return@setOnClickListener
            binding.saveButton.isEnabled = false
            binding.progressBar.visible()
            viewLifecycleOwner.lifecycleScope.launch {
                if (RepositoryManager.lensesRepository.editActivePair(pair)) {
                    NotificationScheduler.setNotifications(requireContext(), pair)
                }
                dismiss()
            }
        }
        binding.progressBar.gone()
    }
}

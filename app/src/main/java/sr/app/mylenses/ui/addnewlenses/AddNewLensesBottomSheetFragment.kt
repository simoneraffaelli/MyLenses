package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.databinding.AddNewLensesBottomSheetFragmentBinding
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.notifications.local.NotificationScheduler
import sr.app.mylenses.view.gone
import sr.app.mylenses.view.viewpager.AddNewLensesFragmentAdapter
import sr.app.mylenses.view.visible

class AddNewLensesBottomSheetFragment :
    BaseBottomSheetDialog<AddNewLensesBottomSheetFragmentBinding>(
        AddNewLensesBottomSheetFragmentBinding::inflate
    ) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.progressBar.visible()
        binding.saveButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val durations = RepositoryManager.lensesRepository.lastDurations()
            setupPager(AddNewLensesFragmentAdapter(this@AddNewLensesBottomSheetFragment, durations))
        }
    }

    private fun setupPager(adapter: AddNewLensesFragmentAdapter) {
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
        binding.saveButton.isEnabled = true
        binding.saveButton.setOnClickListener {
            val pair = adapter.newLenses ?: return@setOnClickListener
            binding.saveButton.isEnabled = false
            binding.progressBar.visible()
            viewLifecycleOwner.lifecycleScope.launch {
                RepositoryManager.lensesRepository.addPair(pair)
                NotificationScheduler.setNotifications(requireContext(), pair)
                dismiss()
            }
        }
        binding.progressBar.gone()
    }
}

package sr.app.mylenses.ui.home

import android.animation.LayoutTransition
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.FragmentNavigator
import kotlinx.coroutines.flow.combine
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.HomeFragmentBinding
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.lang.curiosities
import sr.app.mylenses.utils.navigation.safeNavController
import sr.app.mylenses.utils.navigation.safeNavigate
import sr.app.mylenses.view.lensesarea.LensesAreaItem

class HomeFragment : BaseFragment<HomeFragmentBinding>(HomeFragmentBinding::inflate) {

    private val viewModel: HomeViewModel by viewModels { screenViewModels }

    @SuppressLint("SetTextI18n")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.container.layoutTransition.enableTransitionType(LayoutTransition.CHANGING)

        binding.carouselTextView.textList = curiosities

        ViewCompat.setOnApplyWindowInsetsListener(binding.button) { view, insets ->
            view.updatePadding(bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
            insets
        }

        binding.addNewLensesButton.setOnClickListener {
            safeNavController?.safeNavigate(HomeFragmentDirections.actionHomeFragmentToLensEditor())
        }

        binding.shop.setOnClickListener {
            val extras: FragmentNavigator.Extras =
                FragmentNavigator.Extras.Builder().addSharedElement(it, "sharedElem_comingSoon")
                    .build()
            safeNavController?.safeNavigate(
                HomeFragmentDirections.actionHomeFragmentToComingSoonFragment(),
                extras
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.topbar) { view, insets ->
            view.updatePadding(top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top)
            insets
        }
        binding.settingsButton.setOnClickListener {
            safeNavController?.safeNavigate(HomeFragmentDirections.actionHomeFragmentToSettingsFragment())
        }

        binding.userIcon.setOnClickListener {
            safeNavController?.safeNavigate(HomeFragmentDirections.actionHomeFragmentToUserInfoTopSheetDialogFragment())
        }

        collectState(viewModel.uiState.combine(calendarDays()) { state, _ -> state }) { state ->
            state.stocks?.let { binding.stockAdditonalInfo.text = StringsManager.get("lensesLeft", it) }
            if (state.failed) {
                Toast.makeText(requireContext(), R.string.save_error, Toast.LENGTH_SHORT).show()
                viewModel.errorShown()
            }
            state.pair?.let { pair ->
                binding.lensesArea.addLenses(
                    LensesAreaItem(pair.leftLens),
                    LensesAreaItem(pair.rightLens)
                )

                binding.lensesArea.deleteButtonClickListener = View.OnClickListener {
                    viewModel.deactivate(pair.id)
                }

                binding.lensesArea.editButtonClickListener = View.OnClickListener {
                    safeNavController?.safeNavigate(HomeFragmentDirections.actionHomeFragmentToLensEditor(pair.id))
                }
            } ?: binding.lensesArea.reset()
        }

        binding.stocks.setOnClickListener {
            safeNavController?.safeNavigate(HomeFragmentDirections.actionHomeFragmentToStocksBottomSheetFragment())
        }

        binding.history.setOnClickListener {
            val extras: FragmentNavigator.Extras =
                FragmentNavigator.Extras.Builder().addSharedElement(it, "sharedElem_history")
                    .build()
            safeNavController?.safeNavigate(
                HomeFragmentDirections.actionHomeFragmentToChartsFragment(),
                extras
            )
        }
    }

    override fun onStart() {
        super.onStart()
        binding.lensesArea.startWaveAnimator()
    }

    override fun onStop() {
        super.onStop()
        binding.lensesArea.cancelWaveAnimator()
    }
}

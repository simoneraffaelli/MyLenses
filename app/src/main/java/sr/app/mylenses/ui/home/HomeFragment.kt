package sr.app.mylenses.ui.home

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.fragment.findNavController
import org.joda.time.LocalDate
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.databinding.HomeFragmentBinding
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.navigation.IndacoTabs
import sr.app.mylenses.ui.navigation.Tab
import sr.app.mylenses.ui.navigation.addPair
import sr.app.mylenses.ui.navigation.selectTab
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.lang.curiosities
import sr.app.mylenses.utils.navigation.safeNavigate

class HomeFragment : BaseFragment<HomeFragmentBinding>(HomeFragmentBinding::inflate) {
    private val viewModel: HomeViewModel by viewModels { screenViewModels }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val nav = findNavController()
        val add = { addPair(Tab.Home) }
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val today by remember { calendarDays() }.collectAsStateWithLifecycle(LocalDate.now())
            val rotate by MyLensesApp.instance.autoRotateCuriosities.collectAsStateWithLifecycle(false)
            // A DialogFragment may leave the Home Fragment resumed underneath it.
            val entry by nav.currentBackStackEntryFlow.collectAsStateWithLifecycle(nav.currentBackStackEntry)
            val labels = remember {
                HomeLabels(StringsManager.get("left"), StringsManager.get("right"), StringsManager.get("didYouKnow"))
            }
            IndacoTabs(Tab.Home, { selectTab(Tab.Home, it) }, add) {
                HomeScreen(
                    state = state,
                    today = today,
                    labels = labels,
                    facts = curiosities,
                    autoRotate = rotate && entry?.destination?.id == R.id.homeFragment,
                    onSettings = { nav.safeNavigate(HomeFragmentDirections.actionHomeFragmentToSettingsFragment()) },
                    onStocks = { nav.safeNavigate(HomeFragmentDirections.actionHomeFragmentToStocksBottomSheetFragment()) },
                    onAdd = add,
                    onEdit = { pairId, eye ->
                        if (pairId > 0 && viewModel.uiState.value.pair?.id == pairId) {
                            nav.safeNavigate(HomeFragmentDirections.actionHomeFragmentToLensEditor(pairId, eye))
                        }
                    }
                )
            }
        }
    }
}

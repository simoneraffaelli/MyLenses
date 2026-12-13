package sr.app.mylenses.ui.charts

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.databinding.ChartsFragmentBinding
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.navigation.IndacoTabs
import sr.app.mylenses.ui.navigation.Tab
import sr.app.mylenses.ui.navigation.addPair
import sr.app.mylenses.ui.navigation.selectTab
import sr.app.mylenses.utils.lang.StringsManager

class ChartsFragment : BaseFragment<ChartsFragmentBinding>(ChartsFragmentBinding::inflate) {
    private val viewModel: ChartsViewModel by viewModels { screenViewModels }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            IndacoTabs(Tab.Stats, { selectTab(Tab.Stats, it) }, { addPair(Tab.Stats) }) {
                ChartsScreen(
                    state = state,
                    title = StringsManager.get("stats"),
                    emptyMessage = StringsManager.get("chartNoData"),
                    durationName = { StringsManager.get(it.name.lowercase()) },
                    onBack = { selectTab(Tab.Stats, Tab.Home) }
                )
            }
        }
    }
}

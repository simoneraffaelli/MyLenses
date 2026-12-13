package sr.app.mylenses.ui.charts

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.transition.MaterialContainerTransform
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.ChartsFragmentBinding
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.navigation.safeNavController

class ChartsFragment : BaseFragment<ChartsFragmentBinding>(ChartsFragmentBinding::inflate) {
    private val viewModel: ChartsViewModel by viewModels { screenViewModels }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedElementEnterTransition = MaterialContainerTransform().apply {
            duration = 600
            fadeMode = MaterialContainerTransform.FADE_MODE_THROUGH
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            IndacoScreen {
                ChartsScreen(
                    state = state,
                    title = StringsManager.get("stats"),
                    emptyMessage = StringsManager.get("chartNoData"),
                    durationName = { StringsManager.get(it.name.lowercase()) },
                    onBack = {
                        safeNavController?.takeIf { it.currentDestination?.id == R.id.chartsFragment }
                            ?.popBackStack()
                    }
                )
            }
        }
    }
}

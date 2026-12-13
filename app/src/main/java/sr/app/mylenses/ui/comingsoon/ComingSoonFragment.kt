package sr.app.mylenses.ui.comingsoon

import android.os.Bundle
import android.view.View
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.google.android.material.transition.MaterialContainerTransform
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.ComingSoonFragmentBinding
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.navigation.safeNavController

class ComingSoonFragment :
    BaseFragment<ComingSoonFragmentBinding>(ComingSoonFragmentBinding::inflate) {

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
            IndacoScreen {
                ShopScreen(
                    title = StringsManager.get("store"),
                    message = StringsManager.get("comingSoon"),
                    onBack = {
                        safeNavController?.takeIf { it.currentDestination?.id == R.id.comingSoonFragment }
                            ?.popBackStack()
                    }
                )
            }
        }
    }
}

package sr.app.mylenses.ui.comingsoon

import android.os.Bundle
import android.view.View
import androidx.compose.ui.platform.ViewCompositionStrategy
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.databinding.ComingSoonFragmentBinding
import sr.app.mylenses.ui.navigation.IndacoTabs
import sr.app.mylenses.ui.navigation.Tab
import sr.app.mylenses.ui.navigation.addPair
import sr.app.mylenses.ui.navigation.selectTab
import sr.app.mylenses.utils.lang.StringsManager

class ComingSoonFragment :
    BaseFragment<ComingSoonFragmentBinding>(ComingSoonFragmentBinding::inflate) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            IndacoTabs(Tab.Shop, { selectTab(Tab.Shop, it) }, { addPair(Tab.Shop) }) {
                ShopScreen(
                    title = StringsManager.get("store"),
                    message = StringsManager.get("comingSoon"),
                    onBack = { selectTab(Tab.Shop, Tab.Home) }
                )
            }
        }
    }
}

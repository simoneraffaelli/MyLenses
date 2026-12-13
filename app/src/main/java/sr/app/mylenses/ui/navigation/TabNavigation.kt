package sr.app.mylenses.ui.navigation

import androidx.fragment.app.Fragment
import sr.app.mylenses.R
import sr.app.mylenses.utils.navigation.safeNavController
import sr.app.mylenses.utils.navigation.safeNavigate

internal enum class Tab(val destination: Int, val icon: Int, val addAction: Int) {
    Home(R.id.homeFragment, R.drawable.ic_indaco_home, R.id.action_homeFragment_to_lensEditor),
    Stats(R.id.chartsFragment, R.drawable.ic_indaco_stats, R.id.action_charts_to_lensEditor),
    Shop(R.id.comingSoonFragment, R.drawable.ic_indaco_shop, R.id.action_shop_to_lensEditor)
}

internal fun Fragment.selectTab(from: Tab, to: Tab) {
    val nav = safeNavController ?: return
    if (from == to || nav.currentDestination?.id != from.destination) return
    when (to) {
        Tab.Home -> nav.popBackStack(Tab.Home.destination, false)
        Tab.Stats -> nav.safeNavigate(
            if (from == Tab.Home) R.id.action_homeFragment_to_chartsFragment else R.id.action_shop_to_charts
        )
        Tab.Shop -> nav.safeNavigate(
            if (from == Tab.Home) R.id.action_homeFragment_to_comingSoonFragment else R.id.action_charts_to_shop
        )
    }
}

internal fun Fragment.addPair(from: Tab) {
    safeNavController?.takeIf { it.currentDestination?.id == from.destination }?.safeNavigate(from.addAction)
}

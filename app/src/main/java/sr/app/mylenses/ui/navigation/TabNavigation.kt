package sr.app.mylenses.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.fragment.app.Fragment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.fragment.findNavController
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.motionPolicy
import sr.app.mylenses.ui.motion.systemMotionScale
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

// A dialog may leave its underlying Fragment resumed. Also require the current destination and focus.
@Composable
internal fun Fragment.IndacoRoute(tab: Tab, content: @Composable (Boolean) -> Unit) {
    val nav = findNavController()
    val entry by nav.currentBackStackEntryFlow.collectAsStateWithLifecycle(nav.currentBackStackEntry)
    val preferences by MyLensesApp.instance.motion.collectAsStateWithLifecycle(initialValue = null)
    val visible = entry?.destination?.id == tab.destination && LocalWindowInfo.current.isWindowFocused
    val policy = motionPolicy(preferences, systemMotionScale(), visible)
    CompositionLocalProvider(LocalMotion provides policy) {
        IndacoTabs(tab, { selectTab(tab, it) }, { addPair(tab) }) { content(visible) }
    }
}

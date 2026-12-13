package sr.app.mylenses.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import org.joda.time.LocalDate
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.charts.ChartsScreen
import sr.app.mylenses.ui.charts.ChartsViewModel
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.home.HomeLabels
import sr.app.mylenses.ui.home.HomeScreen
import sr.app.mylenses.ui.home.HomeViewModel
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionPolicy
import sr.app.mylenses.ui.motion.motionPolicy
import sr.app.mylenses.ui.motion.systemMotionScale
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.settings.SettingsRoute
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.lang.curiosities

@Composable
internal fun MyLensesNavigation() {
    val stack = rememberNavBackStack(Route.Home)
    val navigator = remember(stack) { IndacoNavigator(stack) }
    val top = navigator.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val preferences by MyLensesApp.instance.motion.collectAsStateWithLifecycle(initialValue = null)
    val motion = motionPolicy(preferences, systemMotionScale(), focused && top.tab != null)
    CompositionLocalProvider(LocalMotion provides motion) {
        IndacoTabs(navigator.tab, navigator::select, navigator::add) {
            NavDisplay(
                backStack = stack,
                // ModalBottomSheet owns its dialog's Back, including predictive cancellation.
                onBack = { if (top !is Route.Sheet) navigator.close(top) },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                sceneStrategies = listOf(SheetStrategy),
                entryProvider = { key -> navigator.entry(key as Route) }
            )
        }
    }
}

private fun IndacoNavigator.entry(route: Route): NavEntry<NavKey> {
    val sheet = route as? Route.Sheet
    return NavEntry<NavKey>(
        key = route,
        contentKey = sheet?.session ?: route.toString(),
        metadata = if (sheet != null) mapOf(SHEET to true) else emptyMap()
    ) {
        val back = { close(route) }
        when (route) {
            Route.Home -> HomeRoute(this)
            Route.Stats -> {
                val model = viewModel<ChartsViewModel>(factory = screenViewModels)
                val state by model.uiState.collectAsStateWithLifecycle()
                ChartsScreen(
                    state = state,
                    title = StringsManager.get("stats"),
                    emptyMessage = StringsManager.get("chartNoData"),
                    durationName = { StringsManager.get(it.name.lowercase()) },
                    onBack = back
                )
            }
            Route.Shop -> ShopScreen(
                title = StringsManager.get("store"),
                message = StringsManager.get("comingSoon"),
                onBack = back
            )
            Route.Settings -> SettingsRoute(back)
            is Route.Stocks -> StocksRoute(back)
            is Route.Editor -> EditorRoute(route, back)
        }
    }
}

@Composable
private fun HomeRoute(navigator: IndacoNavigator) {
    val model = viewModel<HomeViewModel>(factory = screenViewModels)
    val state by model.uiState.collectAsStateWithLifecycle()
    val today by remember { calendarDays() }.collectAsStateWithLifecycle(LocalDate.now())
    val rotate by MyLensesApp.instance.autoRotateCuriosities.collectAsStateWithLifecycle(false)
    val labels = remember {
        HomeLabels(StringsManager.get("left"), StringsManager.get("right"), StringsManager.get("didYouKnow"))
    }
    // A previous scene can be composed during predictive Back, before the gesture commits.
    val visible = navigator.current == Route.Home && LocalWindowInfo.current.isWindowFocused
    CompositionLocalProvider(LocalMotion provides if (visible) LocalMotion.current else MotionPolicy()) {
        HomeScreen(
            state = state,
            today = today,
            labels = labels,
            facts = curiosities,
            autoRotate = rotate && visible,
            onSettings = navigator::settings,
            onStocks = navigator::stocks,
            onAdd = { if (navigator.current == Route.Home) navigator.add() },
            onEdit = { pairId, eye ->
                if (model.uiState.value.pair?.id == pairId) navigator.edit(pairId, eye)
            }
        )
    }
}

private const val SHEET = "indaco.sheet"

// Keep the source tab mounted. The decorated entry creates its own ViewModel and Material
// dialog, so swipe, Back and the save guard all observe the same session.
private object SheetStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? {
        val top = entries.lastOrNull() ?: return null
        if (top.metadata[SHEET] != true) return null
        return SheetScene(top, entries.dropLast(1))
    }
}

private data class SheetScene(
    val sheet: NavEntry<NavKey>,
    override val previousEntries: List<NavEntry<NavKey>>
) : OverlayScene<NavKey> {
    override val key = sheet.contentKey
    override val entries = listOf(sheet)
    override val overlaidEntries = previousEntries
    override val content: @Composable () -> Unit = { sheet.Content() }
}

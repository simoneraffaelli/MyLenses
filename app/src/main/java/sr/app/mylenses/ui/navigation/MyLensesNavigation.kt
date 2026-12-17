package sr.app.mylenses.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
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
import sr.app.mylenses.R
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.charts.ChartsScreen
import sr.app.mylenses.ui.charts.ChartsViewModel
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.home.HomeLabels
import sr.app.mylenses.ui.home.HomeScreen
import sr.app.mylenses.ui.home.HomeViewModel
import sr.app.mylenses.ui.home.homeCuriosities
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionPolicy
import sr.app.mylenses.ui.motion.motionPolicy
import sr.app.mylenses.ui.motion.systemMotionScale
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.settings.SettingsRoute
import sr.app.mylenses.ui.shop.ShopRoute
import sr.app.mylenses.utils.data.repository.RepositoryManager

@Composable
internal fun MyLensesNavigation() {
    val stack = rememberNavBackStack(Route.Home)
    val navigator = remember(stack) { IndacoNavigator(stack) }
    val top = navigator.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val switches by MyLensesApp.instance.switches.collectAsStateWithLifecycle()
    val hostState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // A Material sheet takes window focus while the activity and the source tab stay visible.
    val visible = hostState == Lifecycle.State.RESUMED && (focused || top is Route.Sheet)
    val motion = motionPolicy(switches?.motion, systemMotionScale(), visible)
    CompositionLocalProvider(LocalMotion provides motion) {
        IndacoTabs(navigator.tab, navigator::select, navigator::add) {
            NavDisplay(
                backStack = stack,
                modifier = Modifier.fillMaxSize().clipToBounds(),
                transitionSpec = { pageSlide(motion.enabled) },
                popTransitionSpec = { pageSlide(motion.enabled) },
                predictivePopTransitionSpec = { pageSlide(motion.enabled) },
                // ModalBottomSheet owns its dialog's Back, including predictive cancellation.
                onBack = { if (top == Route.Settings) navigator.close(top) },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                sceneStrategies = listOf(IndacoSceneStrategy),
                entryProvider = { key -> navigator.entry(key as Route) }
            )
        }
    }
}

// Tab changes follow tab order. Settings is one level past Home.
private fun AnimatedContentTransitionScope<Scene<NavKey>>.pageSlide(enabled: Boolean): ContentTransform {
    if (!enabled) return EnterTransition.None togetherWith ExitTransition.None
    val from = initialState.metadata[TAB] as? Tab
    val to = targetState.metadata[TAB] as? Tab
    val forward = from != null && (to == null || from < to)
    val direction = if (forward) SlideDirection.Start else SlideDirection.End
    return slideIntoContainer(direction, tween(210)) togetherWith slideOutOfContainer(direction, tween(210))
}

private fun IndacoNavigator.entry(route: Route): NavEntry<NavKey> {
    val sheet = route as? Route.Sheet
    val tab = route.tab
    return NavEntry<NavKey>(
        key = route,
        contentKey = sheet?.session ?: route.toString(),
        metadata = when {
            sheet != null -> mapOf(SHEET to true)
            tab != null -> mapOf(TAB to tab)
            else -> emptyMap()
        }
    ) {
        val back = { close(route) }
        when (route) {
            Route.Home -> HomeRoute(this)
            Route.Stats -> {
                val model = viewModel<ChartsViewModel>(factory = screenViewModels)
                val state by model.uiState.collectAsStateWithLifecycle()
                val durations = stringArrayResource(R.array.lens_durations)
                ChartsScreen(
                    state = state,
                    emptyMessage = stringResource(R.string.charts_empty),
                    durationName = { durations[it.ordinal] }
                )
            }
            Route.Shop -> {
                val enabled by MyLensesApp.instance.storeAccess.enabled.collectAsStateWithLifecycle()
                if (enabled) {
                    ShopRoute(viewModel(factory = screenViewModels))
                } else {
                    ShopScreen(message = stringResource(R.string.shop_coming_soon))
                }
            }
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
    val switches by MyLensesApp.instance.switches.collectAsStateWithLifecycle()
    val sceneState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val labels = HomeLabels(
        stringResource(R.string.eye_left), stringResource(R.string.eye_right), stringResource(R.string.home_did_you_know)
    )
    val content by RepositoryManager.curiosities.content.collectAsStateWithLifecycle()
    val curiosities = homeCuriosities(content)
    // A previous scene can be composed during predictive Back, before the gesture commits.
    val visible = navigator.tab == Tab.Home
    CompositionLocalProvider(LocalMotion provides if (visible) LocalMotion.current else MotionPolicy()) {
        HomeScreen(
            state = state,
            today = today,
            labels = labels,
            facts = curiosities,
            autoRotate = switches?.autoRotateCuriosities == true && navigator.current == Route.Home,
            fillReady = switches != null && sceneState == Lifecycle.State.RESUMED &&
                navigator.current == Route.Home && LocalWindowInfo.current.isWindowFocused,
            onSettings = navigator::settings,
            onStocks = navigator::stocks,
            onAdd = { if (navigator.current == Route.Home) navigator.add() },
            onEdit = { pairId, eye ->
                if (model.uiState.value.pair?.id == pairId) navigator.edit(pairId, eye)
            }
        )
    }
}

private const val TAB = "indaco.tab"
private const val SHEET = "indaco.sheet"

private object IndacoSceneStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? {
        val top = entries.lastOrNull() ?: return null
        return when {
            top.metadata[SHEET] == true -> SheetScene(top, entries.dropLast(1))
            top.metadata[TAB] != null -> TabScene(top)
            else -> null
        }
    }
}

// Keep Home's saved state when switching tabs, but give Android control of Back
// (including its predictive preview) at every top-level destination.
private data class TabScene(val tab: NavEntry<NavKey>) : Scene<NavKey> {
    override val key = tab.contentKey
    override val entries = listOf(tab)
    override val previousEntries = emptyList<NavEntry<NavKey>>()
    override val content: @Composable () -> Unit = { tab.Content() }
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

package sr.app.mylenses.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.ui.addnewlenses.LensEditorViewModel
import sr.app.mylenses.ui.charts.ChartsViewModel
import sr.app.mylenses.ui.home.HomeViewModel
import sr.app.mylenses.ui.navigation.Route
import sr.app.mylenses.ui.settings.SettingsViewModel
import sr.app.mylenses.ui.shop.PilotSource
import sr.app.mylenses.ui.shop.ShopViewModel
import sr.app.mylenses.ui.stocks.StocksViewModel
import sr.app.mylenses.utils.data.repository.RepositoryManager

internal val screenViewModels = viewModelFactory {
    initializer { HomeViewModel(RepositoryManager.lensesRepository) }
    initializer { ChartsViewModel(RepositoryManager.lensesRepository) }
    if (BuildConfig.STORE_PILOT) initializer { ShopViewModel(PilotSource, createSavedStateHandle()) }
    initializer { StocksViewModel(RepositoryManager.lensesRepository, createSavedStateHandle()) }
    initializer {
        val reminders = RepositoryManager.reminders
        SettingsViewModel(reminders.time, reminders::setTime)
    }
}

internal fun editorViewModels(route: Route.Editor) = viewModelFactory {
    initializer {
        val handle = createSavedStateHandle()
        handle.bindEditor(route)
        LensEditorViewModel(RepositoryManager.lensesRepository, handle)
    }
}

// Navigation 3 does not populate Safe Args. Zero is reserved for explicit additions.
// A malformed or mismatched edit uses an impossible ID so the existing stale guard blocks writes.
internal fun SavedStateHandle.bindEditor(route: Route.Editor) {
    val target = when (route) {
        is Route.Add -> 0L
        is Route.Edit -> route.pairId.takeIf { it > 0L } ?: -1L
    }
    val restored = get<Long>("pairId")
    this["pairId"] = if (restored == null || restored == target) target else -1L
}

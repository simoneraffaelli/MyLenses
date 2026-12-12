package sr.app.mylenses.ui

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import sr.app.mylenses.ui.addnewlenses.LensEditorViewModel
import sr.app.mylenses.ui.charts.ChartsViewModel
import sr.app.mylenses.ui.home.HomeViewModel
import sr.app.mylenses.ui.settings.SettingsViewModel
import sr.app.mylenses.ui.stocks.StocksViewModel
import sr.app.mylenses.utils.data.repository.RepositoryManager

internal val screenViewModels = viewModelFactory {
    initializer { HomeViewModel(RepositoryManager.lensesRepository) }
    initializer { ChartsViewModel(RepositoryManager.lensesRepository) }
    initializer { LensEditorViewModel(RepositoryManager.lensesRepository, createSavedStateHandle()) }
    initializer { StocksViewModel(RepositoryManager.lensesRepository, createSavedStateHandle()) }
    initializer {
        val reminders = RepositoryManager.reminders
        SettingsViewModel(reminders.time, reminders::setTime)
    }
}

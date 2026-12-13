package sr.app.mylenses.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import sr.app.mylenses.ui.attemptWrite
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.repository.LensStore

internal data class HomeUiState(
    val pair: LensPair? = null,
    val stocks: Int? = null,
    val deactivating: Boolean = false,
    val failed: Boolean = false
)

internal class HomeViewModel(private val lenses: LensStore) : ViewModel() {
    private val state = MutableStateFlow(HomeUiState())
    val uiState = state.asStateFlow()

    init {
        viewModelScope.launch {
            lenses.activePair.combine(lenses.stocks) { pair, stocks -> pair to stocks }
                .collect { (pair, stocks) ->
                    state.update { it.copy(pair = pair, stocks = stocks) }
                }
        }
    }

    fun deactivate(id: Long) {
        if (state.value.deactivating || state.value.pair?.id != id) return
        state.update { it.copy(deactivating = true, failed = false) }
        viewModelScope.launch {
            val success = attemptWrite { lenses.deactivateActiveLenses(id) }
            state.update { it.copy(deactivating = false, failed = !success) }
        }
    }

    fun errorShown() = state.update { it.copy(failed = false) }
}

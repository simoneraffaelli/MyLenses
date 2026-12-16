package sr.app.mylenses.ui.stocks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import sr.app.mylenses.ui.attemptWrite
import sr.app.mylenses.utils.data.repository.LensStore
import sr.app.mylenses.utils.log.LogEvent

internal data class StocksUiState(
    val stocks: Int? = null,
    val draft: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val failed: Boolean = false
) {
    val value get() = if (draft == null) stocks else draft.toIntOrNull()?.takeIf { it >= 0 }
    val editable get() = stocks != null && !saving && !saved
}

internal class StocksViewModel(
    private val lenses: LensStore,
    private val handle: SavedStateHandle
) : ViewModel() {
    private val state = MutableStateFlow(StocksUiState(draft = handle["draft"]))
    val uiState = state.asStateFlow()

    init {
        viewModelScope.launch {
            lenses.stocks.collect { count -> state.update { it.copy(stocks = count) } }
        }
    }

    fun edit(text: String) {
        if (!state.value.editable) return
        handle["draft"] = text
        state.update { it.copy(draft = text, failed = false) }
    }

    fun save() = state.value.value?.let { write(it) }

    fun reset() = write(0)

    private fun write(count: Int) {
        if (!state.value.editable) return
        state.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            val success = attemptWrite(LogEvent.STOCKS_WRITE) {
                lenses.setStocks(count)
                true
            }
            state.update { it.copy(saving = false, saved = success, failed = !success) }
        }
    }
}

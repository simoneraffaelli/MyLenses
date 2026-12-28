package sr.app.mylenses.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import sr.app.mylenses.ui.attemptWrite
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.e
import java.time.LocalTime

internal data class SettingsUiState(
    val time: LocalTime? = null,
    val retryTime: LocalTime? = null,
    val readFailed: Boolean = false,
    val saving: Boolean = false,
    val failed: Boolean = false
)

internal class SettingsViewModel(
    private val time: Flow<LocalTime>,
    private val saveTime: suspend (LocalTime) -> Unit
) : ViewModel() {
    private val state = MutableStateFlow(SettingsUiState())
    val uiState = state.asStateFlow()

    init {
        observeTime()
    }

    fun retryRead() {
        if (!state.value.readFailed) return
        state.update { it.copy(readFailed = false) }
        observeTime()
    }

    private fun observeTime() {
        viewModelScope.launch {
            time.catch { failure ->
                e(LogEvent.SETTINGS_TIME_READ, failure)
                state.update { it.copy(time = null, readFailed = true) }
            }.collect { time -> state.update { it.copy(time = time) } }
        }
    }

    fun setTime(time: LocalTime) {
        if (state.value.saving) return
        if (state.value.time == time && state.value.retryTime == null) {
            state.update { it.copy(retryTime = null) }
            return
        }
        state.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            val success = attemptWrite(LogEvent.SETTINGS_TIME_WRITE) {
                saveTime(time)
                true
            }
            state.update { it.copy(saving = false, failed = !success, retryTime = if (success) null else time) }
        }
    }

    fun errorShown() = state.update { it.copy(failed = false) }
}

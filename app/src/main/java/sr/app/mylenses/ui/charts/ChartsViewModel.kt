package sr.app.mylenses.ui.charts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import org.joda.time.DateTime
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.repository.LensStore

internal data class ChartsUiState(
    val total: Int = 0,
    val withinDeadline: Int = 0,
    val byDuration: Map<Duration, Int> = emptyMap()
) {
    val overdue get() = total - withinDeadline
}

internal class ChartsViewModel(
    lenses: LensStore,
    now: () -> DateTime = { DateTime.now() }
) : ViewModel() {
    val uiState = flow {
        lenses.historySince(now().minusDays(90)).collect { history ->
            val today = now().toLocalDate()
            emit(
                ChartsUiState(
                    total = history.size,
                    withinDeadline = history.count {
                        (it.endDate?.toLocalDate() ?: today) <= it.expirationDate.toLocalDate()
                    },
                    byDuration = history.groupingBy { it.duration }.eachCount()
                )
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ChartsUiState())
}

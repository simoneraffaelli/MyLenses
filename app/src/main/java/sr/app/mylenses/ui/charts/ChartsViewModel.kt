package sr.app.mylenses.ui.charts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.joda.time.DateTime
import sr.app.mylenses.ui.calendarDays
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
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState = calendarDays(now).flatMapLatest { today ->
        lenses.historyBetween(today.minusDays(89), today).map { history ->
            ChartsUiState(
                total = history.size,
                withinDeadline = history.count {
                    (it.endDay ?: today) <= it.expirationDate.toLocalDate()
                },
                byDuration = history.groupingBy { it.duration }.eachCount()
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ChartsUiState())
}

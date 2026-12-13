package sr.app.mylenses.ui

import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.joda.time.DateTime
import sr.app.mylenses.utils.log.w

internal fun <T> Fragment.collectState(
    state: Flow<T>,
    minimumState: Lifecycle.State = Lifecycle.State.STARTED,
    render: (T) -> Unit
) {
    val owner = viewLifecycleOwner
    owner.lifecycleScope.launch {
        owner.repeatOnLifecycle(minimumState) { state.collect { render(it) } }
    }
}

// Recheck on subscription and at midnight, including days shorter or longer than 24 hours.
internal fun calendarDays(now: () -> DateTime = { DateTime.now() }) = flow {
    while (true) {
        val current = now()
        emit(current.toLocalDate())
        val midnight = current.plusDays(1).withTimeAtStartOfDay()
        delay((midnight.millis - current.millis).coerceIn(1L, 60_000L))
    }
}.distinctUntilChanged()

internal suspend fun attemptWrite(block: suspend () -> Boolean): Boolean = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    w(failure)
    false
}

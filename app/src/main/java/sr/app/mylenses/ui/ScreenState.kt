package sr.app.mylenses.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import org.joda.time.DateTime
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.e

// Recheck on subscription and at midnight, including days shorter or longer than 24 hours.
internal fun calendarDays(now: () -> DateTime = { DateTime.now() }) = flow {
    while (true) {
        val current = now()
        emit(current.toLocalDate())
        val midnight = current.plusDays(1).withTimeAtStartOfDay()
        delay((midnight.millis - current.millis).coerceIn(1L, 60_000L))
    }
}.distinctUntilChanged()

internal suspend fun attemptWrite(event: LogEvent, block: suspend () -> Boolean): Boolean = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    e(event, failure)
    false
}

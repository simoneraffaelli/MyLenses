package sr.app.mylenses.utils.log

import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CancellationException
import sr.app.mylenses.BuildConfig
import timber.log.Timber

// Only fixed diagnostic codes can leave the app. No user input, URLs, payloads or lens data.
internal enum class LogEvent {
    UPDATE_FLOW_FAILED,
    SETTINGS_THEME_READ, SETTINGS_THEME_WRITE, SETTINGS_SWITCHES_READ, SETTINGS_SWITCHES_WRITE,
    SETTINGS_TIME_READ, SETTINGS_TIME_WRITE,
    LENSES_READ, LENSES_WRITE, LENSES_REFRESH, STOCKS_WRITE,
    REMINDERS_RECEIVER, REMINDERS_PERMISSION, REMINDERS_DELIVERY, REMINDERS_REFRESH,
    STORE_NETWORK, STORE_INVALID_REQUEST, STORE_UNAUTHORIZED, STORE_UNAVAILABLE,
    STORE_STALE, STORE_RATE_LIMITED, STORE_INVALID_RESPONSE, STORE_HTTP, STORE_LINK_FAILED,
    APPCHECK_UNAVAILABLE, APPCHECK_REFRESH,
    CURIOSITIES_NETWORK, CURIOSITIES_RETRY, CURIOSITIES_REJECTED, CURIOSITIES_UPDATED,
    CURIOSITIES_CACHE_READ, CURIOSITIES_CACHE_WRITE, CURIOSITIES_CACHE_RESET, CURIOSITIES_STORAGE;

    val tag get() = "SRLog-" + name.substringBefore('_')
}

// Exceptions can contain SQL, URLs or credentials even in nested causes and suppressed exceptions.
// Copy only the exception type and source locations. Never attach the original throwable.
internal class LogFailure(event: LogEvent, failure: Throwable) :
    Exception("${event.name} (${failure.javaClass.name})") {
    init {
        stackTrace = failure.stackTrace.take(32).toTypedArray()
    }
}

internal fun d(event: LogEvent) {
    if (BuildConfig.DEBUG) Timber.tag(event.tag).d(event.name)
}

internal fun w(event: LogEvent, failure: Throwable? = null) {
    if (failure is CancellationException) return
    Timber.tag(event.tag).w(failure?.let { LogFailure(event, it) }, event.name)
}

internal fun e(event: LogEvent, failure: Throwable) {
    if (failure is CancellationException) return
    val safe = LogFailure(event, failure)
    Timber.tag(event.tag).e(safe, event.name)
    if (!BuildConfig.DEBUG) FirebaseCrashlytics.getInstance().recordException(safe)
}

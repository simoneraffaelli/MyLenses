package sr.app.mylenses.utils.log.tree.loggly.formatters.json

import android.os.Build
import android.util.Log
import com.google.gson.Gson
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.LogFailure
import sr.app.mylenses.utils.log.tree.loggly.formatters.json.model.LogJsonAdditionalDetailModel
import sr.app.mylenses.utils.log.tree.loggly.formatters.json.model.LogJsonModel

internal class LogglyJsonFormatter(
    private val details: LogJsonAdditionalDetailModel = LogJsonAdditionalDetailModel(
        appVersion = BuildConfig.VERSION_NAME,
        androidVersion = Build.VERSION.RELEASE,
        device = "${Build.MANUFACTURER}_${Build.MODEL}"
    )
) {
    private val gson = Gson()

    fun format(priority: Int, tag: String?, message: String, failure: Throwable?): String? {
        val level = when (priority) {
            Log.WARN -> "WARN"
            Log.ERROR -> "ERROR"
            else -> return null
        }
        // Timber appends the stack to the message. Rebuild the event from the allowlist,
        // ignoring arbitrary Timber output and serializing the sanitized stack only once.
        if (failure != null && failure !is LogFailure) return null
        val code = message.substringBefore('\n')
        val event = LogEvent.entries.firstOrNull { it.name == code && it.tag == tag } ?: return null
        return gson.toJson(
            LogJsonModel(level, event.tag, event.name, failure?.stackTraceToString(), details)
        )
    }
}

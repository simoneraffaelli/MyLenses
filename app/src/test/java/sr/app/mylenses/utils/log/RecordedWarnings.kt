package sr.app.mylenses.utils.log

import android.util.Log
import timber.log.Timber

internal suspend fun recordedWarnings(block: suspend () -> Unit): List<String> {
    val warnings = mutableListOf<String>()
    val tree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority >= Log.WARN) warnings.add(message.substringBefore('\n'))
        }
    }
    Timber.plant(tree)
    try {
        block()
    } finally {
        Timber.uproot(tree)
    }
    return warnings
}

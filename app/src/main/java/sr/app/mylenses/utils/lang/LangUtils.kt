package sr.app.mylenses.utils.lang

import android.content.Context
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.utils.data.langAssetPath
import java.util.*


internal val defaultLanguageLocale = Locale.ENGLISH
internal fun langFileName(localeCode: String) = "lang-$localeCode.json"

internal val currentLocale: Locale
    get() {
        return Locale.getDefault().takeIf { it.isSupported(MyLensesApp.instance) }
            ?: defaultLanguageLocale
    }

fun Locale.isSupported(context: Context): Boolean {
    return context.assets.list(langAssetPath.trimEnd('/'))?.contains(langFileName(this.language)) == true
}

internal data class Curiosity(val id: String, val text: String)

internal fun Map<String, String>.toCuriosities() = mapNotNull { (key, text) ->
    if (key.startsWith("cur-") && text.isNotBlank()) Curiosity(key, text) else null
}

// Language files are refreshed in the background. StringsManager exposes a process snapshot.
internal val curiosities by lazy { StringsManager.publicMap.toCuriosities() }

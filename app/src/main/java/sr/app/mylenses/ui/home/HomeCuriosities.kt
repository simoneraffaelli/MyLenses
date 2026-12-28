package sr.app.mylenses.ui.home

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import sr.app.mylenses.R
import sr.app.mylenses.utils.data.curiosities.Curiosity
import sr.app.mylenses.utils.data.curiosities.Fact
import sr.app.mylenses.utils.data.curiosities.factLanguages
import java.util.Locale

private val translatedFacts = mapOf(
    "cur-1" to R.string.curiosity_1,
    "cur-2" to R.string.curiosity_2,
    "cur-3" to R.string.curiosity_3,
    "cur-4" to R.string.curiosity_4,
    "cur-5" to R.string.curiosity_5,
    "cur-6" to R.string.curiosity_6,
    "cur-7" to R.string.curiosity_7,
    "cur-8" to R.string.curiosity_8,
    "cur-9" to R.string.curiosity_9
)

private fun Context.resourcesFor(locale: Locale): Resources =
    createConfigurationContext(Configuration().apply { setLocale(locale) }).resources

internal fun Context.localizedFacts(content: List<Fact>?): List<Curiosity> {
    if (content == null) {
        return listOf(
            Curiosity("cur-4", getString(R.string.curiosity_4)),
            Curiosity("cur-6", getString(R.string.curiosity_6))
        )
    }
    if (content.isEmpty()) return emptyList()
    if (resources.getBoolean(R.bool.use_italian_facts)) {
        return content.map { Curiosity(it.id, it.it) }
    }
    if (content.first().translations != null) {
        // Resolve against all UI languages even if this fact is only partially translated.
        val languages = (factLanguages + "it" + "en").toTypedArray()
        val language = resources.configuration.locales.getFirstMatch(languages)?.language ?: "en"
        return content.map { Curiosity(it.id, it.translations?.get(language) ?: it.en) }
    }
    // A cached bilingual publication can still be displayed on an offline upgrade.
    val english = resourcesFor(Locale.ENGLISH)
    val italian = resourcesFor(Locale.ITALIAN)
    return content.map { fact ->
        val id = translatedFacts[fact.id]
        val text = if (id != null && fact.en == english.getString(id) && fact.it == italian.getString(id)) {
            getString(id)
        } else fact.en
        Curiosity(fact.id, text)
    }
}

@Composable
internal fun homeCuriosities(content: List<Fact>?): List<Curiosity> {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current.locales, content) {
        context.localizedFacts(content)
    }
}

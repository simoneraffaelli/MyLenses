package sr.app.mylenses.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import sr.app.mylenses.R
import sr.app.mylenses.utils.data.curiosities.BilingualFact
import sr.app.mylenses.utils.data.curiosities.Curiosity

@Composable
internal fun homeCuriosities(content: List<BilingualFact>?): List<Curiosity> {
    if (content == null) {
        return listOf(
            Curiosity("cur-4", stringResource(R.string.curiosity_4)),
            Curiosity("cur-6", stringResource(R.string.curiosity_6))
        )
    }
    val locale = LocalConfiguration.current.locales.getFirstMatch(arrayOf("it", "en"))
    return remember(content, locale) {
        content.map { Curiosity(it.id, if (locale?.language == "it") it.it else it.en) }
    }
}

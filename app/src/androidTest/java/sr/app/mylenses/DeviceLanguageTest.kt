package sr.app.mylenses

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.home.localizedFacts
import sr.app.mylenses.utils.data.curiosities.Fact
import sr.app.mylenses.utils.data.curiosities.factLanguages

@RunWith(AndroidJUnit4::class)
class DeviceLanguageTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private fun device(tags: String): Context =
        app.createConfigurationContext(Configuration().apply { setLocales(LocaleList.forLanguageTags(tags)) })

    private val titles = mapOf(
        "en-US" to "Settings", "it-CH" to "Impostazioni", "ru-RU" to "Настройки",
        "pl-PL" to "Ustawienia", "es-MX" to "Ajustes", "fr-CA" to "Paramètres",
        "nl-BE" to "Instellingen", "de-AT" to "Einstellungen", "uk-UA" to "Налаштування",
        "pt-PT" to "Definições", "pt-BR" to "Definições", "hi-IN" to "सेटिंग",
        "hu-HU" to "Beállítások", "cs-CZ" to "Nastavení", "el-GR" to "Ρυθμίσεις"
    )

    @Test
    fun androidResolvesRegionVariantsAndFormatsCountsWithoutChangingTheDevice() {
        for ((tag, label) in titles) {
            val r = device(tag).resources
            assertEquals(tag, label, r.getString(R.string.settings_title))
            if (BuildConfig.DEBUG) assertTrue(tag, r.getString(R.string.app_name).endsWith(" Debug"))
            assertEquals(tag, 7, r.getStringArray(R.array.lens_durations).size)
            for (count in listOf(0, 1, 2, 5, 11, 21, 22, 101)) {
                for (id in listOf(R.plurals.home_stock, R.plurals.shop_boxes, R.plurals.shop_lenses,
                    R.plurals.shop_history_days, R.plurals.shop_wait, R.plurals.favorite_low, R.plurals.favorite_count)) {
                    assertFalse(tag, r.getQuantityString(id, count, count).contains('%'))
                }
                assertTrue(r.getQuantityString(R.plurals.editor_duration, count, "A", count).contains("A"))
                assertFalse(r.getString(R.string.catalog_apply, count).contains('%'))
                assertTrue(r.getString(R.string.catalog_usual, "€").contains("€"))
            }
        }
        assertEquals("Settings", device("ja-JP").getString(R.string.settings_title))
        assertEquals("Einstellungen", device("de-DE,it-IT").getString(R.string.settings_title))
    }

    @Test
    fun slavicUnitsFollowTheNumberDisplayedSeparately() {
        fun units(tag: String): List<String> {
            val r = device(tag).resources
            return listOf(1, 2, 5, 11, 21, 22).map { r.getQuantityString(R.plurals.stocks_unit, it) }
        }
        assertEquals(listOf("линза", "линзы", "линз", "линз", "линза", "линзы"), units("ru"))
        assertEquals(listOf("лінза", "лінзи", "лінз", "лінз", "лінза", "лінзи"), units("uk"))
        assertEquals(listOf("soczewka", "soczewki", "soczewek", "soczewek", "soczewek", "soczewki"), units("pl"))
        assertEquals(listOf("čočka", "čočky", "čoček", "čoček", "čoček", "čoček"), units("cs"))
    }

    @Test
    fun publishedTranslationsOverrideBundledTextAndEmptyOnesFallBackToEnglish() {
        val fact = Fact("cur-1", device("it").getString(R.string.curiosity_1),
            device("en").getString(R.string.curiosity_1), factLanguages.associateWith { "New $it" })
        val cleared = fact.copy(id = "cur-2", translations = emptyMap())
        for (tag in titles.keys + listOf("ja-JP", "pl-PL,it-IT")) {
            val language = tag.substringBefore('-')
            val translated = device(tag).localizedFacts(listOf(fact, cleared, fact.copy(id = "cur-10")))
            val expected = when (language) {
                "it" -> fact.it
                "en", "ja" -> fact.en
                else -> "New $language"
            }
            assertEquals(tag, listOf(expected, if (language == "it") fact.it else fact.en, expected),
                translated.map { it.text })
        }
        val missing = fact.copy(translations = mapOf("de" to "Neu"))
        assertEquals(fact.en, device("pl-PL,de-DE").localizedFacts(listOf(missing)).single().text)
        assertEquals(fact.en, device("fr").localizedFacts(listOf(fact.copy(translations = emptyMap()))).single().text)
    }

    @Test
    fun translatedFactsRespectBothSourceTextsAndThePublishedSelection() {
        val en = device("en")
        val italian = device("it")
        val ids = listOf(R.string.curiosity_1, R.string.curiosity_2, R.string.curiosity_3,
            R.string.curiosity_4, R.string.curiosity_5, R.string.curiosity_6,
            R.string.curiosity_7, R.string.curiosity_8, R.string.curiosity_9)
        val facts = ids.mapIndexed { i, id -> Fact("cur-${i + 1}", italian.getString(id), en.getString(id)) }
        for (tag in titles.keys) {
            val context = device(tag)
            val translated = context.localizedFacts(facts.reversed())
            assertEquals(facts.reversed().map { it.id }, translated.map { it.id })
            assertEquals(ids.reversed().map { context.getString(it) }, translated.map { it.text })
            if (!tag.startsWith("en")) {
                translated.forEach { row -> assertNotEquals(tag, facts.single { it.id == row.id }.en, row.text) }
            }
            assertEquals(listOf("cur-4", "cur-6"), context.localizedFacts(null).map { it.id })
            assertTrue(context.localizedFacts(emptyList()).isEmpty())
        }
        val changed = listOf(facts.first().copy(it = "Nuova"), facts[1].copy(en = "Updated"),
            Fact("cur-100", "Esempio", "Example"))
        for (tag in titles.keys.filterNot { it.startsWith("it") } + "ja-JP") {
            assertEquals(tag, changed.map { it.en }, device(tag).localizedFacts(changed).map { it.text })
        }
        assertEquals(changed.map { it.en }, device("pl-PL,it-IT").localizedFacts(changed).map { it.text })
        assertEquals(changed.map { it.it }, device("it-IT,pl-PL").localizedFacts(changed).map { it.text })
    }
}

package sr.app.mylenses.utils.data.store

import java.text.Normalizer
import java.util.Locale

internal val BRAND_KEY = Regex("[A-Za-z0-9_-]{21}[AQgw]")
internal val STORE_FREQUENCIES = listOf("daily", "biweekly", "monthly", "other")
internal val STORE_TYPES = listOf("spherical", "toric", "multifocal")

internal data class StoreSearch(
    val query: String? = null,
    val brand: String? = null,
    val pack: Int? = null,
    val boxes: Int? = null,
    val brands: Set<String> = emptySet(),
    val frequencies: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val drops: Boolean = false
) {
    init {
        require(query == null || validQuery(query))
        require(brand == null || (brand.any(Char::isLetter) && validQuery(brand)))
        require(pack == null || pack in 1..9999)
        require(boxes == null || boxes in 1..9999)
        require(brands.size <= MAX_BRANDS && brands.all(BRAND_KEY::matches))
        require(STORE_FREQUENCIES.containsAll(frequencies) && STORE_TYPES.containsAll(types))
    }

    override fun toString() = "StoreSearch(redacted)"

    companion object {
        const val MAX_BRANDS = 28

        private val whitespace = Regex("""[\p{Z}\s\u0085\u001C-\u001F]""")
        private val allowed = Regex("""[\p{L}\p{N}\p{M} '’.,/&+()®™-]*""")
        private val marks = Regex("""\p{M}+""")
        private val words = Regex("""[\p{L}\p{N}]+""")
        private val labels = Regex("""[\p{L}\p{Nl}\p{No}]+""")
        // Keep the existing Android exclusions for standalone occhio, axis and diopter(s).
        private val prescription = Regex(
            """(?:^| )(?:diottri[ae]|pwr|sph|cyl|asse|addizione|occhio|axis|diopters?)(?: |$)"""
        )
        private val power = Regex(
            """[\p{Nd}+-] *[.,] *\p{Nd}|(?:^|[^\p{L}\p{N}_])[.,+-] *\p{Nd}"""
        )

        // Empty UI input removes q. No empty value is sent to the server.
        fun validQuery(text: String): Boolean = checkedTerms(text) != null

        fun terms(text: String): List<String> = requireNotNull(checkedTerms(text))

        private fun checkedTerms(text: String): List<String>? {
            if (text.codePointCount(0, text.length) > 80) return null
            val spaced = text.replace(whitespace, " ")
            if (spaced.isBlank()) return emptyList()
            if (!allowed.matches(spaced)) return null
            val decomposed = Normalizer.normalize(spaced.replace("®", "").replace("™", ""), Normalizer.Form.NFKD)
            val plain = decomposed.replace(marks, "").lowercase(Locale.ROOT)
                .replace("ß", "ss").replace('ς', 'σ')
            // Numbers split prescription labels, but remain in commercial search tokens.
            val names = labels.findAll(plain).joinToString(" ") { it.value }
            if (prescription.containsMatchIn(names) || power.containsMatchIn(plain)) return null
            return words.findAll(plain).map { it.value }.toList().takeIf { it.isNotEmpty() }
        }
    }
}

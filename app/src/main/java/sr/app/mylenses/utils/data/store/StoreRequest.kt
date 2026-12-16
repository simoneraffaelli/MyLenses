package sr.app.mylenses.utils.data.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

internal enum class StoreEndpoint { MARKETS, FILTERS, PRODUCTS, DEALS, DETAIL, OFFERS }
internal enum class DealProfile { BALANCED, BROAD, STRICT }
internal enum class DealEvidence { ANY, BOTH }
internal enum class DealSort { VALUE, TOTAL, UNIT }
internal enum class OfferSort { TOTAL, UNIT }
internal enum class Delivery { KNOWN, FREE }

internal class StoreSearch(
    val query: String? = null,
    val brand: String? = null,
    val pack: Int? = null,
    val boxes: Int? = null
) {
    init {
        for (text in listOfNotNull(query, brand)) {
            require(text.length in 1..80 && text.any(Char::isLetter))
            require(text.all { it.isLetterOrDigit() || it in " .,'’&+-()/®™" })
            require(!prescription.containsMatchIn(text))
        }
        require(pack == null || pack in 1..9999)
        require(boxes == null || boxes in 1..9999)
    }

    private companion object {
        val prescription = Regex(
            """\d[.,]\d|(?:^|\s)[+-]\s*\d|\b(?:diottrie|pwr|sph|cyl|asse|addizione|occhio|axis|diopters?)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}

internal data class StoreKey(
    val endpoint: StoreEndpoint,
    val productId: String?,
    val params: Map<String, String>
) {
    val cacheable get() = endpoint != StoreEndpoint.MARKETS && endpoint != StoreEndpoint.DETAIL &&
        "q" !in params && "brand" !in params
}

// Callers follow the returned continuation. They cannot change market, filters or order mid-page.
internal class StoreRequest<T> private constructor(
    val key: StoreKey,
    val serializer: KSerializer<T>
) {
    init {
        require(key.productId == null || key.productId.matches(Regex("[a-z0-9]+(?:-[a-z0-9]+)*")))
        key.params["revision"]?.let { require(it.matches(REVISION)) }
        key.params["shop"]?.let { require(it.matches(Regex("[a-z0-9_-]{1,48}"))) }
    }

    fun next(offset: Int, revision: String): StoreRequest<T> {
        require(offset in 1..1_000_000 && "limit" in key.params)
        val params = key.params + mapOf("offset" to offset.toString(), "revision" to revision)
        return StoreRequest(key.copy(params = params), serializer)
    }

    fun restart(): StoreRequest<T> =
        StoreRequest(key.copy(params = key.params - "offset" - "revision"), serializer)

    companion object {
        val REVISION = Regex("[a-f0-9]{64}")

        fun markets() = StoreRequest(StoreKey(StoreEndpoint.MARKETS, null, emptyMap()), serializer<StoreMarkets>())

        fun filters(market: String) = StoreRequest(
            StoreKey(StoreEndpoint.FILTERS, null, params(market)), serializer<StoreFilters>()
        )

        fun product(market: String, productId: String, revision: String? = null) = StoreRequest(
            StoreKey(StoreEndpoint.DETAIL, productId, params(market, revision)), serializer<StoreDetail>()
        )

        fun products(
            market: String,
            search: StoreSearch = StoreSearch(),
            limit: Int = 25,
            revision: String? = null
        ) = StoreRequest(
            StoreKey(StoreEndpoint.PRODUCTS, null, params(market, revision, limit, search) + ("include" to "prices")),
            serializer<StorePage<StoreProduct>>()
        )

        fun deals(
            market: String,
            search: StoreSearch = StoreSearch(),
            shop: String? = null,
            profile: DealProfile = DealProfile.BALANCED,
            evidence: DealEvidence = DealEvidence.ANY,
            sort: DealSort = DealSort.VALUE,
            limit: Int = 10,
            revision: String? = null
        ): StoreRequest<StorePage<StoreDeal>> {
            val query = params(market, revision, limit, search, shop) + mapOf(
                "profile" to profile.name.lowercase(),
                "evidence" to evidence.name.lowercase(),
                "sort" to sort.name.lowercase()
            )
            return StoreRequest(StoreKey(StoreEndpoint.DEALS, null, query), serializer())
        }

        fun offers(
            market: String,
            productId: String,
            format: StoreFormat,
            shop: String? = null,
            delivery: Delivery? = null,
            sort: OfferSort = OfferSort.TOTAL,
            limit: Int = 25,
            revision: String? = null
        ): StoreRequest<StorePage<StoreOffer>> {
            val query = buildMap {
                putAll(params(market, revision, limit, shop = shop))
                put("pack", format.pack.toString())
                put("boxes", format.boxes.toString())
                put("sort", sort.name.lowercase())
                delivery?.let { put("delivery", it.name.lowercase()) }
            }
            return StoreRequest(StoreKey(StoreEndpoint.OFFERS, productId, query), serializer())
        }

        private fun params(
            market: String,
            revision: String? = null,
            limit: Int? = null,
            search: StoreSearch? = null,
            shop: String? = null
        ) = buildMap {
            require(market.matches(Regex("[a-zA-Z]{2}")))
            put("market", market.uppercase())
            revision?.let { put("revision", it) }
            limit?.let {
                require(it in 1..100)
                put("limit", it.toString())
            }
            search?.query?.let { put("q", it) }
            search?.brand?.let { put("brand", it) }
            search?.pack?.let { put("pack", it.toString()) }
            search?.boxes?.let { put("boxes", it.toString()) }
            shop?.let { put("shop", it) }
        }
    }
}

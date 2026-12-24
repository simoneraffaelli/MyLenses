package sr.app.mylenses.utils.data.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

internal enum class StoreEndpoint { MARKETS, FILTERS, PRODUCTS, DEALS, DETAIL, OFFERS }
internal enum class DealProfile { BALANCED, BROAD, STRICT }
internal enum class DealEvidence { ANY, BOTH }
internal enum class DealSort { VALUE, TOTAL, UNIT }
internal enum class OfferSort { TOTAL, UNIT }
internal enum class Delivery { KNOWN, FREE }

internal data class StoreKey(
    val endpoint: StoreEndpoint,
    val productId: String?,
    val params: Map<String, String>,
    val formatId: String? = null
) {
    val privateLookup get() = "q" in params || "brand" in params || "ids" in params || "anchor" in params
    val cacheable get() = endpoint != StoreEndpoint.MARKETS && endpoint != StoreEndpoint.DETAIL && !privateLookup

    override fun toString() = "StoreKey($endpoint)"
}

// Callers follow the returned continuation. They cannot change market, filters or order mid-page.
internal class StoreRequest<T> private constructor(
    val key: StoreKey,
    val serializer: KSerializer<T>
) {
    init {
        require(key.productId == null || key.productId.matches(PRODUCT_ID))
        key.params["revision"]?.let { require(it.matches(REVISION)) }
        key.params["shop"]?.let { require(it.matches(PRODUCT_ID)) }
    }

    fun next(offset: Int, revision: String): StoreRequest<T> {
        require(offset in 1..1_000_000 && "limit" in key.params)
        require(key.params["revision"]?.let { it == revision } != false)
        val params = key.params - "anchor" + mapOf("offset" to offset.toString(), "revision" to revision)
        return StoreRequest(key.copy(params = params), serializer)
    }

    companion object {
        val REVISION = Regex("[a-f0-9]{64}")

        fun markets(revision: String? = null) = StoreRequest(
            StoreKey(StoreEndpoint.MARKETS, null, revision?.let { mapOf("revision" to it) }.orEmpty()),
            serializer<StoreMarkets>()
        )

        fun filters(market: String) = StoreRequest(
            StoreKey(StoreEndpoint.FILTERS, null, params(market)), serializer<StoreFilters>()
        )

        fun filters(market: String, search: StoreSearch, revision: String) = StoreRequest(
            StoreKey(StoreEndpoint.FILTERS, null, params(market, revision, search = search, catalog = true)),
            serializer<StoreFilters>()
        )

        fun catalog(
            market: String,
            search: StoreSearch,
            revision: String,
            offset: Int = 0,
            anchor: String? = null,
            limit: Int = 25
        ): StoreRequest<StorePage<StoreProduct>> {
            require(offset in 0..1_000_000 && (anchor == null || anchor.matches(PRODUCT_ID)))
            val query = buildMap {
                putAll(params(market, revision, limit, search, catalog = true))
                put("include", "prices")
                if (offset > 0 || anchor != null) put("offset", offset.toString())
                anchor?.let { put("anchor", it) }
            }
            return StoreRequest(StoreKey(StoreEndpoint.PRODUCTS, null, query), serializer())
        }

        fun batch(market: String, ids: List<String>, revision: String): StoreRequest<StorePage<StoreProduct>> {
            require(ids.size in 1..25 && ids.distinct().size == ids.size && ids.all(PRODUCT_ID::matches))
            val query = params(market, revision) + mapOf(
                "view" to "catalog", "include" to "prices", "ids" to ids.joinToString(",")
            )
            return StoreRequest(StoreKey(StoreEndpoint.PRODUCTS, null, query), serializer())
        }

        fun product(market: String, productId: String, revision: String) = StoreRequest(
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
            revision: String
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
            limit: Int? = 25,
            revision: String
        ): StoreRequest<StorePage<StoreOffer>> {
            val query = buildMap {
                putAll(params(market, revision, limit, shop = shop))
                put("pack", format.pack.toString())
                put("boxes", format.boxes.toString())
                put("sort", sort.name.lowercase())
                delivery?.let { put("delivery", it.name.lowercase()) }
            }
            return StoreRequest(StoreKey(StoreEndpoint.OFFERS, productId, query, format.formatId), serializer())
        }

        private fun params(
            market: String,
            revision: String? = null,
            limit: Int? = null,
            search: StoreSearch? = null,
            shop: String? = null,
            catalog: Boolean = false
        ) = buildMap {
            require(market.matches(Regex("[a-zA-Z]{2}")))
            put("market", market.uppercase())
            revision?.let { put("revision", it) }
            limit?.let {
                require(it in 1..100)
                put("limit", it.toString())
            }
            if (catalog) {
                requireNotNull(search)
                require(search.brand == null)
                put("view", "catalog")
                if (search.brands.isNotEmpty()) put("brands", search.brands.sorted().joinToString(","))
                if (search.frequencies.isNotEmpty()) {
                    put("frequencies", STORE_FREQUENCIES.filter { it in search.frequencies }.joinToString(","))
                }
                if (search.types.isNotEmpty()) put("types", STORE_TYPES.filter { it in search.types }.joinToString(","))
                if (search.drops) put("drops", "1")
            } else if (search != null) {
                require(search.brands.isEmpty() && search.frequencies.isEmpty() && search.types.isEmpty() && !search.drops)
            }
            search?.query?.takeIf { StoreSearch.terms(it).isNotEmpty() }?.let { put("q", it) }
            search?.brand?.let { put("brand", it) }
            search?.pack?.let { put("pack", it.toString()) }
            search?.boxes?.let { put("boxes", it.toString()) }
            shop?.let { put("shop", it) }
        }
    }
}

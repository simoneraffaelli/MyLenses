package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DateTimeException
import java.time.Instant

internal const val MAX_STORE_TTL_MS = 30_000L

internal sealed interface StoreResult<out T> {
    data class Loaded<T>(
        val data: T,
        val context: StoreContext,
        val next: StoreRequest<T>?,
        val ttlMillis: Long,
        val revalidated: Boolean = false
    ) : StoreResult<T>

    class Inactive(val context: StoreContext) : StoreResult<Nothing>
    data class Failure(val reason: StoreError, val retryAfterSeconds: Long? = null) : StoreResult<Nothing>
}

internal enum class StoreError {
    INVALID_PARAMETERS, ATTESTATION_FAILED, UNAUTHORIZED, NOT_FOUND, CATALOG_CHANGED,
    RATE_LIMITED, ANDROID_UNAVAILABLE, ATTESTATION_UNAVAILABLE, CATALOG_UNAVAILABLE,
    NETWORK, EXPIRED, INVALID_RESPONSE, HTTP
}

internal object StoreDecoder {
    private val json = Json { ignoreUnknownKeys = true }

    fun error(reply: StoreReply): StoreResult.Failure {
        val reason = when (reply.code) {
            400 -> StoreError.INVALID_PARAMETERS
            401 -> StoreError.UNAUTHORIZED
            404 -> StoreError.NOT_FOUND
            409 -> StoreError.CATALOG_CHANGED
            429 -> if ((reply.retryAfter ?: 0L) > 0L) StoreError.RATE_LIMITED else StoreError.INVALID_RESPONSE
            503 -> when (errorCode(reply)) {
                "android_unavailable" -> StoreError.ANDROID_UNAVAILABLE
                "attestation_unavailable" -> StoreError.ATTESTATION_UNAVAILABLE
                else -> StoreError.CATALOG_UNAVAILABLE
            }
            else -> StoreError.HTTP
        }
        val wait = reply.retryAfter?.takeIf { it > 0L && (reply.code == 429 || reply.code == 503) }
        return StoreResult.Failure(reason, wait)
    }

    fun errorCode(reply: StoreReply): String? = try {
        json.parseToJsonElement(reply.body).jsonObject["error"]?.jsonPrimitive?.content
    } catch (_: IllegalArgumentException) {
        null
    }

    fun <T> decode(
        request: StoreRequest<T>,
        body: String,
        now: Instant,
        ttlMillis: Long?,
        revalidated: Boolean = false
    ): StoreResult<T> = storeTimes.scoped {
        decodeResponse(request, body, now, ttlMillis, revalidated)
    }

    private fun <T> decodeResponse(
        request: StoreRequest<T>,
        body: String,
        now: Instant,
        ttlMillis: Long?,
        revalidated: Boolean
    ): StoreResult<T> {
        try {
            require(ttlMillis != null && ttlMillis in 0..MAX_STORE_TTL_MS)
            if (ttlMillis == 0L) return StoreResult.Failure(StoreError.EXPIRED)
            val root = json.parseToJsonElement(body)
            val key = request.key
            val context = json.decodeFromJsonElement<StoreContext>(root)
            require(context.market == (key.params["market"] ?: "IT") && context.market == "IT")
            require(context.publishable && context.mode == "catalog" && context.currency == "EUR")
            require(context.revision.matches(StoreRequest.REVISION))
            if (key.params["revision"]?.let { it != context.revision } == true) {
                return StoreResult.Failure(StoreError.CATALOG_CHANGED)
            }
            if (context.status != MarketStatus.READY) return StoreResult.Inactive(context)
            val asOf = instant(context.asOf)
            require(asOf < context.expiresAt)
            if (now >= context.expiresAt) return StoreResult.Failure(StoreError.EXPIRED)
            val data = json.decodeFromJsonElement(request.serializer, root)
            when (data) {
                is StoreMarkets -> require(data.publishable && data.items.singleOrNull() ==
                    StoreMarket(context.market, context.currency, context.status))
                is StoreDetail -> require(data.product.id == key.productId && data.product.withoutPrices() == data.product)
                is StorePage<*> -> validatePage(data, key, root.jsonObject)
                is StoreFilters -> if (key.params["view"] == "catalog") validateFilters(data, root.jsonObject)
            }
            // The context normally expires first. Clip it defensively to every visible price.
            var expiry = context.expiresAt
            for (quote in (data as? StorePage<*>)?.quotes().orEmpty()) {
                require(instant(quote.verifiedAt) <= asOf)
                require((asOf < instant(quote.greenUntil)) == (quote.freshness == Freshness.GREEN))
                expiry = minOf(expiry, quote.deadline)
            }
            if (now >= expiry || asOf >= expiry) return StoreResult.Failure(StoreError.EXPIRED)
            val next = (data as? StorePage<*>)?.nextOffset?.let { request.next(it, context.revision) }
            val checked = if (expiry == context.expiresAt) context else context.copy(validUntil = expiry.toString())
            return StoreResult.Loaded(data, checked, next, ttlMillis, revalidated)
        } catch (_: IllegalArgumentException) {
            return StoreResult.Failure(StoreError.INVALID_RESPONSE)
        } catch (_: DateTimeException) {
            return StoreResult.Failure(StoreError.INVALID_RESPONSE)
        }
    }

    private fun StorePage<*>.quotes(): Sequence<StoreOffer> = sequence {
        for (item in items) {
            when (item) {
                is StoreOffer -> yield(item)
                is StoreDeal -> yield(item.offer)
                is StoreProduct -> for (option in item.options) option.best?.let { yield(it) }
            }
        }
    }

    private fun validateFilters(filters: StoreFilters, root: JsonObject) {
        require(root.keys.containsAll(listOf("brand_options", "frequencies", "types", "has_drops", "total")))
        require(filters.total >= 0)
        require(filters.brandOptions.distinctBy { it.key }.size == filters.brandOptions.size)
        require(filters.brandOptions.map { it.label }.toSet() == filters.brands.toSet())
        require(filters.frequencies == STORE_FREQUENCIES.filter { it in filters.frequencies })
        require(filters.types == STORE_TYPES.filter { it in filters.types })
        require(filters.brandOptions.isNotEmpty() && filters.frequencies.isNotEmpty() && filters.types.isNotEmpty())
    }

    private fun validatePage(page: StorePage<*>, key: StoreKey, root: JsonObject) {
        val params = key.params
        val requested = params["offset"]?.toInt() ?: 0
        if ("ids" in params) {
            require(page.offset == 0 && page.limit == 25 && page.total == page.count && page.nextOffset == null)
        } else {
            require("missing_ids" !in root)
            require(page.limit?.toString() == params["limit"])
            if ("anchor" !in params) require(page.offset == requested)
        }
        require(page.productId == key.productId && page.sort == params["sort"])
        require(page.profile == params["profile"] && page.evidence == params["evidence"])
        when (key.endpoint) {
            StoreEndpoint.OFFERS -> for (item in page.items) {
                require(item is StoreOffer && item.variantId == key.productId)
                require(item.pack.toString() == params["pack"] && item.boxes.toString() == params["boxes"])
            }
            StoreEndpoint.PRODUCTS -> {
                val products = page.items.map { item ->
                    val product = requireNotNull(item as? StoreProduct)
                    require(product.options.all { (it.best != null) == (it.deliveredSellers > 0) })
                    product
                }
                require(products.distinctBy { it.id }.size == products.size)
                if (params["view"] == "catalog") validateCatalog(page, products, key, root, requested)
            }
            else -> Unit
        }
    }

    private fun validateCatalog(
        page: StorePage<*>,
        products: List<StoreProduct>,
        key: StoreKey,
        root: JsonObject,
        requested: Int
    ) {
        val params = key.params
        val ids = products.map { it.id }
        require(products.all { it.brandKey != null && it.matchesSelection(params) })
        // A missing nullable field is not a verified absence of a price.
        for (row in requireNotNull(root["items"]).jsonArray) {
            for (option in requireNotNull(row.jsonObject["options"]).jsonArray) {
                require("best" in option.jsonObject && "usual_cents" in option.jsonObject)
            }
        }
        params["ids"]?.split(',')?.let { batch ->
            require(ids == batch.filter { it in ids })
            require(page.missingIds == batch.filterNot { it in ids })
        }
        params["anchor"]?.let { anchor ->
            val limit = requireNotNull(page.limit)
            val last = (page.total - 1).coerceAtLeast(0)
            require(page.offset % limit == 0 && page.offset <= last)
            if (anchor !in ids) require(page.offset == minOf(requested, last) / limit * limit)
        }
    }

    private fun StoreProduct.matchesSelection(params: Map<String, String>): Boolean {
        if (params["brands"]?.split(',')?.let { brandKey == null || brandKey !in it } == true) return false
        val frequency = if (replacement in listOf("quarterly", "annual")) "other" else replacement
        if (params["frequencies"]?.split(',')?.let { frequency !in it } == true) return false
        if (params["types"]?.split(',')?.let { !lensTypes.containsAll(it) } == true) return false
        return options.any { option ->
            val reduced = option.best?.let { (option.usualCents ?: 0L) > it.amountCents } == true
            ("drops" !in params || reduced) &&
                ("pack" !in params || params["pack"] == option.pack.toString()) &&
                ("boxes" !in params || params["boxes"] == option.boxes.toString())
        }
    }
}

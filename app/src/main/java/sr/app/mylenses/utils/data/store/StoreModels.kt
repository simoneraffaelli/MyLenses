package sr.app.mylenses.utils.data.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.math.RoundingMode
import java.time.Instant
import java.time.OffsetDateTime

internal val PRODUCT_ID = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

@Serializable
internal enum class MarketStatus {
    @SerialName("ready") READY,
    @SerialName("empty") EMPTY,
    @SerialName("disabled") DISABLED,
    @SerialName("unsupported") UNSUPPORTED
}

@Serializable
internal data class StoreMarket(val market: String, val currency: String, val status: MarketStatus)

@Serializable
internal data class StoreMarkets(val items: List<StoreMarket>, val publishable: Boolean)

@Serializable
internal data class StoreContext(
    val market: String,
    val currency: String,
    @SerialName("as_of") val asOf: String,
    val revision: String,
    @SerialName("valid_until") val validUntil: String,
    val mode: String,
    val publishable: Boolean,
    val status: MarketStatus
) {
    val expiresAt: Instant get() = instant(validUntil)
}

// A decoder runs synchronously. Share only exact timestamp parses within its
// response, never clock decisions, prices, or validity across requests.
internal class StoreTimes(private val parse: (String) -> Instant = { OffsetDateTime.parse(it).toInstant() }) {
    private val current = ThreadLocal<MutableMap<String, Instant>>()

    fun <T> scoped(decode: () -> T): T {
        val outer = current.get()
        current.set(HashMap())
        try {
            return decode()
        } finally {
            if (outer == null) current.remove() else current.set(outer)
        }
    }

    fun read(text: String): Instant {
        val times = current.get() ?: return parse(text)
        times[text]?.let { return it }
        val value = parse(text)
        if (times.size < 64) times[text] = value
        return value
    }
}

internal val storeTimes = StoreTimes()
internal fun instant(value: String): Instant = storeTimes.read(value)

@Serializable
internal data class StoreFormat(val pack: Int, val boxes: Int, @SerialName("format_id") val formatId: String) {
    init {
        require(pack in 1..9999 && boxes in 1..9999 && formatId.matches(PRODUCT_ID))
    }
}

// Filter choices group quantities across different products and have no identity of their own.
@Serializable
internal data class StoreSize(val pack: Int, val boxes: Int) {
    init {
        require(pack in 1..9999 && boxes in 1..9999)
    }
}

@Serializable
internal data class StoreShop(@SerialName("shop_id") val shopId: String, val merchant: String) {
    init {
        require(shopId.matches(PRODUCT_ID) && merchant.isNotBlank())
    }
}

@Serializable
internal data class StoreBrand(val key: String, val label: String) {
    init {
        require(key.matches(BRAND_KEY) && label.isNotBlank())
    }
}

@Serializable
internal data class StoreFilters(
    val brands: List<String>,
    val formats: List<StoreSize>,
    val shops: List<StoreShop>,
    @SerialName("brand_options") val brandOptions: List<StoreBrand> = emptyList(),
    val frequencies: List<String> = emptyList(),
    val types: List<String> = emptyList(),
    @SerialName("has_drops") val hasDrops: Boolean = false,
    val total: Int = 0
)

@Serializable
internal data class StorePage<T>(
    val items: List<T>,
    val count: Int,
    val total: Int,
    val limit: Int?,
    val offset: Int,
    @SerialName("next_offset") val nextOffset: Int?,
    @SerialName("product_id") val productId: String? = null,
    val sort: String? = null,
    val profile: String? = null,
    val evidence: String? = null,
    @SerialName("missing_ids") val missingIds: List<String>? = null
) {
    init {
        require(limit == null || limit in 1..100)
        require(offset in 0..1_000_000 && total >= 0)
        require(count == items.size && count == (total - offset).coerceIn(0, limit ?: total))
        require(nextOffset == (offset + count).takeIf { it < total })
    }
}

@Serializable
internal data class StoreDetail(val product: StoreProduct)

@Serializable
internal data class StoreProduct(
    val id: String,
    val name: String,
    val brand: String,
    val options: List<StoreOption>,
    @SerialName("variant_id") val variantId: String,
    @SerialName("model_id") val modelId: String,
    val replacement: String,
    val optics: String,
    @SerialName("brand_key") val brandKey: String? = null
) {
    val lensTypes get() = optics.split('+')

    init {
        require(id.matches(PRODUCT_ID) && variantId == id && modelId.matches(PRODUCT_ID))
        require(brandKey == null || brandKey.matches(BRAND_KEY))
        require(name.isNotBlank() && brand.isNotBlank() && options.isNotEmpty())
        require(replacement in listOf("daily", "biweekly", "monthly", "quarterly", "annual"))
        require(optics in listOf("spherical", "toric", "multifocal", "toric+multifocal"))
        require(options.all { it.best == null || it.best.variantId == id })
        require(options.distinctBy { it.formatId to it.boxes }.size == options.size)
    }

    // Detail keeps the historic shape. brand_key belongs to catalog pages only.
    fun withoutPrices() = copy(
        brandKey = null,
        options = options.map { it.copy(best = null, usualCents = null) }
    )
}

@Serializable
internal data class StoreOption(
    val pack: Int,
    val boxes: Int,
    val sellers: Int,
    @SerialName("delivered_sellers") val deliveredSellers: Int,
    @SerialName("format_id") val formatId: String,
    val aliases: List<String>,
    val best: StoreOffer? = null,
    @SerialName("usual_cents") val usualCents: Long? = null
) {
    init {
        require(pack in 1..9999 && boxes in 1..9999 && sellers > 0 && deliveredSellers in 0..sellers)
        require(formatId.matches(PRODUCT_ID) && aliases.all { it.matches(PRODUCT_ID) && it != formatId })
        require(aliases.distinct().size == aliases.size)
        require(usualCents == null || best != null && usualCents > 0)
        if (best != null) {
            require(best.pack == pack && best.boxes == boxes && best.formatId == formatId)
            require(deliveredSellers > 0 && best.comparable)
            if (best.availability == Availability.PRESUMED) require(usualCents == null)
        }
    }
}

@Serializable
internal enum class Availability {
    @SerialName("in_stock") IN_STOCK,
    @SerialName(STORE_PRESUMED) PRESUMED
}

@Serializable
internal enum class Freshness {
    @SerialName("green") GREEN,
    @SerialName("yellow") YELLOW
}

@Serializable
internal data class StoreOffer(
    @SerialName("variant_id") val variantId: String,
    @SerialName("format_id") val formatId: String,
    @SerialName("shop_id") val shopId: String,
    val merchant: String,
    val url: String?,
    @SerialName("allowed_domains") val allowedDomains: List<String>,
    val pack: Int,
    val boxes: Int,
    val lenses: Int,
    @SerialName("amount_cents") val amountCents: Long,
    @SerialName("shipping_cents") val shippingCents: Long?,
    @SerialName("total_cents") val totalCents: Long?,
    val availability: Availability,
    @SerialName("observed_at") val observedAt: String,
    @SerialName("verified_at") val verifiedAt: String,
    val freshness: Freshness,
    @SerialName("green_until") val greenUntil: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("valid_until") val validUntil: String,
    val promotion: String?,
    @SerialName("promotion_until") val promotionUntil: String?,
    val notice: String,
    @SerialName("price_history") private val historyData: JsonElement? = null
) {
    fun priceHistory(asOf: String) = readPriceHistory(historyData, asOf)
    private fun perLens(cents: Long) = cents.toBigDecimal().movePointLeft(2)
        .divide(lenses.toBigDecimal(), 4, RoundingMode.HALF_UP)
    val unitEur get() = perLens(amountCents)
    val deliveredUnitEur get() = totalCents?.let(::perLens)
    val comparable get() = freshness == Freshness.GREEN && totalCents != null

    // Never let transport, tariff or promotional validity extend the commercial deadline.
    val deadline: Instant
        get() = listOfNotNull(
            instant(validUntil), instant(expiresAt), promotionUntil?.let(::instant),
            instant(greenUntil).takeIf { freshness == Freshness.GREEN }
        ).min()

    init {
        require(variantId.matches(PRODUCT_ID) && formatId.matches(PRODUCT_ID) && shopId.matches(PRODUCT_ID))
        require(merchant.isNotBlank() && notice.isNotBlank())
        require(pack in 1..9999 && boxes in 1..9999 && lenses.toLong() == pack.toLong() * boxes)
        require(amountCents > 0)
        if (shippingCents == null) {
            require(totalCents == null)
        } else {
            require(shippingCents >= 0 && totalCents != null && totalCents >= amountCents)
            require(totalCents - amountCents == shippingCents)
        }
        require(promotion in listOf(null, "automatic", "temporary", "three_plus_one"))
        require(promotion != "three_plus_one" || boxes == 4)
        instant(observedAt)
        val verified = instant(verifiedAt)
        val green = instant(greenUntil)
        val expires = instant(expiresAt)
        require(verified < green && green <= expires && verified < deadline)
        if (availability == Availability.PRESUMED) {
            require(boxes == 1 && url == null && allowedDomains.isEmpty() && historyData == null)
            require(promotion == null && promotionUntil == null)
            val cutoff = verified.plusSeconds(24 * 3600)
            require(freshness == Freshness.GREEN && expires <= cutoff && instant(validUntil) <= cutoff)
        } else {
            require(expires <= verified.plusSeconds(72 * 3600).plusNanos(1000))
        }
    }
}

@Serializable
internal data class StoreDeal(
    @SerialName("product_id") val productId: String,
    val name: String,
    val brand: String,
    val offer: StoreOffer,
    val operators: Int,
    @SerialName("gap_cents") val gapCents: Long,
    @SerialName("median_cents") val medianCents: Long,
    @SerialName("median_delta_percent") val medianDeltaPercent: Double,
    @SerialName("history_confirmed") val historyConfirmed: Boolean,
    val history: StoreHistory?
) {
    init {
        require(productId == offer.variantId && offer.comparable)
        require(operators >= 3 && gapCents > 0 && historyConfirmed == (history?.material == true))
        if (offer.availability == Availability.PRESUMED) require(history == null)
    }
}

@Serializable
internal data class StoreHistory(
    @SerialName("median_cents") val medianCents: Long,
    @SerialName("below_percent") val belowPercent: Double,
    val material: Boolean
)

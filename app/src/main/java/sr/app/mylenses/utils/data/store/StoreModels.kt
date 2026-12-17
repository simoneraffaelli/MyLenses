package sr.app.mylenses.utils.data.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

internal val PRODUCT_ID = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")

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
    val currency: String?,
    @SerialName("as_of") val asOf: String?,
    val revision: String?,
    @SerialName("valid_until") val validUntil: String?,
    val mode: String,
    val publishable: Boolean,
    val status: MarketStatus
) {
    val expiresAt: Instant? get() = validUntil?.let { OffsetDateTime.parse(it).toInstant() }
}

@Serializable
internal data class StoreFormat(val pack: Int, val boxes: Int) {
    init {
        require(pack in 1..9999 && boxes in 1..9999)
    }
}

@Serializable
internal data class StoreShop(@SerialName("shop_id") val shopId: String, val merchant: String)

@Serializable
internal data class StoreFilters(
    val brands: List<String>,
    val formats: List<StoreFormat>,
    val shops: List<StoreShop>
)

@Serializable
internal data class StorePage<T>(
    val items: List<T>,
    val count: Int,
    val total: Int,
    val limit: Int,
    val offset: Int,
    @SerialName("next_offset") val nextOffset: Int?,
    @SerialName("product_id") val productId: String? = null,
    val sort: String? = null,
    val profile: String? = null,
    val evidence: String? = null
) {
    init {
        // The mobile client always sends limit, including for offers.
        require(limit in 1..100 && offset in 0..1_000_000 && total >= 0)
        require(count == items.size && count == (total - offset).coerceIn(0, limit))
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
    val line: String? = null,
    val replacement: String? = null,
    @SerialName("lens_types") val lensTypes: List<String> = emptyList()
) {
    init {
        require(id.matches(PRODUCT_ID) && options.isNotEmpty())
    }
}

@Serializable
internal data class StoreOption(
    val pack: Int,
    val boxes: Int,
    val sellers: Int,
    @SerialName("delivered_sellers") val deliveredSellers: Int,
    val best: StoreOffer? = null,
    // Historical price of this seller's exact format, excluding delivery.
    @SerialName("usual_cents") val usualCents: Long? = null
) {
    init {
        require(pack in 1..9999 && boxes in 1..9999 && sellers > 0 && deliveredSellers in 0..sellers)
        if (best != null) {
            require(best.pack == pack && best.boxes == boxes && best.totalCents != null)
            require(best.availability == Availability.IN_STOCK)
        }
    }
}

@Serializable
internal enum class Availability {
    @SerialName("in_stock") IN_STOCK,
    @SerialName("unconfirmed") UNCONFIRMED
}

@Serializable
internal data class StoreOffer(
    @SerialName("shop_id") val shopId: String,
    val merchant: String,
    val url: String,
    val pack: Int,
    val boxes: Int,
    val lenses: Int,
    @SerialName("amount_cents") val amountCents: Long,
    @SerialName("shipping_cents") val shippingCents: Long?,
    @SerialName("total_cents") val totalCents: Long?,
    @SerialName("unit_eur") private val unit: String,
    @SerialName("delivered_unit_eur") private val deliveredUnit: String?,
    val availability: Availability,
    @SerialName("observed_at") val observedAt: String,
    val promotion: String?,
    @SerialName("quantity_saving_cents") val quantitySavingCents: Long?,
    @SerialName("price_history") private val historyData: JsonElement? = null
) {
    val priceHistory get() = readPriceHistory(historyData, observedAt)
    val unitEur get() = unit.toBigDecimal()
    val deliveredUnitEur get() = deliveredUnit?.toBigDecimal()

    init {
        val link = URI.create(url)
        require(link.scheme == "https" && link.host != null && link.userInfo == null)
        require(pack in 1..9999 && boxes in 1..9999 && lenses.toLong() == pack.toLong() * boxes)
        require(amountCents > 0 && unit.matches(UNIT))
        if (shippingCents == null) {
            require(totalCents == null && deliveredUnit == null)
        } else {
            require(shippingCents >= 0 && totalCents != null && totalCents >= amountCents)
            require(totalCents - amountCents == shippingCents && deliveredUnit?.matches(UNIT) == true)
        }
        // Manual checks only have a date. Don't invent a time for them.
        if (observedAt.length == 10) LocalDate.parse(observedAt) else OffsetDateTime.parse(observedAt)
    }

    companion object {
        private val UNIT = Regex("""[0-9]+\.[0-9]{4}""")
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
        require(productId.matches(PRODUCT_ID))
        require(operators >= 3 && gapCents > 0 && offer.totalCents != null)
        require(offer.availability == Availability.IN_STOCK && historyConfirmed == (history?.material == true))
    }
}

@Serializable
internal data class StoreHistory(
    @SerialName("median_cents") val medianCents: Long,
    @SerialName("below_percent") val belowPercent: Double,
    val material: Boolean
)

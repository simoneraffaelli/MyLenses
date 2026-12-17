package sr.app.mylenses.ui.shop

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreMarket
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset

// Synthetic products and sellers only. No Firebase, network, real links or fallback in release.
internal object AppShopSource : ShopSource {
    override val mode = "offline"
    private val catalog = listOf(
        StoreProduct("aria", "Aria Daily", "Luma",
            listOf(option(30, 1640, 1940), option(30, 3090, boxes = 2), option(90, 4290, 4890)),
            "Aria", "daily", listOf("spherical")),
        StoreProduct("vela", "Vela Toric", "Luma", listOf(option(30, 2690), option(90, 6980)),
            "Vela", "daily", listOf("toric")),
        StoreProduct("onda", "Onda Monthly", "Aqua", listOf(option(3, 1450), option(6, 2340, 2790)),
            "Onda", "monthly", listOf("spherical")),
        StoreProduct("aria-multifocal", "Aria Multifocal", "Luma", listOf(option(30, 3180), option(90, 8350)),
            "Aria", "daily", listOf("multifocal")),
        StoreProduct("riva", "Riva Plus", "Nerea", listOf(option(6, 1890, 2190, delivery = 290)),
            "Riva", "biweekly", listOf("spherical")),
        StoreProduct("onda-toric", "Onda Toric", "Aqua", listOf(option(3, 1950), option(6, 3290)),
            "Onda", "monthly", listOf("toric")),
        StoreProduct("luce", "Luce Multifocal", "Nerea", listOf(option(3, 2490), option(6, 4190)),
            "Luce", "monthly", listOf("multifocal")),
        StoreProduct("luce-toric", "Luce Toric Multifocal", "Nerea", listOf(option(3, 3390), option(6, 5980)),
            "Luce", "monthly", listOf("toric", "multifocal")),
        StoreProduct("brezza", "Brezza", "Nerea", listOf(option(2, 1290, delivery = 190)),
            null, "other", listOf("spherical"))
    )

    override suspend fun markets() = StoreResult.Loaded(
        StoreMarkets(listOf(StoreMarket(SHOP_MARKET, "EUR", MarketStatus.READY)), false),
        null, null, restarted = false, revalidated = false
    )

    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = page(request, catalog)

    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
        val product = catalog.single { it.id == request.key.productId }
        val option = product.options.single {
            it.pack.toString() == request.key.params["pack"] && it.boxes.toString() == request.key.params["boxes"]
        }
        val best = requireNotNull(option.best)
        return page(request, listOf(
            best,
            quote("Corallo", best.pack, best.boxes, best.amountCents + 180, 300).demoDays(0, 0, 0),
            quote("Laguna", best.pack, best.boxes, best.amountCents + 650, 200).demoDays(0)
        ))
    }

    private fun StoreOffer.demoDays(vararg offsets: Int?): StoreOffer {
        val lastDay = Instant.parse(observedAt).atOffset(ZoneOffset.UTC).toLocalDate()
        return copy(historyData = buildJsonArray {
            offsets.forEachIndexed { index, offset ->
                if (offset != null) add(buildJsonObject {
                    put("date", lastDay.minusDays((offsets.lastIndex - index).toLong()).toString())
                    put("amount_cents", amountCents + offset)
                })
            }
        })
    }

    private fun <T> page(request: StoreRequest<StorePage<T>>, rows: List<T>): StoreResult<StorePage<T>> {
        val now = Instant.now()
        val context = StoreContext(SHOP_MARKET, "EUR", now.toString(), "a".repeat(64),
            now.plusSeconds(3600).toString(), "offline", false, MarketStatus.READY)
        val params = request.key.params
        val limit = params.getValue("limit").toInt()
        val offset = params["offset"]?.toInt() ?: 0
        val items = rows.drop(offset).take(limit)
        val next = (offset + items.size).takeIf { it < rows.size }
        val page = StorePage(items, items.size, rows.size, limit, offset, next, request.key.productId, params["sort"])
        return StoreResult.Loaded(page, context, next?.let { request.next(it, requireNotNull(context.revision)) },
            restarted = false, revalidated = false)
    }

    private fun option(pack: Int, amount: Long, usual: Long? = null, delivery: Long = 0, boxes: Int = 1): StoreOption {
        val delta = usual?.let { (it - amount).toInt() } ?: 0
        val best = quote("Iris", pack, boxes, amount, delivery)
            .demoDays(delta + 30, delta, delta, delta + 60, null, delta, delta, delta - 40, delta, 0)
        return StoreOption(pack, boxes, 3, 3, best, usual)
    }

    private fun quote(shop: String, pack: Int, boxes: Int, amount: Long, delivery: Long): StoreOffer {
        val lenses = pack * boxes
        fun perLens(value: Long) = value.toBigDecimal().movePointLeft(2)
            .divide(lenses.toBigDecimal(), 4, RoundingMode.HALF_UP).toPlainString()

        return StoreOffer(shop.lowercase(), shop, "https://example.invalid/", pack, boxes, lenses,
            amount, delivery, amount + delivery, perLens(amount), perLens(amount + delivery),
            Availability.IN_STOCK, Instant.now().minusSeconds(1200).toString(), null, null)
    }
}

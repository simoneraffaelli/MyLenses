package sr.app.mylenses.ui.shop

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreDeal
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
        product("aria", "Aria Daily", "Luma", 30 to 1640L, 90 to 4290L),
        product("onda", "Onda Monthly", "Aqua", 6 to 2340L),
        product("vela", "Vela Toric", "Luma", 30 to 2690L)
    )

    override suspend fun markets() = StoreResult.Loaded(
        StoreMarkets(listOf(StoreMarket(SHOP_MARKET, "EUR", MarketStatus.READY)), false),
        null, null, restarted = false, revalidated = false
    )

    override suspend fun deals(request: StoreRequest<StorePage<StoreDeal>>) = page(request, catalog.map {
        val best = requireNotNull(it.options.first().best)
        val median = best.amountCents + 480
        StoreDeal(it.id, it.name, it.brand, best, 3, 480, median, 48_000.0 / median, false, null)
    })

    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = page(request, catalog)

    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
        val product = catalog.single { it.id == request.key.productId }
        val option = product.options.single { it.pack.toString() == request.key.params["pack"] }
        val best = requireNotNull(option.best)
        return page(request, listOf(
            best.demoDays(280, 180, 180, 240, null, 130, 130, 80, 110, 0),
            quote("Corallo", best.pack, best.amountCents + 180, 300).demoDays(0, 0, 0),
            quote("Laguna", best.pack, best.amountCents + 650, 200).demoDays(0)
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
        val page = StorePage(rows, rows.size, rows.size, request.key.params.getValue("limit").toInt(), 0, null)
        return StoreResult.Loaded(page, context, null, restarted = false, revalidated = false)
    }

    private fun product(id: String, name: String, brand: String, vararg formats: Pair<Int, Long>) =
        StoreProduct(id, name, brand, formats.map { (pack, amount) ->
            StoreOption(pack, 1, 3, 3, quote("Iris", pack, amount, 0))
        })

    private fun quote(shop: String, pack: Int, amount: Long, delivery: Long): StoreOffer {
        fun perLens(value: Long) = value.toBigDecimal().movePointLeft(2)
            .divide(pack.toBigDecimal(), 4, RoundingMode.HALF_UP).toPlainString()

        return StoreOffer(shop.lowercase(), shop, "https://example.invalid/", pack, 1, pack,
            amount, delivery, amount + delivery, perLens(amount), perLens(amount + delivery),
            Availability.IN_STOCK, Instant.now().minusSeconds(1200).toString(), null, null)
    }
}

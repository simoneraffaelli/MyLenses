package sr.app.mylenses.ui.shop

import kotlinx.coroutines.CompletableDeferred
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.Freshness
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreBrand
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreMarket
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.time.Instant
import java.util.UUID

/** Deterministic local responses for the instrumented journey. No repository, network or disk. */
internal class PagingFixture : ShopSource {
    override val mode = "catalog"
    val now: Instant = Instant.parse("2026-12-22T10:00:00Z")
    val brands = listOf(StoreBrand("cw5Dm_m0QxSfS9FO4t_6Uw", "Campione"), StoreBrand("yv7K_loQRbugxxRhq0w5kw", "Test"))
    var revision = "a".repeat(64)
    var firstAvailability = Availability.IN_STOCK
    var discount = 0L
    var revoke = false
    var interrupted = false
    var pending: CompletableDeferred<Unit>? = null
    var reads = 0
    var batches = 0
    var searches = 0
    var blocked = false

    private val context get() = StoreContext(
        SHOP_MARKET, "EUR", now.toString(), revision, now.plusSeconds(600).toString(), mode, true, MarketStatus.READY
    )

    private fun id(number: Int) = UUID(1, number.toLong()).toString()

    private fun row(index: Int): StoreProduct {
        val brand = brands[if (index < 250) 0 else 1]
        val product = id(index)
        val amount = 2000L + index - discount
        val expiry = now.plusSeconds(3600).toString()
        val offer = StoreOffer(
            product, id(1000 + index), id(3000), "Banco", null, emptyList(), 30, 1, 30,
            amount, 0, amount, if (index == 0) firstAvailability else Availability.IN_STOCK,
            now.toString(), now.toString(), Freshness.GREEN,
            expiry, expiry, expiry, null, null, "Verifica sul sito del venditore."
        )
        val option = StoreOption(30, 1, 1, 1, offer.formatId, emptyList(), offer)
        return StoreProduct(
            product, "Serie " + index.toString().padStart(5, '0'), brand.label, listOf(option),
            product, id(2000 + index), "monthly", "toric+multifocal", brand.key
        )
    }

    private fun selected(params: Map<String, String>): List<Int> {
        val chosen = params["brands"]?.split(",")
        val text = params["q"].orEmpty()
        return (0 until 500).filter { index ->
            val brand = brands[if (index < 250) 0 else 1]
            (chosen == null || brand.key in chosen) &&
                ("Serie " + index.toString().padStart(5, '0')).contains(text, ignoreCase = true)
        }
    }

    private fun <T> reply(data: T) = StoreResult.Loaded(data, context, null, 30_000)

    override suspend fun markets(revision: String?): StoreResult<StoreMarkets> {
        if (interrupted) return StoreResult.Failure(StoreError.NETWORK)
        if (revoke) return StoreResult.Failure(StoreError.UNAUTHORIZED)
        return reply(StoreMarkets(listOf(StoreMarket(SHOP_MARKET, "EUR", MarketStatus.READY)), true))
    }

    override suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> = reply(
        StoreFilters(
            brands.map { it.label }, emptyList(), emptyList(), brands, listOf("monthly"),
            listOf("toric", "multifocal"), false, selected(request.key.params).size
        )
    )

    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
        reads++
        val params = request.key.params
        val ids = params["ids"]?.split(",")
        if (ids != null) {
            batches++
            val rows = ids.mapNotNull { wanted -> (0 until 500).firstOrNull { id(it) == wanted }?.let(::row) }
            return reply(StorePage(rows, rows.size, rows.size, 25, 0, null,
                missingIds = ids.filterNot { target -> rows.any { it.id == target } }))
        }
        if ("q" in params) searches++
        val order = selected(params)
        val anchor = order.indexOfFirst { id(it) == params["anchor"] }
        val offset = if (anchor >= 0) anchor / 25 * 25 else params["offset"]?.toInt() ?: 0
        pending?.let {
            blocked = true
            it.await()
        }
        if (revoke) return StoreResult.Failure(StoreError.UNAUTHORIZED)
        if (interrupted) return StoreResult.Failure(StoreError.NETWORK)
        val items = order.drop(offset).take(25).map(::row)
        val next = (offset + items.size).takeIf { it < order.size }
        val result = StorePage(items, items.size, order.size, 25, offset, next)
        return StoreResult.Loaded(result, context, next?.let { request.next(it, revision) }, 30_000)
    }

    override suspend fun detail(request: StoreRequest<StoreDetail>) =
        reply(StoreDetail(row((0 until 500).first { id(it) == request.key.productId }).withoutPrices()))

    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
        val product = row((0 until 500).first { id(it) == request.key.productId })
        val offer = checkNotNull(product.options.single().best)
        return reply(StorePage(listOf(offer), 1, 1, 100, 0, null, product.id, "total"))
    }
}

package sr.app.mylenses.ui.shop

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.Freshness
import sr.app.mylenses.utils.data.store.MAX_STORE_TTL_MS
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreBrand
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreSearch
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreMarket
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

// Offline examples only. Rebuild the synthetic revision on expiry, keeping the identities stable.
internal object AppShopSource : ShopSource {
    override val mode = "offline"
    private val catalog = listOf(
        Lens("aria", "Aria Daily", "Luma", "daily", "spherical",
            listOf(Pack(30, 1640, 1940), Pack(30, 3090, boxes = 2), Pack(90, 4290, 4890))),
        Lens("vela", "Vela Toric", "Luma", "daily", "toric", listOf(Pack(30, 2690), Pack(90, 6980))),
        Lens("onda", "Onda Monthly", "Aqua", "monthly", "spherical",
            listOf(Pack(3, 1450), Pack(6, 2340, 2790))),
        Lens("aria-multifocal", "Aria Multifocal", "Luma", "daily", "multifocal",
            listOf(Pack(30, 3180), Pack(90, 8350))),
        Lens("riva", "Riva Plus", "Nerea", "biweekly", "spherical", listOf(Pack(6, 1890, 2190, delivery = 290))),
        Lens("onda-toric", "Onda Toric", "Aqua", "monthly", "toric", listOf(Pack(3, 1950), Pack(6, 3290))),
        Lens("luce", "Luce Multifocal", "Nerea", "monthly", "multifocal", listOf(Pack(3, 2490), Pack(6, 4190))),
        Lens("luce-toric", "Luce Toric Multifocal", "Nerea", "monthly", "toric+multifocal",
            listOf(Pack(3, 3390), Pack(6, 5980))),
        Lens("brezza", "Brezza", "Nerea", "annual", "spherical", listOf(Pack(2, 1290, delivery = 190)))
    )

    private data class Lens(
        val key: String, val name: String, val brand: String, val replacement: String,
        val optics: String, val packs: List<Pack>
    )

    private data class Pack(val size: Int, val amount: Long, val usual: Long? = null, val delivery: Long = 0, val boxes: Int = 1)

    private fun id(key: String) = UUID.nameUUIDFromBytes(key.toByteArray()).toString()
    private var now = Instant.now()
    private fun context() = StoreContext(SHOP_MARKET, "EUR", now.toString(),
        id("first/$now").replace("-", "") + id("last/$now").replace("-", ""),
        now.plusSeconds(3600).toString(), mode, false, MarketStatus.READY)

    override suspend fun markets(revision: String?): StoreResult<StoreMarkets> {
        val time = Instant.now()
        if (time >= now.plusSeconds(3600) || time < now) now = time
        return StoreResult.Loaded(StoreMarkets(listOf(StoreMarket(SHOP_MARKET, "EUR", MarketStatus.READY)), false),
            context(), null, MAX_STORE_TTL_MS)
    }

    private fun Lens.product(): StoreProduct {
        val options = packs.map { pack ->
            val best = quote(this, pack, "Iris")
            StoreOption(pack.size, pack.boxes, 3, 2, best.formatId, emptyList(), best, pack.usual)
        }
        return StoreProduct(id(key), name, brand, options, id(key), id("model/$key"), replacement, optics,
            brandKey = id("brand/$brand").replace("-", "").take(21) + "A")
    }

    private val rows get() = catalog.map { it.product() }.sortedWith(compareBy({ it.brand }, { it.name }))

    private fun selected(params: Map<String, String>): List<StoreProduct> {
        fun keys(name: String) = params[name]?.split(",")?.toSet().orEmpty()
        val criteria = CatalogSelection(keys("brands"), keys("frequencies"), keys("types"), "drops" in params)
        val terms = StoreSearch.terms(params["q"].orEmpty())
        return rows.filter { item ->
            val brand = StoreSearch.terms(item.brand).joinToString("")
            val name = StoreSearch.terms(item.name).joinToString("")
            criteria.matches(item) && terms.all { it in brand || it in name }
        }
    }

    override suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> {
        val options = rows.map { StoreBrand(checkNotNull(it.brandKey), it.brand) }.distinct()
        val filters = StoreFilters(
            options.map { it.label }, emptyList(), emptyList(), options,
            rows.map { it.periodFilter }.distinct(), rows.flatMap { it.lensTypes }.distinct(),
            rows.any { item -> item.options.any { it.discounted } }, selected(request.key.params).size
        )
        return StoreResult.Loaded(filters, context(), null, MAX_STORE_TTL_MS)
    }

    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
        val params = request.key.params
        val ids = params["ids"]?.split(",")
        if (ids != null) {
            val available = rows.associateBy { it.id }
            val items = ids.mapNotNull { available[it] }
            val batch = StorePage(items, items.size, items.size, PAGE_SIZE, 0, null,
                missingIds = ids.filterNot { it in available })
            return StoreResult.Loaded(batch, context(), null, MAX_STORE_TTL_MS)
        }
        return page(request, selected(params))
    }

    override suspend fun detail(request: StoreRequest<StoreDetail>): StoreResult<StoreDetail> {
        val product = catalog.single { id(it.key) == request.key.productId }.product().withoutPrices()
        return StoreResult.Loaded(StoreDetail(product), context(), null, MAX_STORE_TTL_MS)
    }

    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
        val lens = catalog.single { id(it.key) == request.key.productId }
        val pack = lens.packs.single {
            it.size.toString() == request.key.params["pack"] && it.boxes.toString() == request.key.params["boxes"]
        }
        val delta = pack.usual?.let { (it - pack.amount).toInt() } ?: 0
        return page(request, listOf(
            quote(lens, pack, "Iris").demoDays(delta + 30, delta, delta, delta + 60, null, delta, delta, delta - 40, delta, 0),
            quote(lens, pack.copy(amount = pack.amount + 180, delivery = 300), "Corallo").demoDays(0, 0, 0),
            quote(lens, pack.copy(amount = pack.amount + 650, delivery = 200), "Laguna", yellow = true).demoDays(0)
        ))
    }

    private fun StoreOffer.demoDays(vararg offsets: Int?): StoreOffer {
        val lastDay = Instant.parse(verifiedAt).atOffset(ZoneOffset.UTC).toLocalDate()
        return copy(historyData = buildJsonArray {
            offsets.forEachIndexed { index, offset ->
                if (offset != null) add(buildJsonObject {
                    put("date", lastDay.minusDays((offsets.lastIndex - index).toLong()).toString())
                    put("amount_cents", amountCents + offset)
                    put("minimum_cents", amountCents + offset - 30)
                })
            }
        })
    }

    private fun <T> page(request: StoreRequest<StorePage<T>>, rows: List<T>): StoreResult<StorePage<T>> {
        val context = context()
        val params = request.key.params
        val limit = params.getValue("limit").toInt()
        val offset = params["offset"]?.toInt() ?: 0
        val items = rows.drop(offset).take(limit)
        val next = (offset + items.size).takeIf { it < rows.size }
        val page = StorePage(items, items.size, rows.size, limit, offset, next, request.key.productId, params["sort"])
        return StoreResult.Loaded(page, context, next?.let { request.next(it, context.revision) }, MAX_STORE_TTL_MS)
    }

    private fun quote(lens: Lens, pack: Pack, shop: String, yellow: Boolean = false): StoreOffer {
        val checked = now.minusSeconds(if (yellow) 90_000 else 1200)
        val green = checked.plusSeconds(86_400).plusNanos(1000).toString()
        val red = checked.plusSeconds(172_800).plusNanos(1000).toString()
        return StoreOffer(id(lens.key), id("${lens.key}/${pack.size}"), id(shop), shop, null, emptyList(),
            pack.size, pack.boxes, pack.size * pack.boxes, pack.amount, pack.delivery, pack.amount + pack.delivery,
            Availability.IN_STOCK, checked.toString(), checked.toString(), if (yellow) Freshness.YELLOW else Freshness.GREEN,
            green, red, if (yellow) red else green, null, null, "Verifica la tua gradazione sul sito del venditore.")
    }
}

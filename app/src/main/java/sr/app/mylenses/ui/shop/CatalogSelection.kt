package sr.app.mylenses.ui.shop

import kotlinx.serialization.Serializable
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct
import java.math.BigDecimal

@Serializable
internal data class CatalogSelection(
    val brands: Set<String> = emptySet(),
    val periods: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val drops: Boolean = false
) {
    val active get() = brands.isNotEmpty() || periods.isNotEmpty() || types.isNotEmpty() || drops

    fun matches(product: StoreProduct): Boolean =
        (brands.isEmpty() || product.brand in brands) &&
            (periods.isEmpty() || product.periodFilter in periods) &&
            product.lensTypes.containsAll(types) &&
            (!drops || product.options.any { it.discounted })

    // A selected chip must always be removable, including after a catalog refresh.
    fun restrictTo(products: List<StoreProduct>) = copy(
        brands = brands.intersect(products.map { it.brand }.toSet()),
        periods = periods.intersect(products.map { it.periodFilter }.toSet()),
        types = types.intersect(products.flatMap { it.lensTypes }.toSet())
    )
}

internal val StoreOption.discounted: Boolean
    get() = best != null && usualCents != null && usualCents > best.amountCents

internal val StoreOption.format get() = StoreFormat(pack, boxes, formatId)

internal val StoreProduct.periodFilter get() = when (replacement) {
    "quarterly", "annual" -> "other"
    else -> replacement
}

internal fun StoreProduct.select(option: StoreOption) = Comparison(id, name, option.format)

internal fun StoreProduct.startingOption(drops: Boolean): StoreOption =
    options.filter { !drops || it.discounted }
        .minByOrNull { it.best?.totalCents ?: Long.MAX_VALUE } ?: options.first()

// Compare the exact ratios. Unknown totals follow known prices and can still be inspected.
internal fun compareUnitCost(left: StoreOption, right: StoreOption): Int {
    val a = left.best
    val b = right.best
    return when {
        a == null -> if (b == null) 0 else 1
        b == null -> -1
        else -> a.crossProduct(b).compareTo(b.crossProduct(a))
    }
}

internal val byDeliveredUnit = Comparator(::compareUnitCost)
    .thenBy { it.best?.totalCents }.thenBy { it.pack }.thenBy { it.boxes }

private fun StoreOffer.crossProduct(other: StoreOffer) =
    BigDecimal.valueOf(requireNotNull(totalCents)) * other.lenses.toBigDecimal()

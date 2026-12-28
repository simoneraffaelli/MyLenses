package sr.app.mylenses.ui.shop

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct

class FavoriteFormatsTest {
    private val variant = "fadc8305-d8bf-4807-acea-04eab67cd894"
    private val old = "ed529d9b-3aa5-43ac-94c0-daa03421227c"
    private val new = "e9de189d-f974-4c15-8b48-2faa565d14e5"
    private val third = "764513dd-29ac-483d-920a-1b778ee85dd8"
    private val saved = FavoriteFormat(variant, "Aria Daily", "Luma", StoreFormat(30, 2, old))
    private val option = StoreOption(30, 2, 1, 0, old, emptyList())
    private val current = StoreProduct(variant, "Aria Daily Plus", "Luma", listOf(option),
        variant, "477d61cc-4d8a-4800-aa7c-79d8b5a5ff51", "daily", "spherical")

    @Test
    fun aWindowMissNeverChangesLocalStocksAndAVisibleBatchCanResolveTheExactUuid() {
        val data = FavoriteList(listOf(saved), saved)
        val window = ShopState(products = listOf(current.copy(id = third, variantId = third)))
        assertNull(window.product(saved.id))
        assertEquals(emptySet<String>(), window.missingIds)
        val other = option.copy(formatId = new)
        val found = window.copy(targeted = listOf(current.copy(options = listOf(other, option))))
        assertEquals(option, saved.match(checkNotNull(found.product(saved.id))))
        val retired = found.copy(targeted = listOf(current.copy(options = listOf(other))))
        assertNull(saved.match(checkNotNull(retired.product(saved.id))))
        val absent = window.copy(missingIds = setOf(saved.id))
        assertEquals(setOf(saved.id), absent.missingIds)
        assertEquals(saved, data.lowStock(2))
        assertEquals(saved, data.linked)
    }

    @Test
    fun onlyTheSameVariantFormatAndBoxCountCanOpenAComparison() {
        assertEquals(Comparison(variant, current.name, saved.format), saved.resolve(listOf(current)))
        assertNull(saved.resolve(emptyList()))
        assertNull(saved.resolve(listOf(current, current)))
        assertNull(saved.resolve(listOf(current.copy(id = third, variantId = third))))
        for (different in listOf(option.copy(formatId = new), option.copy(pack = 60, boxes = 1), option.copy(boxes = 1))) {
            assertNull(saved.resolve(listOf(current.copy(options = listOf(different)))))
        }
    }

    @Test
    fun aSingleRedirectUsesTheCurrentFormatWithoutRewritingTheBookmarkOrLink() {
        val merged = option.copy(formatId = new, aliases = listOf(old))
        val product = current.copy(options = listOf(merged, merged.copy(boxes = 1)))
        val data = FavoriteList(listOf(saved), saved)
        assertEquals(product.select(merged), saved.resolve(listOf(product)))
        assertEquals(listOf(saved), data.matching(product, merged.format))
        assertEquals(saved, data.lowStock(1))
        assertEquals(current.select(option), saved.resolve(listOf(current)))
        assertNull(saved.resolve(listOf(product.copy(id = third, variantId = third))))
        for (different in listOf(merged.copy(pack = 60), merged.copy(boxes = 1))) {
            assertNull(saved.resolve(listOf(current.copy(options = listOf(different)))))
        }
    }

    @Test
    fun twoFormatsOfTheSameSizeStillResolveIndependently() {
        val other = option.copy(formatId = new)
        val product = current.copy(options = listOf(other, option))
        val second = saved.copy(format = other.format)
        val data = FavoriteList(listOf(saved, second), linked = second)
        assertEquals(product.select(option), saved.resolve(listOf(product)))
        assertEquals(product.select(other), second.resolve(listOf(product)))
        assertEquals(listOf(saved), data.matching(product, option.format))
        assertEquals(listOf(second), data.matching(product, other.format))
        assertEquals(second, data.lowStock(2))
    }

    @Test
    fun competingDestinationsCannotSubstituteTheSavedFormat() {
        val redirect = option.copy(formatId = new, aliases = listOf(old))
        val ambiguous = listOf(redirect, redirect.copy(formatId = third))
        assertNull(saved.resolve(listOf(current.copy(options = ambiguous))))
        assertNull(saved.resolve(listOf(current.copy(options = listOf(option, redirect)))))
    }

    @Test
    fun identityExcludesTheLabelAndContainsTheExactVariantPackAndQuantity() {
        assertThrows(IllegalArgumentException::class.java) { saved.copy(id = "aria") }
        val renamed = saved.copy(name = "New name")
        assertEquals(saved.key, renamed.key)
        assertNotEquals(saved.key, saved.copy(id = third).key)
        assertNotEquals(saved.key, saved.copy(format = StoreFormat(30, 2, new)).key)
        assertNotEquals(saved.key, saved.copy(format = StoreFormat(60, 2, old)).key)
        assertNotEquals(saved.key, saved.copy(format = StoreFormat(30, 1, old)).key)
        val fields = Json.parseToJsonElement(Json.encodeToString(saved)).jsonObject
        assertEquals(setOf("variant_id", "name", "brand", "format"), fields.keys)
        assertEquals(setOf("pack", "boxes", "format_id"), fields.getValue("format").jsonObject.keys)
    }

    @Test
    fun searchIsLocalAndTheLinkedFavoriteComesFirst() {
        val other = saved.copy(format = StoreFormat(90, 1, new))
        val data = FavoriteList(listOf(other, saved), linked = saved)
        assertEquals(listOf(saved, other), data.filter("  DAILY   luma "))
        assertEquals(emptyList<FavoriteFormat>(), data.filter("toric"))
    }

    @Test
    fun hintRequiresExplicitLinkAndAtMostTwoIndividualLenses() {
        val data = FavoriteList(listOf(saved))
        assertNull(data.lowStock(0))
        val linked = data.copy(linked = saved)
        for (n in listOf(null, -1, 3, 10)) assertNull(linked.lowStock(n))
        for (n in 0..2) assertEquals(saved, linked.lowStock(n))
    }
}

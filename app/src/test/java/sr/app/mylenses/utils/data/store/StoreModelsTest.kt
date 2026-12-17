package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreModelsTest {
    private val product = Json.parseToJsonElement(
        checkNotNull(javaClass.getResourceAsStream("/store/mobile.json")).bufferedReader().use { it.readText() }
    ).jsonObject.getValue("products").jsonObject.getValue("items").jsonArray.single().jsonObject

    @Test
    fun existingProductsHaveNoInventedClassificationOrDiscount() {
        val original = Json.decodeFromJsonElement<StoreProduct>(product)
        assertNull(original.line)
        assertNull(original.replacement)
        assertTrue(original.lensTypes.isEmpty())
        assertTrue(original.options.all { it.usualCents == null })
    }

    @Test
    fun combinedTypesAndUsualPriceAreScopedToTheRightProductAndFormat() {
        val options = product.getValue("options").jsonArray.toMutableList()
        val last = options.last().jsonObject
        options[options.lastIndex] = JsonObject(last + ("usual_cents" to JsonPrimitive(5500)))
        val body = JsonObject(product + mapOf(
            "line" to JsonPrimitive("Dailies"),
            "replacement" to JsonPrimitive("daily"),
            "lens_types" to JsonArray(listOf(JsonPrimitive("toric"), JsonPrimitive("multifocal"))),
            "options" to JsonArray(options)
        ))
        val item = Json.decodeFromJsonElement<StoreProduct>(body)
        assertEquals("Dailies", item.line)
        assertEquals("daily", item.replacement)
        assertEquals(listOf("toric", "multifocal"), item.lensTypes)
        assertNull(item.options.first().usualCents)
        val option = item.options.single { it.pack == 90 }
        assertEquals(5500L, option.usualCents)
        assertEquals(5300L, option.best?.amountCents)
        assertEquals(5700L, option.best?.totalCents)
    }
}

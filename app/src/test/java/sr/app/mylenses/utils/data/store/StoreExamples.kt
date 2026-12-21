package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.util.UUID

// Byte-for-byte examples from the approved CP12 OpenAPI 0.10.0 backend.
internal object StoreExamples {
    val now: Instant = Instant.parse("2026-12-18T08:01:00Z")
    val data = Json.parseToJsonElement(
        checkNotNull(javaClass.getResourceAsStream("/store/store-v3.examples.json")).bufferedReader().use { it.readText() }
    ).jsonObject

    fun body(name: String) = data.getValue(name).toString()
    private val json = Json { ignoreUnknownKeys = true }
    val context = json.decodeFromJsonElement<StoreContext>(data.getValue("first"))
    val first = data.getValue("first").jsonObject.getValue("items").jsonArray.single()
    val alba = Json.decodeFromJsonElement<StoreProduct>(first)
    val small = alba.options.single()
    val format = StoreFormat(small.pack, small.boxes, small.formatId)
    val best = checkNotNull(small.best)
    fun id(key: String) = UUID.nameUUIDFromBytes(key.toByteArray()).toString()
    fun option(pack: Int, amount: Long, delivery: Long = 0): StoreOption {
        val formatId = id("format/$pack")
        return small.copy(pack = pack, formatId = formatId, best = best.copy(
            pack = pack, lenses = pack, formatId = formatId, amountCents = amount,
            shippingCents = delivery, totalCents = amount + delivery
        ))
    }
}

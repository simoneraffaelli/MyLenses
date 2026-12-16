package sr.app.mylenses.utils.data.curiosities

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.Strictness

internal data class Curiosity(val id: String, val text: String)

internal data class BilingualFact(val id: String, val it: String, val en: String)

internal data class Publication(val revision: Long, val items: List<BilingualFact>) {
    val etag get() = "\"cur-$revision\""
}

internal const val MAX_BYTES = 256 * 1024
private val factId = Regex("cur-[1-9][0-9]{0,8}")
private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()

private fun JsonObject.text(name: String): String {
    val value = get(name)
    require(value.isJsonPrimitive && value.asJsonPrimitive.isString)
    return value.asString.also { require(it.isNotBlank() && it.length <= 320 && it.none(Char::isISOControl)) }
}

// An empty list is authoritative only if an editor explicitly withdrew the last item.
internal fun decodePublication(raw: String): Publication? = try {
    require(raw.toByteArray().size <= MAX_BYTES)
    val data = requireNotNull(gson.fromJson(raw, JsonObject::class.java))
    require(data.keySet() == setOf("schema", "revision", "enabled", "items"))
    require(data["schema"].toString() == "1")
    val revision = requireNotNull(data["revision"].toString().toLongOrNull())
    require(revision > 0 && data["items"].isJsonArray)
    val items = data["items"].asJsonArray
    require(items.size() <= 100 && data["enabled"].toString() == (items.size() > 0).toString())
    val ids = mutableSetOf<String>()
    Publication(revision, items.map {
        require(it.isJsonObject)
        val item = it.asJsonObject
        require(item.keySet() == setOf("id", "it", "en"))
        val id = item.text("id")
        require(factId.matches(id) && ids.add(id))
        BilingualFact(id, item.text("it"), item.text("en"))
    })
} catch (_: JsonParseException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

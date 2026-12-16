package sr.app.mylenses.utils.data.curiosities

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.Strictness

internal data class Curiosity(val id: String, val text: String)

// Only cached v1 facts have a null map. An empty v2 map explicitly means English fallback.
internal data class Fact(
    val id: String,
    val it: String,
    val en: String,
    val translations: Map<String, String>? = null
)

internal data class Publication(val schema: Int, val revision: Long, val items: List<Fact>) {
    val etag get() = if (schema == 2) "\"cur-v2-$revision\"" else null
}

internal const val MAX_BYTES = 1536 * 1024
internal val factLanguages = setOf("cs", "de", "el", "es", "fr", "hi", "hu", "nl", "pl", "pt", "ru", "uk")
private val factId = Regex("cur-[1-9][0-9]{0,8}")
private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()

private fun JsonObject.text(name: String): String {
    val value = get(name)
    require(value.isJsonPrimitive && value.asJsonPrimitive.isString)
    return value.asString.also { require(it.isNotBlank() && it.length <= 320 && it.none(Char::isISOControl)) }
}

private fun JsonObject.fact(schema: Int): Fact {
    val keys = setOf("id", "it", "en")
    val translations = if (schema == 1) {
        require(keySet() == keys)
        null
    } else {
        require(keySet() == keys + "translations" && get("translations").isJsonObject)
        val texts = getAsJsonObject("translations")
        require(factLanguages.containsAll(texts.keySet()))
        texts.keySet().associateWith { texts.text(it) }
    }
    val id = text("id")
    require(factId.matches(id))
    return Fact(id, text("it"), text("en"), translations)
}

// An empty list is authoritative only if an editor explicitly withdrew the last item.
internal fun decodePublication(raw: String): Publication? = try {
    require(raw.toByteArray().size <= MAX_BYTES)
    val data = requireNotNull(gson.fromJson(raw, JsonObject::class.java))
    require(data.keySet() == setOf("schema", "revision", "enabled", "items"))
    val schema = when (data["schema"].toString()) {
        "1" -> 1
        "2" -> 2
        else -> throw IllegalArgumentException()
    }
    val revision = requireNotNull(data["revision"].toString().toLongOrNull())
    require(revision > 0 && data["items"].isJsonArray)
    val items = data["items"].asJsonArray
    require(items.size() <= 100 && data["enabled"].toString() == (items.size() > 0).toString())
    val ids = mutableSetOf<String>()
    Publication(schema, revision, items.map {
        require(it.isJsonObject)
        it.asJsonObject.fact(schema).also { fact -> require(ids.add(fact.id)) }
    })
} catch (_: JsonParseException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

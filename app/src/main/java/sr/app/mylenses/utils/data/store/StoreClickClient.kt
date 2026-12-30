package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

internal enum class ClickResult { COUNTED, FAILED, INCOMPATIBLE }

internal fun interface ClickTransport {
    fun send(shopId: String, source: ClickSource, revision: String, token: String): ClickResult
}

// Called only on the release IO scope after the seller intent has succeeded.
internal class StoreClickClient(private val factory: Call.Factory = storeHttpClient()) : ClickTransport {
    override fun send(shopId: String, source: ClickSource, revision: String, token: String): ClickResult {
        val json = buildJsonObject {
            put("market", "IT")
            put("shop_id", shopId)
            put("source", source.key)
            put("revision", revision)
        }.toString()
        val body = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8(json)
            }
        }
        val request = Request.Builder()
            .url(STORE_BASE_URL + "clicks")
            .header(STORE_CONTRACT_HEADER, STORE_CONTRACT)
            .header(STORE_AVAILABILITY_HEADER, STORE_PRESUMED)
            .header("X-Firebase-AppCheck", token)
            .post(body)
            .build()
        return factory.newCall(request).execute().use {
            when {
                it.headers.values(STORE_CONTRACT_HEADER).singleOrNull() != STORE_CONTRACT -> ClickResult.INCOMPATIBLE
                it.code == 200 && confirmed(it.body.string()) -> ClickResult.COUNTED
                else -> ClickResult.FAILED
            }
        }
    }

    private fun confirmed(body: String): Boolean = try {
        (Json.parseToJsonElement(body) as? JsonObject)?.get("ok") == JsonPrimitive(true)
    } catch (_: IllegalArgumentException) {
        false
    }
}

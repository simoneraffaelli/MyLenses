package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime

internal sealed interface StoreResult<out T> {
    class Loaded<T>(
        val data: T,
        val context: StoreContext?,
        val next: StoreRequest<T>?,
        val restarted: Boolean,
        val revalidated: Boolean
    ) : StoreResult<T>

    class Inactive(val context: StoreContext) : StoreResult<Nothing>
    data class Failure(val reason: StoreError, val retryAfterSeconds: Long? = null) : StoreResult<Nothing>
}

internal enum class StoreError {
    INVALID_PARAMETERS, ATTESTATION_FAILED, UNAUTHORIZED, NOT_FOUND, CATALOG_CHANGED,
    RATE_LIMITED, ANDROID_UNAVAILABLE, ATTESTATION_UNAVAILABLE, CATALOG_UNAVAILABLE,
    NETWORK, EXPIRED, INVALID_RESPONSE, HTTP
}

internal object StoreDecoder {
    private val json = Json { ignoreUnknownKeys = true }

    fun error(reply: StoreReply): StoreResult.Failure {
        val reason = when (reply.code) {
            400 -> StoreError.INVALID_PARAMETERS
            401 -> StoreError.UNAUTHORIZED
            404 -> StoreError.NOT_FOUND
            409 -> StoreError.CATALOG_CHANGED
            429 -> StoreError.RATE_LIMITED
            503 -> when (errorCode(reply)) {
                "android_unavailable" -> StoreError.ANDROID_UNAVAILABLE
                "attestation_unavailable" -> StoreError.ATTESTATION_UNAVAILABLE
                else -> StoreError.CATALOG_UNAVAILABLE
            }
            else -> StoreError.HTTP
        }
        return StoreResult.Failure(reason, reply.retryAfter?.takeIf { reply.code == 429 || reply.code == 503 })
    }

    fun errorCode(reply: StoreReply): String? = try {
        json.parseToJsonElement(reply.body).jsonObject["error"]?.jsonPrimitive?.content
    } catch (_: IllegalArgumentException) {
        null
    }

    fun <T> decode(
        request: StoreRequest<T>,
        body: String,
        now: Instant,
        restarted: Boolean,
        revalidated: Boolean,
        expectPublished: Boolean = false
    ): StoreResult<T> {
        try {
            val root = json.parseToJsonElement(body)
            val key = request.key
            val context = if (key.endpoint == StoreEndpoint.MARKETS) null else {
                json.decodeFromJsonElement<StoreContext>(root)
            }
            if (context != null) {
                require(context.market == key.params["market"] && context.publishable == expectPublished)
                // A suspended market wins over any earlier page, even if it no longer has a revision.
                if (context.status != MarketStatus.READY) return StoreResult.Inactive(context)
                if (expectPublished) require(context.mode == "live" && context.market == "IT" && context.currency == "EUR")
                requireNotNull(context.revision).also { require(it.matches(StoreRequest.REVISION)) }
                key.params["revision"]?.let { require(it == context.revision) }
                require(!context.currency.isNullOrBlank())
                val expiry = requireNotNull(context.expiresAt)
                if (!now.isBefore(expiry)) return StoreResult.Failure(StoreError.EXPIRED)
                require(OffsetDateTime.parse(requireNotNull(context.asOf)).toInstant().isBefore(expiry))
            }
            val data = json.decodeFromJsonElement(request.serializer, root)
            when (data) {
                is StoreMarkets -> require(data.publishable == expectPublished)
                is StoreDetail -> require(data.product.id == key.productId)
                is StorePage<*> -> validatePage(data, key)
            }
            val next = (data as? StorePage<*>)?.nextOffset?.let {
                request.next(it, requireNotNull(context?.revision))
            }
            return StoreResult.Loaded(data, context, next, restarted, revalidated)
        } catch (_: IllegalArgumentException) {
            return StoreResult.Failure(StoreError.INVALID_RESPONSE)
        } catch (_: DateTimeException) {
            return StoreResult.Failure(StoreError.INVALID_RESPONSE)
        }
    }

    private fun validatePage(page: StorePage<*>, key: StoreKey) {
        val params = key.params
        require(page.offset == (params["offset"]?.toInt() ?: 0) && page.limit.toString() == params["limit"])
        require(page.productId == key.productId && page.sort == params["sort"])
        require(page.profile == params["profile"] && page.evidence == params["evidence"])
        if (key.endpoint == StoreEndpoint.OFFERS) {
            for (item in page.items) {
                require(item is StoreOffer)
                require(item.pack.toString() == params["pack"] && item.boxes.toString() == params["boxes"])
            }
        }
    }
}

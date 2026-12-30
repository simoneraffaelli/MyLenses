package sr.app.mylenses.utils.data.store

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.Path
import retrofit2.http.QueryMap
import java.util.concurrent.TimeUnit

internal fun interface StoreTransport {
    suspend fun get(key: StoreKey, token: String, validator: String?): StoreReply
}

internal class StoreReply(
    val contract: String?,
    val code: Int,
    val body: String = "",
    val etag: String? = null,
    val noStore: Boolean = false,
    val retryAfter: Long? = null,
    val ttlMillis: Long? = null
) {
    // Local monotonic receipt only. Never read a timestamp from the response headers.
    var receivedAt: StoreRetry.Receipt? = null
}

internal const val STORE_BASE_URL = "https://api.mylenses.app/v1/store/"
internal const val STORE_CONTRACT_HEADER = "X-Store-Contract"
internal const val STORE_CONTRACT = "1"
internal const val STORE_AVAILABILITY_HEADER = "X-MyLenses-Availability"
internal const val STORE_PRESUMED = "presumed"

// No shared interceptors, disk cache, arbitrary URLs or redirects carrying the App Check header.
internal class StoreClient(private val factory: Call.Factory = storeHttpClient()) : StoreTransport {
    private val api by lazy {
        Retrofit.Builder()
            .baseUrl(STORE_BASE_URL)
            .callFactory(factory)
            .build()
            .create(StoreApi::class.java)
    }

    fun observing(retry: StoreRetry): StoreClient {
        if (factory !is OkHttpClient) return this
        // Observe the response before OkHttp can drop a cancelled call on its way back to Retrofit.
        val builder = factory.newBuilder()
        builder.interceptors().add(0, retry)
        return StoreClient(builder.build())
    }

    override suspend fun get(key: StoreKey, token: String, validator: String?): StoreReply {
        val headers = buildMap {
            put(STORE_CONTRACT_HEADER, STORE_CONTRACT)
            // The same representation must be used for markets, pages and conditional reads.
            if (key.endpoint == StoreEndpoint.MARKETS || key.params["market"] == "IT") {
                put(STORE_AVAILABILITY_HEADER, STORE_PRESUMED)
            }
            put("X-Firebase-AppCheck", token)
            if (key.privateLookup) put("Cache-Control", "no-store")
            else validator?.let { put("If-None-Match", it) }
        }
        val response = when (key.endpoint) {
            StoreEndpoint.MARKETS -> api.markets(headers, key.params)
            StoreEndpoint.FILTERS -> api.filters(headers, key.params)
            StoreEndpoint.PRODUCTS -> api.products(headers, key.params)
            StoreEndpoint.DEALS -> api.deals(headers, key.params)
            StoreEndpoint.DETAIL -> api.product(headers, requireNotNull(key.productId), key.params)
            StoreEndpoint.OFFERS -> api.offers(headers, requireNotNull(key.productId), key.params)
        }
        val body = response.body() ?: response.errorBody()
        return StoreReply(
            contract = response.headers().values(STORE_CONTRACT_HEADER).singleOrNull(),
            code = response.code(),
            body = body?.use { it.string() }.orEmpty(),
            etag = response.headers().values("ETag").singleOrNull(),
            noStore = response.raw().cacheControl.noStore,
            ttlMillis = response.headers().values("X-Store-Ttl-Ms").singleOrNull()
                ?.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toLongOrNull(),
            retryAfter = response.headers().waitSeconds()
        ).also { it.receivedAt = response.raw().request.tag(StoreRetry.Receipt::class.java) }
    }
}

internal fun okhttp3.Headers.waitSeconds(): Long? = values("Retry-After").singleOrNull()
    ?.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }
    ?.toLongOrNull()?.takeIf { it > 0 }

// OkHttp can replay 503 + Retry-After: 0 before Retrofit sees the response.
// Store accepts only positive intervals. Discard invalid values at the network boundary.
internal fun okhttp3.Response.preventStoreRetry(): okhttp3.Response {
    if (code != 503 || header("Retry-After") == null) return this
    val seconds = headers.waitSeconds()
    if (seconds != null && seconds <= Int.MAX_VALUE) return this
    val builder = newBuilder().removeHeader("Retry-After")
    if (seconds != null) builder.header("Retry-After", Int.MAX_VALUE.toString())
    return builder.build()
}

internal fun storeHttpClient() = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .addNetworkInterceptor { chain -> chain.proceed(chain.request()).preventStoreRetry() }
    .callTimeout(20, TimeUnit.SECONDS)
    .build()

private typealias Parameters = Map<String, String>
private typealias RawResponse = Response<ResponseBody>

private interface StoreApi {
    @GET("markets")
    suspend fun markets(@HeaderMap headers: Parameters, @QueryMap query: Parameters): RawResponse

    @GET("filters")
    suspend fun filters(@HeaderMap headers: Parameters, @QueryMap query: Parameters): RawResponse

    @GET("products")
    suspend fun products(@HeaderMap headers: Parameters, @QueryMap query: Parameters): RawResponse

    @GET("deals")
    suspend fun deals(@HeaderMap headers: Parameters, @QueryMap query: Parameters): RawResponse

    @GET("products/{id}")
    suspend fun product(
        @HeaderMap headers: Parameters,
        @Path("id") productId: String,
        @QueryMap query: Parameters
    ): RawResponse

    @GET("products/{id}/offers")
    suspend fun offers(
        @HeaderMap headers: Parameters,
        @Path("id") productId: String,
        @QueryMap query: Parameters
    ): RawResponse
}

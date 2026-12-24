package sr.app.mylenses.utils.data.store

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

// Shared only by one repository and its calls. Never queue a new operation behind a cancelled call.
internal class StoreRetry(private val elapsedMillis: () -> Long) : Interceptor {
    class Receipt(val elapsed: Long)

    private var until = 0L
    private var reason = StoreError.RATE_LIMITED
    private var invalidate = false
    private var generation = 0L

    @Synchronized
    fun generation() = generation

    // A denial observed during this read also invalidates it if the wait expired during decoding.
    @Synchronized
    fun denialSince(before: Long): StoreResult.Failure? =
        remaining() ?: if (before == generation) null else StoreResult.Failure(reason)

    private fun severity(reason: StoreError) = when (reason) {
        StoreError.ANDROID_UNAVAILABLE -> 3
        StoreError.ATTESTATION_UNAVAILABLE -> 2
        StoreError.CATALOG_UNAVAILABLE -> 1
        else -> 0
    }

    @Synchronized
    fun remaining(clear: (() -> Unit)? = null): StoreResult.Failure? {
        // Only the repository supplies this callback, under its existing cache mutex.
        if (invalidate && clear != null) {
            clear()
            invalidate = false
        }
        if (until == 0L) return null
        val now = elapsedMillis()
        if (now >= until) {
            until = 0L
            return null
        }
        return StoreResult.Failure(reason, (until - now + 999L) / 1_000L)
    }

    // A real response can be seen twice. Reuse its first receipt time even if decoding is delayed.
    // The full 503 body can refine the reason, but a shorter wait cannot reduce an existing one.
    fun observe(reply: StoreReply): StoreResult.Failure? {
        if (reply.contract != STORE_CONTRACT || (reply.code != 429 && reply.code != 503)) return null
        val receipt = reply.receivedAt ?: Receipt(elapsedMillis())
        val error = StoreDecoder.error(reply)
        val seconds = error.retryAfterSeconds ?: return null
        val end = receipt.elapsed + seconds.coerceAtMost(Int.MAX_VALUE.toLong()) * 1_000L
        synchronized(this) {
            invalidate = true
            generation++
            // Combine overlapping refusals independently. A rate limit may allow keeping valid
            // rows, but it can never turn a mandatory withdrawal into a recoverable failure.
            if (receipt.elapsed >= until || severity(error.reason) > severity(reason)) reason = error.reason
            until = maxOf(until, end)
            return error.copy(reason = reason)
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        // A cancelled older call may have received a refusal after this one obtained its token.
        if (remaining() != null) throw IOException("Store request deferred")
        val response = chain.proceed(chain.request())
        if (response.code != 429 && response.code != 503) return response
        val contract = response.headers.values(STORE_CONTRACT_HEADER).singleOrNull()
        val seconds = response.headers.waitSeconds() ?: return response
        if (contract != STORE_CONTRACT) return response
        val receipt = Receipt(elapsedMillis())
        val reply = StoreReply(contract, response.code, response.bufferedError(), retryAfter = seconds)
        reply.receivedAt = receipt
        observe(reply)
        val tagged = response.request.newBuilder().tag(Receipt::class.java, receipt).build()
        return response.newBuilder().request(tagged).build()
    }

    private fun Response.bufferedError(): String {
        if (code != 503) return ""
        // Never read from the network here. A complete small buffered error can identify the
        // specific 503 even if Retrofit is cancelled. Otherwise retain a generic service refusal.
        val size = body.contentLength()
        if (size !in 1L..1024L) return ""
        val buffer = body.source().buffer
        return if (buffer.size == size) buffer.clone().readUtf8() else ""
    }
}

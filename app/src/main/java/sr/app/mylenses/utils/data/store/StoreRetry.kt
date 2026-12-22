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
    fun observe(reply: StoreReply): Receipt? {
        if (reply.contract != STORE_CONTRACT || (reply.code != 429 && reply.code != 503)) return null
        val error = StoreDecoder.error(reply)
        val seconds = error.retryAfterSeconds ?: return null
        val receipt = reply.receivedAt ?: Receipt(elapsedMillis())
        val end = receipt.elapsed + seconds.coerceAtMost(Int.MAX_VALUE.toLong()) * 1_000L
        synchronized(this) {
            invalidate = true
            if (end >= until) {
                until = end
                reason = error.reason
            }
        }
        return receipt
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        // A cancelled older call may have received a refusal after this one obtained its token.
        if (remaining() != null) throw IOException("Store request deferred")
        val response = chain.proceed(chain.request())
        if (response.code != 429 && response.code != 503) return response
        val contract = response.headers.values(STORE_CONTRACT_HEADER).singleOrNull()
        val reply = StoreReply(contract, response.code, retryAfter = response.headers.waitSeconds())
        val receipt = observe(reply) ?: return response
        val tagged = response.request.newBuilder().tag(Receipt::class.java, receipt).build()
        return response.newBuilder().request(tagged).build()
    }
}

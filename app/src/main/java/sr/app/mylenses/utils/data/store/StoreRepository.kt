package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.d
import sr.app.mylenses.utils.log.w
import java.io.IOException
import java.time.Clock
import java.time.Instant

internal class StoreRepository(
    private val transport: StoreTransport,
    private val tokens: StoreTokenSource,
    private val clock: Clock = Clock.systemUTC(),
    private val enabled: () -> Boolean = { true }
) {
    // A single private session. Serialize reads so a late 304 cannot undo a suspension or a 409.
    private val mutex = Mutex()
    private val cache = LinkedHashMap<StoreKey, Entry>(12, 0.75f, true)
    private var cooldown: Cooldown? = null

    suspend fun clearCache() = mutex.withLock { cache.clear() }

    suspend fun <T> load(request: StoreRequest<T>): StoreResult<T> = withContext(Dispatchers.IO) {
        mutex.withLock {
            cooldown?.remaining(clock.instant())?.let { return@withLock it }
            val result = try {
                fetch(request)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                w(LogEvent.STORE_NETWORK, failure)
                return@withLock StoreResult.Failure(StoreError.NETWORK)
            }
            // Report only the final failure, never a request, a response body or a token.
            if (result is StoreResult.Failure) w(result.reason.logEvent())
            result
        }
    }

    private suspend fun <T> fetch(first: StoreRequest<T>): StoreResult<T> {
        var request = first
        var refreshed = false
        var forceRefresh = false
        var restarted = false
        var unconditional = false
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            val key = request.key
            val token = tokens.token(forceRefresh)
                ?: return fail(StoreResult.Failure(StoreError.ATTESTATION_FAILED))
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            forceRefresh = false
            val saved = cache[key]?.takeIf { !unconditional && clock.instant().isBefore(it.expiresAt) }
            val reply = transport.get(key, token, saved?.etag)
            currentCoroutineContext().ensureActive()
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            val now = clock.instant()
            when {
                reply.code == 401 && !refreshed -> {
                    d(LogEvent.APPCHECK_REFRESH)
                    cache.clear()
                    refreshed = true
                    forceRefresh = true
                }
                reply.code == 409 && !restarted && StoreDecoder.errorCode(reply) == "catalog_changed" -> {
                    cache.clear()
                    restarted = true
                    request = first.restart()
                }
                reply.code == 304 -> {
                    if (saved != null && !reply.noStore && now.isBefore(saved.expiresAt) &&
                        (reply.etag == null || reply.etag == saved.etag)
                    ) {
                        return StoreDecoder.decode(request, saved.body, now, restarted, revalidated = true,
                            expectPublished = true)
                    }
                    cache.remove(key)
                    if (unconditional) return fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                    unconditional = true
                }
                reply.code == 200 -> {
                    val result = StoreDecoder.decode(request, reply.body, now, restarted, revalidated = false,
                        expectPublished = true)
                    remember(key, result, reply)
                    return result
                }
                else -> return fail(StoreDecoder.error(reply))
            }
        }
    }

    private fun StoreError.logEvent(): LogEvent = when (this) {
        StoreError.ATTESTATION_FAILED, StoreError.ATTESTATION_UNAVAILABLE -> LogEvent.APPCHECK_UNAVAILABLE
        StoreError.UNAUTHORIZED -> LogEvent.STORE_UNAUTHORIZED
        StoreError.RATE_LIMITED -> LogEvent.STORE_RATE_LIMITED
        StoreError.INVALID_PARAMETERS -> LogEvent.STORE_INVALID_REQUEST
        StoreError.INVALID_RESPONSE -> LogEvent.STORE_INVALID_RESPONSE
        StoreError.ANDROID_UNAVAILABLE, StoreError.CATALOG_UNAVAILABLE -> LogEvent.STORE_UNAVAILABLE
        StoreError.EXPIRED, StoreError.CATALOG_CHANGED, StoreError.NOT_FOUND -> LogEvent.STORE_STALE
        StoreError.NETWORK -> LogEvent.STORE_NETWORK
        StoreError.HTTP -> LogEvent.STORE_HTTP
    }

    private fun remember(key: StoreKey, result: StoreResult<*>, reply: StoreReply) {
        cache.remove(key)
        if (result !is StoreResult.Loaded<*>) {
            cache.clear()
            return
        }
        if (result.data is StoreMarkets) {
            val active = result.data.items.filter { it.status == MarketStatus.READY }.map { it.market }
            cache.keys.removeAll { it.params["market"] !in active }
            return
        }
        val context = result.context ?: return
        cache.entries.removeAll { it.key.params["market"] == context.market && it.value.revision != context.revision }
        if (!key.cacheable || reply.noStore || reply.etag.isNullOrBlank()) return
        cache[key] = Entry(reply.etag, reply.body, requireNotNull(context.expiresAt), context.revision)
        if (cache.size > 12) cache.remove(cache.keys.first())
    }

    private fun fail(error: StoreResult.Failure): StoreResult.Failure {
        cache.clear()
        error.retryAfterSeconds?.let {
            cooldown = Cooldown(error.reason, clock.instant().plusSeconds(it.coerceAtMost(Int.MAX_VALUE.toLong())))
        }
        return error
    }

    private class Entry(val etag: String, val body: String, val expiresAt: Instant, val revision: String?)

    private class Cooldown(val reason: StoreError, val until: Instant) {
        fun remaining(now: Instant): StoreResult.Failure? {
            if (!now.isBefore(until)) return null
            val seconds = java.time.Duration.between(now, until)
            return StoreResult.Failure(reason, seconds.seconds + if (seconds.nano == 0) 0 else 1)
        }
    }
}

package sr.app.mylenses.utils.data.store

import android.os.SystemClock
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
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

// A complete catalog read can span many requests. The IO worker must be able to
// withdraw a visible snapshot before its continuation can be cancelled on main.
internal class StoreValidation(
    private val retainOnNetwork: Boolean = false,
    val withdraw: () -> Unit
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<StoreValidation>

    var refreshed = false
        private set

    private fun retained(result: StoreResult<*>) =
        retainOnNetwork && !refreshed && result is StoreResult.Failure &&
            (result.reason == StoreError.NETWORK || result.reason == StoreError.RATE_LIMITED)

    fun rejected(result: StoreResult<*>, prior: StoreResult<*>? = null) {
        if (prior != null && prior !is StoreResult.Loaded && !retained(prior)) return
        if (!retained(result)) withdraw()
    }

    fun beginRefresh(): Boolean {
        if (refreshed) return false
        withdraw()
        refreshed = true
        return true
    }
}

// One explicit opaque tag, weak or strong. Never echo a wildcard or a list of validators.
private val explicitTag = Regex("(?:W/)?\"[!#-~]*\"")

internal class StoreRepository(
    transport: StoreTransport,
    private val tokens: StoreTokenSource,
    private val clock: Clock = Clock.systemUTC(),
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime,
    private val enabled: () -> Boolean = { true }
) {
    // A single private session. Serialize reads so a late 304 cannot undo a suspension or a 409.
    private val mutex = Mutex()
    private val cache = LinkedHashMap<StoreKey, Entry>(12, 0.75f, true)
    private val retry = StoreRetry(elapsedMillis)
    private val calls = (transport as? StoreClient)?.observing(retry) ?: transport

    private fun blocked() = retry.remaining { cache.clear() }

    suspend fun clearCache() = mutex.withLock { cache.clear() }

    suspend fun discardRevision(revision: String) {
        mutex.withLock { cache.entries.removeAll { it.value.revision == revision } }
    }

    private class Read(val start: Long, val generation: Long)

    suspend fun <T> load(request: StoreRequest<T>): StoreResult<T> {
        val read = Read(elapsedMillis(), retry.generation())
        val result = load(request, read)
        // The IO continuation may have waited for its caller while a cancelled call finished.
        val denial = retry.denialSince(read.generation)
        if (result is StoreResult.Failure) {
            // The worker has already withdrawn on a 503, even if its own wait has expired.
            // Keep the strongest refusal and use only the time still outstanding at delivery.
            val withdrawals = listOf(
                StoreError.ANDROID_UNAVAILABLE, StoreError.ATTESTATION_UNAVAILABLE, StoreError.CATALOG_UNAVAILABLE
            )
            if (result.reason in withdrawals) {
                val reason = withdrawals.first { it == result.reason || it == denial?.reason }
                return StoreResult.Failure(reason, denial?.retryAfterSeconds)
            }
            // A wait that predated this request can also expire in the dispatch queue.
            if (denial == null && result.retryAfterSeconds != null) return result.copy(retryAfterSeconds = null)
        }
        if (denial == null) return result
        if (result is StoreResult.Loaded || result is StoreResult.Failure &&
            (result.reason == StoreError.RATE_LIMITED || result.reason == StoreError.NETWORK)
        ) {
            currentCoroutineContext()[StoreValidation]?.rejected(denial, result)
            return denial
        }
        return result
    }

    private suspend fun <T> load(request: StoreRequest<T>, read: Read): StoreResult<T> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val validation = currentCoroutineContext()[StoreValidation]
            if (!enabled()) {
                validation?.withdraw()
                return@withLock fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            }
            blocked()?.let {
                validation?.rejected(it)
                return@withLock it
            }
            val result = try {
                fetch(request, validation, read)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                val waiting = blocked()
                val denied = waiting ?: fail(StoreResult.Failure(StoreError.NETWORK))
                validation?.rejected(denied)
                if (waiting == null) w(LogEvent.STORE_NETWORK, failure)
                return@withLock denied
            }
            if (result !is StoreResult.Loaded) validation?.rejected(result)
            // Report only the final failure, never a request, a response body or a token.
            if (result is StoreResult.Failure) w(result.reason.logEvent())
            result
        }
    }

    private suspend fun <T> fetch(
        request: StoreRequest<T>,
        validation: StoreValidation?,
        read: Read
    ): StoreResult<T> {
        var refreshed = false
        var forceRefresh = false
        var unconditional = false
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            blocked()?.let { return it }
            val key = request.key
            val token = tokens.token(forceRefresh)
                ?: return fail(StoreResult.Failure(StoreError.ATTESTATION_FAILED))
            currentCoroutineContext().ensureActive()
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            blocked()?.let { return it }
            forceRefresh = false
            val saved = cache[key]?.takeIf { !unconditional && it.valid(clock.instant(), elapsedMillis()) }
            val reply = calls.get(key, token, saved?.etag)
            // A superseded response cannot publish data, but its valid server wait still applies.
            val refusal = retry.observe(reply)
            currentCoroutineContext().ensureActive()
            if (!enabled()) return fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            // The original pilot used this same URL. Even a matching ETag cannot identify the contract.
            if (reply.contract != STORE_CONTRACT) return fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            if (refusal != null) {
                // A slow body can outlive Retry-After. Preserve the refusal, never restart its timer.
                return fail(blocked() ?: refusal.copy(retryAfterSeconds = null))
            }
            if (reply.code == 200 || reply.code == 304) blocked()?.let { return it }
            val now = clock.instant()
            when {
                reply.code == 401 && !refreshed && validation?.beginRefresh() != false -> {
                    d(LogEvent.APPCHECK_REFRESH)
                    cache.clear()
                    refreshed = true
                    forceRefresh = true
                }
                reply.code == 304 && key.privateLookup ->
                    return fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                reply.code == 304 -> {
                    if (saved != null && !reply.noStore && saved.valid(now, elapsedMillis()) &&
                        reply.etag == saved.etag
                    ) {
                        return decode(request, reply, saved.body, now, read, revalidated = true)
                    }
                    cache.remove(key)
                    if (unconditional) return fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                    unconditional = true
                }
                reply.code == 200 && key.privateLookup && key.params["view"] == "catalog" &&
                    (!reply.noStore || reply.etag != null) ->
                    return fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                reply.code == 200 -> return decode(request, reply, reply.body, now, read)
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

    private fun <T> decode(
        request: StoreRequest<T>,
        reply: StoreReply,
        body: String,
        now: Instant,
        read: Read,
        revalidated: Boolean = false
    ): StoreResult<T> {
        val key = request.key
        cache.remove(key)
        val result = StoreDecoder.decode(request, body, now, reply.ttlMillis, revalidated)
        if (result !is StoreResult.Loaded) {
            cache.clear()
            return result
        }
        val deadline = read.start + result.ttlMillis
        if (elapsedMillis() >= deadline || clock.instant() >= result.context.expiresAt) {
            return fail(StoreResult.Failure(StoreError.EXPIRED))
        }
        // Serialize only the final cache decision with receipt of a server wait. Decoding,
        // suspension, network calls and the wall-clock check stay outside this critical section.
        synchronized(retry) {
            retry.denialSince(read.generation)?.let { return fail(it) }
            val context = result.context
            cache.entries.removeAll { it.key.params["market"] == context.market && it.value.revision != context.revision }
            if (key.cacheable && !reply.noStore && reply.etag?.matches(explicitTag) == true) {
                cache[key] = Entry(reply.etag, body, context.expiresAt, context.revision, deadline)
                if (cache.size > 12) cache.remove(cache.keys.first())
            }
            return result
        }
    }

    private fun fail(error: StoreResult.Failure): StoreResult.Failure {
        cache.clear()
        return error
    }

    private class Entry(
        val etag: String,
        val body: String,
        val expiresAt: Instant,
        val revision: String,
        val deadline: Long
    ) {
        fun valid(now: Instant, elapsed: Long) = now < expiresAt && elapsed < deadline
    }
}

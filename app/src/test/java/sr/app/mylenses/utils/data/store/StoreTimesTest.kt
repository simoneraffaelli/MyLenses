package sr.app.mylenses.utils.data.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class StoreTimesTest {
    private val calls = AtomicInteger()
    private val times = StoreTimes {
        calls.incrementAndGet()
        OffsetDateTime.parse(it).toInstant()
    }
    private val stamp = "2026-12-18T09:00:01.000001+01:00"
    private val utc = "2026-12-18T08:00:01.000001Z"

    @Test
    fun onlyIdenticalTextIsReusedWithinOneDecode() {
        times.scoped {
            repeat(200) { assertEquals(Instant.parse(utc), times.read(stamp)) }
            assertEquals(1, calls.get())
            assertEquals(times.read(stamp), times.read(utc))
            assertEquals(2, calls.get())
            assertEquals(Instant.parse(utc).plusNanos(1), times.read("2026-12-18T08:00:01.000001001Z"))
        }
        times.read(stamp)
        times.scoped { times.read(stamp) }
        assertEquals(5, calls.get())
    }

    @Test
    fun failedAndNestedResponsesReleaseTheirEntriesAndRestoreTheCaller() {
        assertThrows(IllegalStateException::class.java) {
            times.scoped<Unit> {
                times.read(stamp)
                times.scoped { times.read(stamp) }
                times.read(stamp)
                assertEquals(2, calls.get())
                error("interrupted")
            }
        }
        times.read(stamp)
        assertEquals(3, calls.get())
    }

    @Test
    fun anotherThreadCannotPopulateOrReuseThisResponse() {
        val other = Executors.newSingleThreadExecutor()
        try {
            times.scoped {
                val expected = times.read(stamp)
                val result = other.submit<Instant> { times.scoped { times.read(stamp) } }
                assertEquals(expected, result.get(5, TimeUnit.SECONDS))
                assertEquals(expected, times.read(stamp))
                assertEquals(2, calls.get())
            }
        } finally {
            other.shutdownNow()
        }
    }

    @Test
    fun overflowStillParsesWithoutGrowingTheTable() {
        times.scoped {
            val start = Instant.parse(utc)
            repeat(64) { times.read(start.plusSeconds(it.toLong()).toString()) }
            val extra = start.plusSeconds(64)
            repeat(2) { assertEquals(extra, times.read(extra.toString())) }
            assertEquals(start, times.read(start.toString()))
            assertEquals(66, calls.get())
        }
    }

    @Test
    fun cachedDatesCannotBypassRevalidationOrMaskInvalidInput() {
        val request = StoreRequest.products("IT", limit = 1)
        val now = StoreExamples.now
        val body = StoreExamples.body("first")
        val key = "\"valid_until\":\"" + StoreExamples.best.validUntil + "\""
        val expiry = now.plusNanos(1000)
        val short = body.replace(key, "\"valid_until\":\"$expiry\"")
        val result = StoreDecoder.decode(request, short, now, 30_000L)
        assertTrue(result is StoreResult.Loaded<*>)
        assertEquals(expiry, (result as StoreResult.Loaded<*>).context.expiresAt)
        assertEquals(StoreResult.Failure(StoreError.EXPIRED),
            StoreDecoder.decode(request, short, expiry, 30_000L, revalidated = true))
        assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE),
            StoreDecoder.decode(request, body.replace(key, "\"valid_until\":\"invalid\""), now, 30_000L))
        assertTrue(StoreDecoder.decode(request, body, now, 30_000L) is StoreResult.Loaded<*>)
    }
}

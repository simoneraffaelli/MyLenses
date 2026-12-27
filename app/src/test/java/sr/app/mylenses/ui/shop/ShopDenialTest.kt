package sr.app.mylenses.ui.shop

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreEndpoint
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreExamples
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreReply
import sr.app.mylenses.utils.data.store.StoreRepository
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreExamples.body
import timber.log.Timber
import java.time.Clock
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private val completeCatalogJson = Json { encodeDefaults = true }

@OptIn(ExperimentalCoroutinesApi::class)
class ShopDenialTest {
    private val dispatcher = StandardTestDispatcher()
    private val time = dispatcher.scheduler
    private val clock = Clock.fixed(StoreExamples.now, ZoneOffset.UTC)
    private val large = StoreExamples.option(90, 4900)
    private val product = StoreExamples.alba.copy(options = StoreExamples.alba.options + large,
        brandKey = "cw5Dm_m0QxSfS9FO4t_6Uw")
    private val products = JsonObject(StoreExamples.data.getValue("first").jsonObject.toMutableMap().apply {
        put("total", JsonPrimitive(1))
        put("limit", JsonPrimitive(25))
        put("next_offset", JsonNull)
        put("items", JsonArray(listOf(completeCatalogJson.encodeToJsonElement(product))))
    }).toString()
    private val detail = JsonObject(StoreExamples.data.getValue("detail").jsonObject +
        ("product" to Json.encodeToJsonElement(product.withoutPrices()))).toString()
    private val offers = body("offers").replace("\"limit\":null", "\"limit\":100")
    private val denial = CountDownLatch(1)
    private val atTarget = CountDownLatch(1)
    private val returnResponse = CompletableDeferred<Unit>()
    private val forced = CountDownLatch(1)
    private val resumeToken = CompletableDeferred<Unit>()
    private val warning = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (message.startsWith("STORE_UNAVAILABLE") || message.startsWith("STORE_STALE") ||
                message.startsWith("STORE_UNAUTHORIZED")
            ) denial.countDown()
        }
    }

    @Volatile private var code = 0
    @Volatile private var target = StoreEndpoint.MARKETS
    private var validator: String? = null
    private val requests = CopyOnWriteArrayList<StoreEndpoint>()
    private val tokens = CopyOnWriteArrayList<Boolean>()
    private val signals = ConcurrentLinkedQueue<Pair<StoreEndpoint, Int>>()
    private val validated = CopyOnWriteArrayList<StoreEndpoint>()
    @Volatile private var revision = StoreExamples.context.revision
    private fun etag(endpoint: StoreEndpoint) = "W/\"${endpoint.name}-$revision\""
    private val store = StoreRepository(
        transport = { key, _, tag ->
            requests += key.endpoint
            val expected = etag(key.endpoint)
            fun ok(text: String): StoreReply {
                if (tag == expected) {
                    validated += key.endpoint
                    return StoreReply("1", 304, etag = expected, ttlMillis = 30_000)
                }
                return StoreReply("1", 200, text.replace(StoreExamples.context.revision, revision), expected,
                    ttlMillis = 30_000)
            }
            when {
                key.endpoint == signals.peek()?.first -> {
                    val status = signals.remove().second
                    if (status == 409) revision = "f".repeat(64)
                    StoreReply("1", status, if (status == 409) body("changed_page") else """{"error":"unauthorized"}""")
                }
                code != 0 && key.endpoint == target -> {
                    atTarget.countDown()
                    returnResponse.await()
                    validator = tag
                    StoreReply("1", code, if (code == 409) body("changed_page") else """{"error":"android_unavailable"}""")
                }
                key.endpoint == StoreEndpoint.MARKETS -> ok(body("markets"))
                key.endpoint == StoreEndpoint.PRODUCTS -> ok(products)
                key.endpoint == StoreEndpoint.DETAIL -> ok(detail)
                key.endpoint == StoreEndpoint.OFFERS -> ok(offers)
                else -> error("Unexpected endpoint")
            }
        },
        tokens = { force ->
            tokens += force
            if (force) {
                forced.countDown()
                resumeToken.await()
            }
            "synthetic"
        },
        clock = clock,
        elapsedMillis = { time.currentTime }
    )
    private val source = object : ShopSource {
        override val mode = "catalog"
        override suspend fun markets(revision: String?) = store.load(StoreRequest.markets(revision))
        override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = store.load(request)
        override suspend fun detail(request: StoreRequest<StoreDetail>) = store.load(request)
        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) = store.load(request)
    }
    private val model = ShopViewModel(source, clock) { time.currentTime }
    private val state get() = model.uiState.value
    private fun pump(done: () -> Boolean) {
        repeat(2_000) {
            time.runCurrent()
            if (done()) return
            Thread.sleep(2)
        }
        fail("No result after $requests")
    }

    @Before
    fun openComparison() {
        Timber.plant(warning)
        Dispatchers.setMain(dispatcher)
        model.start()
        pump { state.context != null }
        model.compare(product.select(StoreExamples.small))
        pump { state.offers.isNotEmpty() }
        assertEquals(2299L, state.offers.single().totalCents)
        assertNotNull(model.sellerUrl(state.offers.single()))
    }

    @After
    fun finish() {
        try {
            model.stop()
            returnResponse.complete(Unit)
            resumeToken.complete(Unit)
            // Cancelled IO reads can still dispatch back to Main after a single runCurrent().
            val job = model.viewModelScope.coroutineContext.job
            job.cancel()
            pump { job.isCompleted }
        } finally {
            Dispatchers.resetMain()
            Timber.uproot(warning)
        }
    }

    // Stop main after the repository has received the refusal, before the read continuation resumes.
    private fun deny(httpStatus: Int, endpoint: StoreEndpoint = StoreEndpoint.MARKETS, renew: Boolean = true) {
        target = endpoint
        code = httpStatus
        if (renew) time.advanceTimeBy(20_000)
        else {
            model.dismiss()
            model.compare(product.select(StoreExamples.small))
        }
        pump { atTarget.count == 0L }
        assertEquals(2299L, state.products.single().options.first().best?.totalCents)
        returnResponse.complete(Unit)
        assertTrue((if (httpStatus == 401) forced else denial).await(5, TimeUnit.SECONDS))
        if (endpoint == StoreEndpoint.OFFERS) assertEquals(etag(endpoint), validator)
    }

    private fun assertRetired() {
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(state.context)
    }

    @Test
    fun dismissCannotConcealASuspensionDuringRenewal() {
        deny(503)
        model.dismiss()
        time.runCurrent()
        assertRetired()
        pump { state.failure != null }
        assertEquals(StoreError.ANDROID_UNAVAILABLE, state.failure?.reason)
    }

    @Test
    fun dismissCannotConcealASuspensionDuringDetail() {
        deny(503, StoreEndpoint.DETAIL, renew = false)
        model.dismiss()
        time.runCurrent()
        assertRetired()
    }

    @Test
    fun changingFormatCannotResurrectADeniedCatalog() {
        deny(503)
        model.compare(product.select(large))
        time.runCurrent()
        assertRetired()
    }

    @Test
    fun dismissDuringConditionalConflictAllowsOnlyOneFreshRead() {
        deny(409, StoreEndpoint.OFFERS)
        model.dismiss()
        time.runCurrent()
        assertRetired()
        pump { state.failure != null }
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertEquals(3, requests.count { it == StoreEndpoint.MARKETS })
    }

    @Test
    fun aLinkCheckAndItsRestartShareOnlyOneCredentialRefresh() {
        val offer = state.offers.single()
        requests.clear()
        resumeToken.complete(Unit)
        signals.add(StoreEndpoint.MARKETS to 401)
        signals.add(StoreEndpoint.PRODUCTS to 401)
        model.openSeller(offer) { error("Denied before launch") }
        pump { state.failure != null }
        assertRetired()
        assertEquals(StoreError.UNAUTHORIZED, state.failure?.reason)
        assertEquals(1, tokens.count { it })
        assertEquals(3, requests.count { it == StoreEndpoint.MARKETS })
        assertEquals(1, requests.count { it == StoreEndpoint.PRODUCTS })
    }

    @Test
    fun firstUnauthorizedResponseClosesLinksWhileAppCheckIsBlocked() {
        val old = state.offers.single()
        deny(401)
        time.advanceTimeBy(9_999)
        time.runCurrent()
        assertRetired()
        assertNull(model.sellerUrl(old))
        resumeToken.complete(Unit)
        pump { state.failure != null }
        assertEquals(StoreError.UNAUTHORIZED, state.failure?.reason)
        assertEquals(3, requests.count { it == StoreEndpoint.MARKETS })
        assertEquals(1, tokens.count { it })
    }

    @Test
    fun aSecondUnauthorizedEndpointCannotStartAnotherForcedRefresh() {
        deny(401)
        target = StoreEndpoint.PRODUCTS
        resumeToken.complete(Unit)
        pump { state.failure != null }
        assertRetired()
        assertEquals(StoreError.UNAUTHORIZED, state.failure?.reason)
        assertEquals(1, tokens.count { it })
    }

    private fun combinedRenewal(detailStatus: Int, offersStatus: Int) {
        val old = state.offers.single()
        requests.clear()
        resumeToken.complete(Unit)
        signals.add(StoreEndpoint.DETAIL to detailStatus)
        signals.add(StoreEndpoint.OFFERS to offersStatus)
        time.advanceTimeBy(20_000)
        pump { signals.isEmpty() && (state.failure != null || state.offers.isNotEmpty()) }

        assertTrue(StoreEndpoint.PRODUCTS in validated)
        assertEquals(2, requests.count { it == StoreEndpoint.MARKETS })
        assertEquals(2, requests.count { it == StoreEndpoint.PRODUCTS })
        assertEquals(1, tokens.count { it })
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertRetired()
        assertNull(model.sellerUrl(old))
        time.advanceTimeBy(30_000)
        time.runCurrent()
        assertRetired()
        assertEquals(2, requests.count { it == StoreEndpoint.PRODUCTS })

        model.refresh()
        pump { state.products.isNotEmpty() }
        assertEquals(revision, state.context?.revision)
        assertEquals(3, requests.count { it == StoreEndpoint.PRODUCTS })
    }

    @Test
    fun detailReauthenticationAndOfferConflictShareOneRestart() = combinedRenewal(401, 409)

    @Test
    fun detailConflictAndOfferReauthenticationShareOneRestart() = combinedRenewal(409, 401)

    @Test
    fun refreshingCredentialsBeforeAnyPageDoesNotConsumeTheFullRestart() {
        requests.clear()
        resumeToken.complete(Unit)
        signals.add(StoreEndpoint.MARKETS to 401)
        signals.add(StoreEndpoint.DETAIL to 409)
        time.advanceTimeBy(20_000)
        pump { signals.isEmpty() && state.offers.isNotEmpty() }
        assertEquals(1, tokens.count { it })
        assertEquals(2, requests.count { it == StoreEndpoint.PRODUCTS })
        assertEquals(revision, state.context?.revision)
        assertNotNull(model.sellerUrl(state.offers.single()))
    }

    @Test
    fun recoveryOfAnUnauthorizedDetailRequiresACompleteFreshRead() {
        deny(401, StoreEndpoint.DETAIL, renew = false)
        time.runCurrent()
        assertRetired()
        code = 0
        resumeToken.complete(Unit)
        pump { state.offers.isNotEmpty() }
        assertEquals(2, requests.count { it == StoreEndpoint.PRODUCTS })
        assertEquals(1, tokens.count { it })
        assertEquals(2299L, state.offers.single().totalCents)
        assertNotNull(model.sellerUrl(state.offers.single()))
    }
}

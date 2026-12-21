package sr.app.mylenses.ui.shop

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class ShopDenialTest {
    private val dispatcher = StandardTestDispatcher()
    private val time = dispatcher.scheduler
    private val clock = Clock.fixed(StoreExamples.now, ZoneOffset.UTC)
    private val large = StoreExamples.option(90, 4900)
    private val product = StoreExamples.alba.copy(options = StoreExamples.alba.options + large)
    private val products = JsonObject(StoreExamples.data.getValue("first").jsonObject.toMutableMap().apply {
        put("total", JsonPrimitive(1))
        put("limit", JsonPrimitive(100))
        put("next_offset", JsonNull)
        put("items", JsonArray(listOf(Json.encodeToJsonElement(product))))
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
    private fun ok(text: String) = StoreReply(200, text, "W/\"catalog\"", ttlMillis = 60_000)
    private val store = StoreRepository(
        transport = { key, _, tag ->
            requests += key.endpoint
            when {
                code != 0 && key.endpoint == target -> {
                    atTarget.countDown()
                    returnResponse.await()
                    validator = tag
                    StoreReply(code, if (code == 409) body("changed_page") else """{"error":"android_unavailable"}""")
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
        clock = clock
    )
    private val source = object : ShopSource {
        override val mode = "catalog"
        override suspend fun markets() = store.load(StoreRequest.markets())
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
        model.stop()
        returnResponse.complete(Unit)
        resumeToken.complete(Unit)
        model.viewModelScope.cancel()
        time.runCurrent()
        Dispatchers.resetMain()
        Timber.uproot(warning)
    }

    // Stop main after the repository has received the refusal, before the read continuation resumes.
    private fun deny(httpStatus: Int, endpoint: StoreEndpoint = StoreEndpoint.MARKETS, renew: Boolean = true) {
        target = endpoint
        code = httpStatus
        if (renew) time.advanceTimeBy(50_000)
        else {
            model.dismiss()
            model.compare(product.select(StoreExamples.small))
        }
        pump { atTarget.count == 0L }
        assertEquals(2299L, state.products.single().options.first().best?.totalCents)
        returnResponse.complete(Unit)
        assertTrue((if (httpStatus == 401) forced else denial).await(5, TimeUnit.SECONDS))
        if (endpoint == StoreEndpoint.OFFERS) assertEquals("W/\"catalog\"", validator)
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

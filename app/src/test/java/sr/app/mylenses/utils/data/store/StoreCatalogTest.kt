package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal object CatalogExamples {
    val data = Json.parseToJsonElement(
        checkNotNull(javaClass.getResourceAsStream("/store/store-v1.catalog.examples.json"))
            .bufferedReader().use { it.readText() }
    ).jsonObject

    fun body(name: String) = data.getValue("responses").jsonObject.getValue(name).toString()
    val revision = data.getValue("responses").jsonObject.getValue("first").jsonObject
        .getValue("revision").jsonPrimitive.content
}

class StoreCatalogTest {
    private val revision = CatalogExamples.revision
    private val first = StoreExamples.alba.id
    private val second = "7d4bb53a-0992-4b49-85cb-f74c42e8f3ed"
    private val missing = "48f45e3b-0358-44cb-a8fe-317e320d15da"
    private val brand = "cw5Dm_m0QxSfS9FO4t_6Uw"
    private val invalid = StoreResult.Failure(StoreError.INVALID_RESPONSE)

    private fun <T> decode(request: StoreRequest<T>, body: String) =
        StoreDecoder.decode(request, body, StoreExamples.now, 30_000)

    @Test
    fun legacyLocalPrivacyChecksCoverJoinedNumbersAndFoldedLettersBeforeRequestConstruction() {
        for (text in listOf(
            "axis", "occhio", "diopter", "diopters", "AXIS90", "òcchio1", "2dìopter", "DIÖPTERS２",
            "Alba/occhio", "tèst +.5", "Alba @test", "Alba\u0000", "Bora\u200B", "a".repeat(81)
        )) {
            assertFalse(StoreSearch.validQuery(text))
            assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = text) }
            assertThrows(IllegalArgumentException::class.java) { StoreSearch(brand = text) }
        }
        val astral = String(Character.toChars(0x10400))
        assertTrue(StoreSearch.validQuery(astral.repeat(80)))
        assertFalse(StoreSearch.validQuery(astral.repeat(81)))
    }

    @Test
    fun newCatalogSelectionBoundsAreEnforcedBeforeRetrofit() {
        val maximum = (1..28).map { it.toString().padStart(21, '0') + "A" }.toSet()
        val search = StoreSearch(brands = maximum)
        assertThrows(IllegalArgumentException::class.java) { search.copy(brands = maximum + brand) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.catalog("IT", search, "", 25) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.catalog("IT", search, revision, -1) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.catalog("IT", search, revision, 1_000_001) }
        assertThrows(IllegalArgumentException::class.java) {
            StoreRequest.catalog("IT", search, revision, anchor = first.uppercase())
        }
        assertThrows(IllegalArgumentException::class.java) {
            StoreRequest.catalog("IT", search, revision, limit = 101)
        }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.products("IT", search) }
        assertEquals(
            StoreRequest.catalog("IT", search, revision).key,
            StoreRequest.catalog("IT", search.copy(brands = maximum.reversed().toSet()), revision).key
        )
    }

    @Test
    fun sharedSearchVectorsAreValidatedLocallyIncludingDiacriticsAndJoinedNumbers() {
        val vectors = CatalogExamples.data.getValue("search").jsonObject
        val valid = vectors.getValue("valid").jsonArray
        val rejected = vectors.getValue("invalid").jsonArray
        assertEquals(65, valid.size + rejected.size)
        for (vector in valid) {
            val text = vector.jsonObject.getValue("q").jsonPrimitive.content
            val terms = vector.jsonObject.getValue("terms").jsonArray.map { it.jsonPrimitive.content }
            assertTrue(StoreSearch.validQuery(text))
            assertEquals(terms, StoreSearch.terms(text))
            val search = StoreSearch(query = text)
            for (key in listOf(
                StoreRequest.catalog("IT", search, revision).key, StoreRequest.filters("IT", search, revision).key
            )) {
                assertEquals(terms.isNotEmpty(), "q" in key.params)
                assertEquals(terms.isEmpty(), key.cacheable)
                assertFalse(text in key.toString())
                assertFalse(text in search.toString())
            }
        }
        for (vector in rejected) {
            val text = vector.jsonPrimitive.content
            if (text.isEmpty()) {
                // UI clearing is valid, an empty q on the wire is not.
                assertTrue(StoreSearch.validQuery(text))
                assertFalse("q" in StoreRequest.catalog("IT", StoreSearch(query = text), revision).key.params)
            } else {
                assertFalse(StoreSearch.validQuery(text))
                assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = text) }
            }
        }
    }

    // Negative wire examples may not have a typed representation at all. Never forward a subset of them.
    private fun represent(example: JsonObject): StoreRequest<*>? {
        val params = example.getValue("query").jsonObject.mapValues { it.value.jsonPrimitive.content }
        val market = params.getValue("market")
        val pin = params["revision"].orEmpty()
        val expected = params.toMutableMap()
        fun choices(name: String) = params[name]?.split(',')?.toSet().orEmpty()
        return try {
            val search = StoreSearch(
                query = params["q"], brand = params["brand"], pack = params["pack"]?.toInt(),
                boxes = params["boxes"]?.toInt(), brands = choices("brands"),
                frequencies = choices("frequencies"), types = choices("types"), drops = params["drops"] == "1"
            )
            val request = when {
                example.getValue("path").jsonPrimitive.content.endsWith("/filters") ->
                    StoreRequest.filters(market, search, pin)
                "ids" in params -> StoreRequest.batch(market, params.getValue("ids").split(','), pin)
                else -> {
                    // Android always pins the first page to markets and sends the default limit explicitly.
                    if ("revision" !in params && "offset" !in params && "anchor" !in params) {
                        expected["revision"] = revision
                    }
                    expected.putIfAbsent("limit", "25")
                    params["brands"]?.let { expected["brands"] = it.split(',').sorted().joinToString(",") }
                    StoreRequest.catalog(
                        market, search, expected["revision"].orEmpty(), params["offset"]?.toInt() ?: 0,
                        params["anchor"], expected.getValue("limit").toInt()
                    )
                }
            }
            request.takeIf { it.key.params == expected }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @Test
    fun typedRequestsAndDecoderAgreeWithEverySharedResponse() {
        val cases = CatalogExamples.data.getValue("cases").jsonArray
        assertEquals(40, cases.size)
        for (row in cases) {
            val example = row.jsonObject
            val name = example.getValue("name").jsonPrimitive.content
            val request = represent(example)
            val body = CatalogExamples.body(example.getValue("response").jsonPrimitive.content)
            when (val status = example.getValue("status").jsonPrimitive.int) {
                200 -> {
                    assertNotNull(name, request)
                    assertTrue(name, decode(checkNotNull(request), body) is StoreResult.Loaded)
                }
                400 -> {
                    assertNull(name, request)
                    assertEquals(StoreError.INVALID_PARAMETERS, StoreDecoder.error(StoreReply("1", status, body)).reason)
                }
                409 -> {
                    assertNotNull(name, request)
                    assertEquals(StoreError.CATALOG_CHANGED, StoreDecoder.error(StoreReply("1", status, body)).reason)
                }
                else -> error("Unexpected example status")
            }
        }
    }

    @Test
    fun anAnchorCanChangeOnlyToTheContainingPageOrTheClampedFallback() {
        val request = StoreRequest.catalog("IT", StoreSearch(), revision, offset = 1, anchor = first, limit = 1)
        val moved = decode(request, CatalogExamples.body("first")) as StoreResult.Loaded
        assertEquals(0, moved.data.offset)
        assertEquals(first, moved.data.items.single().id)
        val continuation = checkNotNull(moved.next)
        assertEquals("1", continuation.key.params["offset"])
        assertFalse("anchor" in continuation.key.params)
        assertEquals(invalid, decode(continuation, CatalogExamples.body("first")))
        assertThrows(IllegalArgumentException::class.java) { request.next(1, "b".repeat(64)) }
        val absent = StoreRequest.catalog("IT", StoreSearch(), revision, offset = 999, anchor = missing, limit = 1)
        assertEquals(invalid, decode(absent, CatalogExamples.body("first")))
        val unaligned = CatalogExamples.body("second").replace("\"limit\":1", "\"limit\":2")
        val wider = StoreRequest.catalog("IT", StoreSearch(), revision, anchor = second, limit = 2)
        assertEquals(invalid, decode(wider, unaligned))
    }

    @Test
    fun aBatchRequiresExactOrderAndEveryMissingIdEvenIfAllAreAbsent() {
        val response = CatalogExamples.body("batch")
        val good = StoreRequest.batch("IT", listOf(second, missing, first), revision)
        val loaded = decode(good, response) as StoreResult.Loaded
        assertEquals(listOf(second, first), loaded.data.items.map { it.id })
        assertEquals(listOf(missing), loaded.data.missingIds)
        assertNull(loaded.next)
        assertFalse(good.key.cacheable)
        assertFalse(first in good.key.toString())
        assertEquals(invalid, decode(good, response.replace(missing, first)))
        assertEquals(invalid, decode(good, response.replace(second, first)))
        assertEquals(invalid, decode(good, CatalogExamples.body("found")))
        assertEquals(invalid, decode(StoreRequest.batch("IT", listOf(first, missing, second), revision), response))
        assertEquals(invalid, decode(StoreRequest.batch("IT", listOf(second), revision), CatalogExamples.body("selected")))
        assertEquals(invalid, decode(StoreRequest.catalog("IT", StoreSearch(), revision), CatalogExamples.body("found")))
        for (ids in listOf(emptyList(), listOf(first, first), listOf("invalid"), List(26) { StoreExamples.id("$it") })) {
            assertThrows(IllegalArgumentException::class.java) { StoreRequest.batch("IT", ids, revision) }
        }
    }

    @Test
    fun filteredPagesNeedMatchingOptionsAndGlobalFacetsEvenWithZeroMatches() {
        val body = CatalogExamples.body("selected")
        for (filter in listOf(
            StoreSearch(pack = 90), StoreSearch(boxes = 3), StoreSearch(types = setOf("toric", "multifocal")),
            StoreSearch(drops = true), StoreSearch(frequencies = setOf("other")),
            StoreSearch(brands = setOf("A".repeat(22)))
        )) {
            assertEquals(invalid, decode(StoreRequest.catalog("IT", filter, revision), body))
        }
        val filters = StoreRequest.filters("IT", StoreSearch(drops = true), revision)
        val zero = CatalogExamples.body("zero")
        val loaded = decode(filters, zero) as StoreResult.Loaded
        assertEquals(0, loaded.data.total)
        assertEquals(listOf(StoreBrand(brand, "Test")), loaded.data.brandOptions)
        assertFalse(loaded.data.hasDrops)
        assertEquals(invalid, decode(filters, StoreExamples.body("filters")))
        assertEquals(invalid, decode(filters, zero.replace("\"monthly\"", "\"annual\"")))
        assertEquals(invalid, decode(filters, zero.replace("\"total\":0", "\"total\":-1")))
        assertEquals(invalid, decode(filters, zero.replace("brand_options", "unknown")))
    }
}

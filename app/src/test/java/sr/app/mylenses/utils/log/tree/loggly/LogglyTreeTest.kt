package sr.app.mylenses.utils.log.tree.loggly

import android.util.Log
import com.google.gson.JsonParser
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.LogFailure
import sr.app.mylenses.utils.log.tree.loggly.formatters.json.LogglyJsonFormatter
import sr.app.mylenses.utils.log.tree.loggly.formatters.json.model.LogJsonAdditionalDetailModel
import java.io.IOException

class LogglyTreeTest {
    private val formatter = LogglyJsonFormatter(LogJsonAdditionalDetailModel("test", "android", "device"))
    private val requests = mutableListOf<Request>()
    private val client = logglyClient("test-token").newBuilder()
        .addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("{}".toResponseBody()).build()
        }
        .build()

    @Test
    fun tokenIsOnlyInTheOutboundRequest() {
        val original = Request.Builder().url("https://logs-01.loggly.com/inputs/")
            .post("{}".toRequestBody()).build()
        val call = client.newCall(original)
        call.execute().use { assertEquals(original.url, it.request.url) }
        assertEquals(original.url, call.request().url)
        assertEquals("/inputs/test-token/", requests.single().url.encodedPath)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }

    @Test
    fun filtersUnrecognizedOutputAndPreservesErrorsWithoutAnExceptionMessage() {
        val event = LogEvent.LENSES_WRITE
        val safe = LogFailure(event, IOException())
        val result = formatter.format(Log.ERROR, event.tag, event.name, safe)
        val json = JsonParser.parseString(requireNotNull(result)).asJsonObject
        assertEquals("ERROR", json["level"].asString)
        assertTrue(json["stacktrace"].asString.contains("IOException"))
        assertNull(formatter.format(Log.DEBUG, event.tag, event.name, null))
        assertNull(formatter.format(Log.WARN, event.tag, "free text", null))
        assertNull(formatter.format(Log.WARN, null, event.name, null))
        assertNull(formatter.format(Log.WARN, event.tag, event.name, IOException("secret")))
    }
}

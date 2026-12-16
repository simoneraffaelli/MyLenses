package sr.app.mylenses.utils.log.tree.loggly

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.d
import sr.app.mylenses.utils.log.e
import sr.app.mylenses.utils.log.w
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LogglyDeliveryTest {
    @Test
    fun timberSendsOnlySanitizedWarningsAndErrors() {
        assertTrue(BuildConfig.LOGGLY_TOKEN.isEmpty())
        val requests = LinkedBlockingQueue<Request>()
        // Run the instrumented OkHttp call, intercepting it before any network access.
        val client = logglyClient("test-token").newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                requests.add(request)
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("{}".toResponseBody()).build()
            }
            .build()
        val tree = LogglyTree(client)
        Timber.plant(tree)
        try {
            d(LogEvent.APPCHECK_REFRESH)
            w(LogEvent.STORE_NETWORK, CancellationException())
            val error = IOException("private URL", IOException("private cause")).apply {
                addSuppressed(IOException("private SQL"))
            }
            w(LogEvent.STORE_NETWORK, error)
            val warning = payload(requireNotNull(requests.poll(5, TimeUnit.SECONDS)))
            assertEquals("WARN", warning["level"].asString)
            assertEquals("SRLog-STORE", warning["tag"].asString)
            assertEquals("STORE_NETWORK", warning["message"].asString)
            assertTrue(warning["stacktrace"].asString.contains("java.io.IOException"))
            assertTrue(warning["stacktrace"].asString.contains("LogglyDeliveryTest"))
            assertEquals(BuildConfig.VERSION_NAME, warning["additional-detail"].asJsonObject["app-version"].asString)

            e(LogEvent.LENSES_WRITE, IOException())
            val failure = payload(requireNotNull(requests.poll(5, TimeUnit.SECONDS)))
            assertEquals("ERROR", failure["level"].asString)
            assertEquals("LENSES_WRITE", failure["message"].asString)
        } finally {
            Timber.uproot(tree)
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun payload(request: Request): JsonObject {
        assertEquals("POST", request.method)
        assertEquals("https://logs-01.loggly.com/inputs/test-token/", request.url.toString())
        val body = requireNotNull(request.body)
        assertEquals("application/json; charset=utf-8", body.contentType().toString())
        val payload = Buffer().also { body.writeTo(it) }.readUtf8()
        assertFalse(payload.contains("private"))
        assertFalse(payload.contains("test-token"))
        return JsonParser.parseString(payload).asJsonObject
    }
}

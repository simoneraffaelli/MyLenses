package sr.app.mylenses.utils.data.curiosities

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentHttpClientTest {
    @Test
    fun onlyAValidatorIsSentAndDecompressedBytesAreLimited() = runBlocking {
        val tag = "\"cur-v2-7\""
        val client = ContentHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("GET", request.method)
            assertEquals("https://api.mylenses.app/v2/content/curiosities", request.url.toString())
            assertEquals(setOf("If-None-Match"), request.headers.names())
            assertEquals(tag, request.header("If-None-Match"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("ETag", tag)
                .body("a".repeat(MAX_BYTES + 1).toResponseBody()).build()
        }.build())
        assertEquals(Reply(200, tag, null), client.fetch(tag))
    }
}

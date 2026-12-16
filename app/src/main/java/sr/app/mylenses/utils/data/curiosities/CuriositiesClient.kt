package sr.app.mylenses.utils.data.curiosities

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class Reply(val status: Int, val etag: String?, val body: String? = null)

internal fun interface CuriositiesClient {
    suspend fun fetch(etag: String?): Reply
}

internal class ContentHttpClient(
    private val calls: Call.Factory = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) : CuriositiesClient {
    override suspend fun fetch(etag: String?): Reply = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder()
            .url("https://api.mylenses.app/v1/content/curiosities")
            .apply { if (etag != null) header("If-None-Match", etag) }
            .build()
        val call = calls.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        val body = if (it.code == 200) it.readBundle() else null
                        continuation.resume(Reply(it.code, it.header("ETag"), body))
                    }
                } catch (e: IOException) {
                    continuation.resumeWithException(e)
                }
            }
        })
    }

    private fun Response.readBundle(): String? {
        // Bound decompressed bytes even for chunked responses without Content-Length.
        val source = body.source()
        if (source.request(MAX_BYTES + 1L)) return null
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(source.readByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}

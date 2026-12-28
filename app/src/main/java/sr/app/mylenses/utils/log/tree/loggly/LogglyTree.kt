package sr.app.mylenses.utils.log.tree.loggly

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import sr.app.mylenses.utils.log.tree.loggly.formatters.json.LogglyJsonFormatter
import timber.log.Timber
import java.util.concurrent.TimeUnit

private val endpoint = "https://logs-01.loggly.com/inputs/".toHttpUrl()
private val json = "application/json; charset=utf-8".toMediaType()

// Firebase Performance instruments Call.enqueue. Keep the token out of both the original
// Call.request and the Response.request seen by callbacks, including on an HTTP error.
internal fun logglyClient(token: String): OkHttpClient {
    require(token.isNotBlank())
    val destination = endpoint.newBuilder().addPathSegment(token).addPathSegment("").build()
    return OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val outbound = original.newBuilder().url(destination).build()
            chain.proceed(outbound).newBuilder().request(original).build()
        }
        .build()
}

internal class LogglyTree(private val client: OkHttpClient) : Timber.Tree() {
    private val formatter = LogglyJsonFormatter()
    private val handler = LogglyCallback()

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val event = formatter.format(priority, tag, message, t) ?: return
        val request = Request.Builder().url(endpoint).post(event.toRequestBody(json)).build()
        client.newCall(request).enqueue(handler)
    }
}

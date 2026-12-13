package sr.app.mylenses.utils.log.tree.loggly

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import sr.app.mylenses.utils.log.tree.loggly.formatters.IFormatter
import sr.app.mylenses.utils.log.tree.loggly.formatters.LogglyStringFormatter
import timber.log.Timber

class LogglyTree(token: String, private val formatter: IFormatter = LogglyStringFormatter()) :
    Timber.Tree() {

    private val client = OkHttpClient.Builder().followRedirects(false).build()
    private val handler = LogglyCallback()
    private val endpoint = "https://logs-01.loggly.com/inputs/".toHttpUrl()
        .newBuilder()
        .addPathSegment(token)
        .build()

    internal fun createRequest(event: String): Request {
        return Request.Builder()
            .url(endpoint)
            .post(event.toRequestBody("text/plain; charset=utf-8".toMediaType()))
            .build()
    }

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val event = formatter.format(priority, tag, message, t) ?: return
        client.newCall(createRequest(event)).enqueue(handler)
    }
}

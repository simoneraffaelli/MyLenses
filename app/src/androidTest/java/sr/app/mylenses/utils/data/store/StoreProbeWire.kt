package sr.app.mylenses.utils.data.store

import android.os.SystemClock
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

// Fixed loopback over adb reverse. Never resolve a host or forward a token.
// The local harness supplies a synthetic credential and returns Store v1 replies.
internal class StoreProbeWire : Interceptor, AutoCloseable {
    private val socket = Socket().apply {
        tcpNoDelay = true
        soTimeout = 19000
        connect(InetSocketAddress("127.0.0.1", 18431), 3000)
    }
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    var bytes = 0L
    var roundTrip = 0L
    var pages = 0
    var conditional = 0
    val codes = mutableListOf<Int>()
    var markets = 0
    var filters = 0
    var searches = 0
    var batches = 0
    var anchors = 0
    var details = 0
    var comparisons = 0
    val offsets = mutableListOf<Int>()

    override fun close() = socket.close()

    private fun field(): ByteArray {
        val n = input.readInt()
        if (n !in 0..8_388_608) throw IOException("invalid local frame")
        return ByteArray(n).also { input.readFully(it) }
    }

    @Synchronized
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val path = req.url.encodedPath
        val contract = req.headers.values(STORE_CONTRACT_HEADER).singleOrNull()
        val availability = req.headers.values(STORE_AVAILABILITY_HEADER)
        if (!req.url.toString().startsWith(STORE_BASE_URL) || req.method != "GET" ||
            (availability.isNotEmpty() && availability.singleOrNull() != STORE_PRESUMED) ||
            req.headers.values("X-Firebase-AppCheck") != listOf("synthetic") || contract != STORE_CONTRACT
        ) throw IOException("out of scope")
        val tag = req.header("If-None-Match")
        if (tag != null) conditional++
        val payload = JSONObject().put("path", path + (req.url.encodedQuery?.let { "?$it" } ?: ""))
            .put("contract", contract).put("tag", tag ?: "")
            .put("availability", availability.singleOrNull()).toString().toByteArray()
        val start = SystemClock.elapsedRealtimeNanos()
        output.writeInt(payload.size)
        output.write(payload)
        output.flush()
        val meta = JSONObject(String(field(), Charsets.UTF_8))
        val data = field()
        // Never keep query text, catalog IDs, URLs or validator values in the report.
        when {
            path == "/v1/store/markets" -> markets++
            path == "/v1/store/filters" -> filters++
            path.endsWith("/offers") -> comparisons++
            path == "/v1/store/products" -> {
                pages++
                val keys = req.url.queryParameterNames
                when {
                    "ids" in keys -> batches++
                    "anchor" in keys -> anchors++
                    "q" in keys -> searches++
                    else -> offsets += req.url.queryParameter("offset")?.toInt() ?: 0
                }
            }
            path.startsWith("/v1/store/products/") -> details++
            else -> throw IOException("unexpected operation")
        }
        bytes += data.size
        roundTrip += SystemClock.elapsedRealtimeNanos() - start
        val code = meta.getInt("code")
        codes.add(code)
        val reply = Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
            .code(code).message("lab").body(data.toResponseBody())
        for (key in listOf(STORE_CONTRACT_HEADER, "X-Store-Ttl-Ms", "ETag", "Cache-Control", "Retry-After")) {
            if (meta.has(key)) reply.header(key, meta.getString(key))
        }
        return reply.build()
    }
}

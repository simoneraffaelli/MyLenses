package sr.app.mylenses.utils.log.tree.loggly

import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test

class LogglyTreeTest {
    @Test
    fun createsHttpsPostWithUnmodifiedUtf8Event() {
        val event = """{"message":"Lenti già inserite"}"""
        val request = LogglyTree("test-token").createRequest(event)
        val body = requireNotNull(request.body)
        val buffer = Buffer()
        body.writeTo(buffer)

        assertEquals("POST", request.method)
        assertEquals("https://logs-01.loggly.com/inputs/test-token", request.url.toString())
        assertEquals("text/plain; charset=utf-8", body.contentType().toString())
        assertEquals(event, buffer.readUtf8())
    }
}

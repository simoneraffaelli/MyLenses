package sr.app.mylenses.ui.home

import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Random

// Only the seed and two IDs are saved. The catalogue can grow without growing saved state.
internal fun curiosityOrder(ids: List<String>, seed: Long, previous: String?): List<String> {
    val order = ids.sorted().shuffled(kotlin.random.Random(seed)).toMutableList()
    if (order.size > 1 && order.first() == previous) {
        java.util.Collections.swap(order, 0, 1)
    }
    return order
}

internal suspend fun afterReadingInterval(advance: () -> Unit) {
    delay(60_000L)
    advance()
}

internal data class FactShape(
    val rotation: Float,
    val width: Float,
    val height: Float,
    val twist: Float,
    val taper: Float,
    val offset: Float,
    val lines: Int,
    val opacity: Float
)

// First 64 bits of SHA-256, big endian. Independent of text, position, locale and device.
internal fun factShape(id: String): FactShape {
    val bytes = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
    val random = Random(ByteBuffer.wrap(bytes).long)
    fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)
    return FactShape(
        rotation = between(-60f, 60f),
        width = between(0.39f, 0.46f),
        height = between(0.15f, 0.26f),
        twist = between(45f, 175f),
        taper = between(0.05f, 0.79f),
        offset = between(-0.15f, 0.15f),
        lines = 44 + random.nextInt(25),
        opacity = between(0.7f, 0.94f)
    )
}

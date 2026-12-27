package sr.app.mylenses.ui.motion

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal fun waveHeight(fraction: Float, u: Float, right: Boolean, layer: Int, frame: MotionFrame): Float {
    val y = 1f - fraction.coerceIn(0f, 1f)
    if (y == 0f || y == 1f) return y
    val amplitude = minOf(y, 1f - y, 0.23f)
    val ripple = 5 * sin(u * 2 * PI + (if (right) 1 else 0) + layer * 2 + frame.roll + frame.seconds * 1.4)
    val splash = 1.3 * frame.velocity * sin(3 * PI * u)
    val slope = frame.roll * (u - 0.5f) * 110f
    val edge = 6 * (2 * u - 1).pow(8)
    return (y + amplitude * ((slope + ripple + splash - layer * 9 - edge) / 82).toFloat()).coerceIn(0f, 1f)
}

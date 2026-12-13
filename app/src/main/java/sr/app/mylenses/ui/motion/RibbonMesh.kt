package sr.app.mylenses.ui.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val StartPhase = 0.46

internal data class RibbonPose(val degrees: Float, val width: Float, val height: Float)

// The rotation follows the prototype. Approximate the changing perspective with a
// per-ribbon stretch about its local axes to avoid tessellating 76 paths every tick.
internal fun ribbonPose(tilt: Double, turn: Double, seed: Double, frame: MotionFrame): RibbonPose {
    val time = StartPhase + frame.seconds * 0.455
    val phase = seed + time
    val roll = tilt + time * 0.34 + 0.32 * sin(phase) + frame.roll * 0.65
    val bend = cos(phase * 0.82) - cos((seed + StartPhase) * 0.82)
    val depth = sin(turn + seed)
    return RibbonPose(
        Math.toDegrees(roll).toFloat(),
        (1.0 + 0.04 * bend + 0.07 * depth * frame.roll).toFloat(),
        (1.0 - 0.12 * bend + 0.24 * depth * frame.pitch).toFloat()
    )
}

internal class RibbonMesh(turn: Double, seed: Double, scale: Float) {
    companion object {
        const val LINES = 19
        private const val SAMPLES = 76
        private val angles = DoubleArray(SAMPLES) { it * 2 * PI / SAMPLES }
        private val cosines = DoubleArray(SAMPLES) { cos(angles[it]) }
        private val sines = DoubleArray(SAMPLES) { sin(angles[it]) }
    }

    val paths = Array(LINES) { FloatArray(2 * SAMPLES) }

    init {
        val time = StartPhase
        val phase = seed + time
        val pitch = turn + 0.29 * cos(phase * 0.82)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val shift = 0.15 * sin(phase * 0.83)
        for (sample in 0 until SAMPLES) {
            val a = angles[sample]
            val ca = cosines[sample]
            val sa = sines[sample]
            val wave = 0.44 * sin(2 * a + phase) + 0.17 * cos(3 * a - time + seed)
            val spread = 0.32 + 0.23 * sin(a + time * 0.61 + seed)
            val first = wave + shift - spread
            val step = 2 * spread / (LINES - 1)
            val cs = cos(step)
            val ss = sin(step)
            var cb = cos(first)
            var sb = sin(first)
            var r = 99 + 6 * cos(3 * a + phase * 0.73 + seed) + 6 * sin(2 * a - phase)
            for (points in paths) {
                val x = r * ca * cb
                val y = r * sa * cb
                val z = r * sb
                val perspective = (1.04 + 0.0012 * (y * sp + z * cp)) * scale
                points[sample * 2] = (x * perspective).toFloat()
                points[sample * 2 + 1] = ((y * cp - z * sp) * perspective).toFloat()
                // Adjacent strands have a constant angular separation at this sample.
                val nextCos = cb * cs - sb * ss
                sb = sb * cs + cb * ss
                cb = nextCos
                r += 12.0 / (LINES - 1)
            }
        }
    }
}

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

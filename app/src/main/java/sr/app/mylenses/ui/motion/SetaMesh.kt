package sr.app.mylenses.ui.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Coordinates are in the mockup's 384-unit square, relative to its centre.
// One route per pair, sampled by distance so both lights round the same bends.
internal class SetaMesh(private val seed: Int) {
    private val streams = arrayOf(
        Stream(-0.85, 1, 0.28, 0.84, 2.1, seed + 241, 113),
        Stream(1.24, 1, 2.42, 0.88, 4.2, seed + 4017, 111),
        Stream(2.08, -1, 1.56, 1.02, 0.2, seed + 7289, 108),
        Stream(0.1, -1, -0.25, 0.57, 5.6, seed + 11993, 106),
        Stream(-2.2, 1, 0.94, 0.97, 3.8, seed + 16747, 103)
    )
    val trails = Array(streams.size * 2) { Trail(it) }
    private val points = Array(STEPS + 1) { Point() }

    fun update(frame: SetaFrame) {
        val s = frame.travel
        val yaw = 0.085 * sin(0.19 * frame.seconds) + frame.roll * 0.42
        val pitch = 0.07 * cos(0.22 * frame.seconds) + frame.pitch * 0.42
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cx = cos(pitch).toFloat()
        val sx = sin(pitch).toFloat()
        for (i in streams.indices) {
            val head = when (i) {
                0 -> 1288 + 105 * s + 16 * sin(0.54 * s)
                1 -> 1372 + 97 * s + 17 * sin(0.50 * s + 1.9)
                2 -> 1238 + 111 * s + 15 * sin(0.57 * s + 3.1)
                3 -> 1422 + 94 * s + 14 * sin(0.48 * s + 0.5)
                else -> 1152 + 102 * s + 18 * sin(0.42 * s + 4.4)
            }
            val gap = 333 + 43 * sin(s * (0.39 + 0.031 * i) + i * 2.31) + 19 * wander(s * 0.18, seed + 71 + i * 734)
            val route = streams[i]
            route.prepare(head)
            val tint = tint(i, frame.seconds)
            for (j in 0..1) {
                val start = if (j == 0) head else head - gap
                val length = if (j == 0) 366 + 13 * sin(0.42 * s + i) else 323 + 14 * cos(0.38 * s - 2.6 * i)
                route.sample(start, length, points)
                for (p in points) {
                    val x = p.x * cy + p.z * sy
                    val z = p.z * cy - p.x * sy
                    p.z = z * cx + p.y * sx
                    p.y = p.y * cx - z * sx
                    p.x = x
                }
                trails[2 * i + j].project(points, tint)
            }
        }
    }

    internal class Point {
        var x = 0f
        var y = 0f
        var z = 0f
        var width = 0f
    }

    // Two narrow textured strips per trail. The veil follows the sphere's
    // tangent plane, the luminous edge faces the viewer even when seen side-on.
    internal class Trail(val id: Int) {
        val veil = FloatArray((STEPS + 1) * 4)
        val light = FloatArray(veil.size)
        val colors = IntArray((STEPS + 1) * 2)
        private val leader = id % 2 == 0
        private val spread = if (leader) 0.79f else -0.73f * 0.79f
        private val power = 0.80f * strengths[id / 2] * if (leader) 0.92f else 0.78f
        var tipRadius = 0f
            private set

        fun project(points: Array<Point>, tint: Int) {
            for (i in points.indices) {
                val a = points[maxOf(0, i - 1)]
                val b = points[minOf(STEPS, i + 1)]
                val p = points[i]
                val u = a.x - b.x
                val v = a.y - b.y
                val w = a.z - b.z
                val x = p.y * w - p.z * v
                val y = p.z * u - p.x * w
                val z = p.x * v - p.y * u
                val k = 1.05f + p.z * PERSPECTIVE
                val span = spread * fan[i] * p.width / sqrt(x * x + y * y + z * z).coerceAtLeast(0.001f)
                val px = p.x * k
                val py = p.y * k
                val n = 4 * i
                veil[n] = px
                veil[n + 1] = py
                veil[n + 2] = px + (x * k + p.x * PERSPECTIVE * z) * span
                veil[n + 3] = py + (y * k + p.y * PERSPECTIVE * z) * span

                val depth = ((p.z + 110f) / 220f).coerceIn(0f, 1f)
                val face = depth * depth * (3 - 2 * depth)
                val gain = (if (leader) 0.9f else 0.801f) * (0.79f + 0.26f * face)
                // Let the back of the sphere recede at crossings.
                val alpha = (255 * power * (0.36f + 0.64f * face) * fade[i] + 0.5f).toInt()
                colors[2 * i] = (alpha shl 24) or tint
                colors[2 * i + 1] = colors[2 * i]
                if (i == 0) tipRadius = gain * 34

                val dx = u * k + p.x * PERSPECTIVE * w
                val dy = v * k + p.y * PERSPECTIVE * w
                val width = gain * taper[i] / sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                light[n] = px - dy * width
                light[n + 1] = py + dx * width
                light[n + 2] = px + dy * width
                light[n + 3] = py - dx * width
            }
        }
    }

    // Append only the new part of the curve. A fixed circular history covers
    // the largest gap plus a full tail, independent of how long Home stays open.
    private class Stream(
        val start: Double, val direction: Int, val bearing: Double, val tilt: Double,
        val phase: Double, val key: Int, val radius: Int
    ) {
        private val xs = FloatArray(HISTORY)
        private val ys = FloatArray(HISTORY)
        private val zs = FloatArray(HISTORY)
        private val widths = FloatArray(HISTORY)
        private val distances = DoubleArray(HISTORY)
        private var last = 0
        private var theta = 0.0

        init {
            generate(0)
        }

        private fun generate(index: Int) {
            val n = theta / (2 * PI)
            val a = start + direction * theta
            val sa = sin(a)
            val yaw = bearing + 0.21 * wander(0.68 * n, key) + 0.18 * sin(0.26 * theta + phase)
            val turn = tilt + 0.093 * wander(0.84 * n, key + 93) + 0.075 * sin(0.43 * theta + phase)
            val amplitude = 0.48 + 0.11 * wander(0.81 * n, key + 156)
            val wave = amplitude * sin(1.71 * theta + phase + 0.65 * wander(0.76 * n, key + 813)) +
                0.095 * sin(2.34 * theta + 0.7 * phase) + 0.12 * wander(1.41 * n, key + 324)
            // Fade out the bend at both ends of the long axis.
            val angle = turn + sa * sa * wave
            val r = radius + 2.6 * sin(1.58 * theta + phase) + 2.6 * wander(1.08 * n, key + 623)
            val x = r * cos(a)
            val y = r * sa * cos(angle)
            val cy = cos(yaw)
            val sy = sin(yaw)
            xs[index] = (x * cy - y * sy).toFloat()
            ys[index] = (x * sy + y * cy).toFloat()
            zs[index] = (r * sa * sin(angle)).toFloat()
            widths[index] = (0.87 + 0.17 * sin(1.25 * theta + phase) + 0.13 * wander(1.25 * n, key + 1527)).toFloat()
            theta += 0.017
        }

        fun prepare(head: Double) {
            while (distances[last] < head) {
                val next = (last + 1) and MASK
                generate(next)
                val dx = xs[next] - xs[last]
                val dy = ys[next] - ys[last]
                val dz = zs[next] - zs[last]
                distances[next] = distances[last] + sqrt(dx * dx + dy * dy + dz * dz)
                last = next
            }
        }

        fun sample(head: Double, length: Double, out: Array<Point>) {
            var lo = (last - 1) and MASK
            for (i in out.indices) {
                val d = head - length * i / STEPS
                while (distances[lo] > d && lo != last) lo = (lo - 1) and MASK
                val hi = (lo + 1) and MASK
                val f = ((d - distances[lo]) / (distances[hi] - distances[lo])).toFloat()
                val p = out[i]
                p.x = xs[lo] + (xs[hi] - xs[lo]) * f
                p.y = ys[lo] + (ys[hi] - ys[lo]) * f
                p.z = zs[lo] + (zs[hi] - zs[lo]) * f
                p.width = widths[lo] + (widths[hi] - widths[lo]) * f
            }
        }
    }

    companion object {
        const val STEPS = 80
        const val HALF_WIDTH = 12f
        private const val HISTORY = 1024
        private const val MASK = HISTORY - 1
        private const val PERSPECTIVE = 0.00113f
        private val strengths = floatArrayOf(1f, 0.93f, 0.87f, 0.76f, 0.69f)
        // Follow the original five highlights in a loop. Each pair starts in its
        // own colour and shares the same phase, including during touch impulses.
        private val palette = intArrayOf(0x55ecff, 0xa3e6ff, 0xbbabff, 0xedabff, 0x95c7ff)
        private val phases = intArrayOf(0, 3, 4, 2, 1)

        private fun tint(pair: Int, seconds: Double): Int {
            val position = (seconds / 4.5) % palette.size
            val step = position.toInt()
            val index = (phases[pair] + step) % palette.size
            val from = palette[index]
            val to = palette[(index + 1) % palette.size]
            val f = position - step
            val blend = f * f * (3 - 2 * f)
            fun channel(shift: Int): Int {
                val a = (from ushr shift) and 255
                val b = (to ushr shift) and 255
                return (a + (b - a) * blend + 0.5).toInt() shl shift
            }
            return channel(16) or channel(8) or 0xff
        }

        private val fan = FloatArray(STEPS + 1) { (1.9 + 39 * sin(PI * it / STEPS).pow(0.74)).toFloat() }
        private val fade = FloatArray(STEPS + 1) { (0.5 + 0.5 * cos(PI * (it / STEPS.toDouble()).pow(1.25))).toFloat() }
        private val taper = FloatArray(STEPS + 1) {
            val f = it.toFloat() / STEPS
            HALF_WIDTH * (0.57f + 0.43f * sqrt(1 - f)) * (1 + 0.58f * exp(-4 * f))
        }

        // Same 32-bit mixing and quintic interpolation as the Seta preview.
        private fun noise(i: Int): Double {
            var v = i * 0x45d9f3b
            v = (v xor (v ushr 16)) * 0x45d9f3b
            return ((v xor (v ushr 16)).toLong() and 0xffffffffL) / 4294967296.0
        }

        private fun wander(x: Double, key: Int): Double {
            val i = floor(x).toInt()
            val f = x - i
            val a = noise(i + key)
            val b = noise(i + key + 1)
            return 2 * (a + (b - a) * f * f * f * (10 + f * (-15 + 6 * f))) - 1
        }
    }
}

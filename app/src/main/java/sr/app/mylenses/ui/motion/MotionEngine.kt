package sr.app.mylenses.ui.motion

import sr.app.mylenses.utils.preferences.MotionPreferences
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sqrt

internal data class MotionPolicy(val scale: Float = 0f, val tilt: Boolean = false) {
    val enabled get() = scale > 0f
}

internal fun motionPolicy(saved: MotionPreferences?, scale: Float, visible: Boolean): MotionPolicy =
    if (saved?.animations == true && visible && scale.isFinite() && scale > 0f) {
        MotionPolicy(scale, saved.tilt)
    } else {
        MotionPolicy()
    }

internal data class Tilt(val x: Float = 0f, val y: Float = 0f)

// Both gravity and accelerometer report in the device's natural coordinate system.
// Use the first valid pitch as neutral, rejecting impacts, free fall and jitter.
internal class GravityFilter(private val accelerometer: Boolean) {
    private var rotation = -1
    private var neutral: Float? = null
    private var filtered = Tilt()
    private var delivered = Tilt()

    fun sample(x: Float, y: Float, z: Float, quarterTurns: Int): Tilt {
        val length = sqrt(x * x + y * y + z * z)
        if (length !in 6f..14f) return delivered
        if (rotation != quarterTurns) {
            neutral = null
            rotation = quarterTurns
            filtered = Tilt()
            delivered = Tilt()
        }
        val across = when (quarterTurns) {
            1 -> y
            2 -> -x
            3 -> -y
            else -> x
        }
        val angle = atan2(z, hypot(x, y))
        val origin = neutral ?: angle.also { neutral = it }
        val roll = (across / length * 1.36f).coerceIn(-0.8f, 0.8f)
        val pitch = ((origin - angle) * 1.6f).coerceIn(-0.75f, 0.75f)
        val weight = if (accelerometer) 0.16f else 0.32f
        filtered = Tilt(
            filtered.x + (roll - filtered.x) * weight,
            filtered.y + (pitch - filtered.y) * weight
        )
        if (abs(delivered.x - filtered.x) > 0.014f || abs(delivered.y - filtered.y) > 0.014f) {
            delivered = filtered
        }
        return delivered
    }
}

internal data class MotionFrame(
    val seconds: Float = 0f,
    val roll: Float = 0f,
    val pitch: Float = 0f,
    val velocity: Float = 0f
)

internal data class SetaFrame(
    val seconds: Double = 0.0,
    val travel: Double = 0.0,
    val roll: Float = 0f,
    val pitch: Float = 0f,
    val lift: Float = 0f
)

// Use Home's display clock. Only publish an Orb redraw at 30 Hz while drifting,
// up to 60 Hz during interaction. The time scale affects motion, never the cap.
internal class SetaMotion {
    private val x = MotionEngine.Spring(49f, 14f)
    private val y = MotionEngine.Spring(43f, 13f)
    private var seconds = 0.0
    private var travel = 0.0
    private var sinceTouch = 60.0
    private var budgetNanos = 0L

    fun press() {
        sinceTouch = 0.0
    }

    fun advance(nanos: Long, scale: Float, target: Tilt): SetaFrame? {
        val dt = (nanos * 1e-9 / scale).coerceIn(0.0, 0.095)
        // Slow the orbit and the breathing together. Keep touch and tilt responsive.
        val drift = dt * 0.60
        seconds += drift
        sinceTouch += dt
        val rise = if (sinceTouch < 5) exp(-1.65 * sinceTouch) else 0.0
        travel += drift * (1 + if (rise > 0) 0.50 * (rise - exp(-8 * sinceTouch)) else 0.0)
        var left = dt.toFloat()
        while (left > 0f) {
            val step = minOf(left, 0.012f)
            x.step(target.x, step)
            y.step(target.y, step)
            left -= step
        }
        val active = sinceTouch < 0.85 || abs(x.velocity) + abs(y.velocity) > 0.1f
        val interval = 1_000_000_000L / if (active) 60 else 30
        budgetNanos += nanos
        if (budgetNanos + 500_000L < interval) return null
        budgetNanos = (budgetNanos - interval).coerceIn(-500_000L, interval - 1)
        val lift = if (rise > 0) exp(-1.8 * sinceTouch) - exp(-9 * sinceTouch) else 0.0
        return SetaFrame(seconds, travel, x.position, y.position, lift.toFloat())
    }
}

// Only decorative coordinates live here. Neither lens state nor measured days are inputs.
internal class MotionEngine {
    var sensor = Tilt()
    private var finger: Tilt? = null
    private var seconds = 0f
    private val x = Spring(148f, 14f)
    private val y = Spring(120f, 13f)
    val target get() = finger ?: sensor

    fun touch(horizontal: Float, vertical: Float) {
        finger = Tilt(horizontal.coerceIn(-0.84f, 0.84f), vertical.coerceIn(-0.8f, 0.8f))
    }

    fun release() {
        finger = null
    }

    fun advance(deltaSeconds: Float): MotionFrame {
        // Bound long frames and integrate in small steps so resuming never kicks the liquid.
        val elapsed = deltaSeconds.coerceIn(0f, 0.095f)
        seconds += elapsed
        var left = elapsed
        while (left > 0f) {
            val step = minOf(left, 0.016f)
            x.step(target.x, step)
            y.step(target.y, step)
            left -= step
        }
        return MotionFrame(seconds, x.position, y.position, x.velocity.coerceIn(-5f, 5f))
    }

    internal class Spring(private val stiffness: Float, private val damping: Float) {
        var velocity = 0f
        var position = 0f

        private fun moving(target: Float) = abs(target - position) > 0.0008f || abs(velocity) > 0.01f

        fun step(target: Float, dt: Float) {
            if (!moving(target)) {
                position = target
                velocity = 0f
                return
            }
            velocity += ((target - position) * stiffness - damping * velocity) * dt
            position += velocity * dt
        }
    }
}

package sr.app.mylenses.ui.motion

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.preferences.MotionPreferences
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
class MotionEngineTest {
    @Test
    fun reducedMotionLoadingAndCoveredWindowsAreStatic() {
        val saved = MotionPreferences(tilt = true)
        assertEquals(MotionPolicy(), motionPolicy(null, 1f, true))
        assertEquals(MotionPolicy(), motionPolicy(saved, 0f, true))
        assertEquals(MotionPolicy(), motionPolicy(saved, 1f, false))
        assertEquals(MotionPolicy(), motionPolicy(saved.copy(animations = false), 1f, true))
        assertEquals(MotionPolicy(2f, true), motionPolicy(saved, 2f, true))
        assertEquals(MotionPolicy(1f, false), motionPolicy(MotionPreferences(), 1f, true))
    }

    @Test
    fun rotationDampingAndInvalidReadingsDoNotCauseSpikes() {
        val idle = GravityFilter(false)
        repeat(50) { assertEquals(Tilt(), idle.sample(0.01f, 9.81f, 0f, 0)) }
        // Compare first samples from the same initial conditions after each display rotation.
        val filter = GravityFilter(false)
        val right = filter.sample(5f, 8f, 0f, 0)
        assertTrue(right.x in 0.1f..0.4f)
        assertEquals(right, filter.sample(0f, 0f, 0f, 0))
        assertEquals(right, filter.sample(50f, 0f, 0f, 0))
        assertEquals(right, filter.sample(Float.NaN, 0f, 0f, 0))
        assertEquals(right, filter.sample(8f, 5f, 0f, 1))
        assertEquals(-right.x, filter.sample(5f, 8f, 0f, 2).x, 0.0001f)
        assertEquals(-right.x, filter.sample(8f, 5f, 0f, 3).x, 0.0001f)
        assertTrue(GravityFilter(true).sample(5f, 8f, 0f, 0).x < right.x)
        assertTrue(filter.sample(0f, 7f, 7f, 3).y < 0f)
    }

    @Test
    fun touchWinsAndReleaseReturnsToTheLatestPhoneOrientation() {
        val engine = MotionEngine()
        engine.touch(2f, -2f, true)
        engine.sensor = Tilt(-0.45f, 0.24f)
        repeat(150) { engine.advance(0.016f) }
        val held = engine.advance(0.016f)
        assertEquals(0.84f, held.roll, 0.001f)
        assertEquals(-0.8f, held.pitch, 0.001f)
        engine.release()
        val first = engine.advance(0.016f)
        assertTrue(first.roll > engine.sensor.x && first.roll < held.roll)
        repeat(150) { engine.advance(0.016f) }
        val settled = engine.advance(0.016f)
        assertEquals(engine.sensor.x, settled.roll, 0.001f)
        assertEquals(engine.sensor.y, settled.pitch, 0.001f)
        assertTrue(engine.advance(10f).seconds - settled.seconds < 0.1f)
    }

    @Test
    fun emptyAndFullGaugesStayExactAndTheWavesRemainBounded() {
        for (frame in listOf(MotionFrame(), MotionFrame(4f, -1.1f, 0.6f, -5f), MotionFrame(20f, 1.1f, 0f, 5f))) {
            for (p in 0..36) for (layer in 0..1) for (side in listOf(true, false)) {
                val u = p / 36f
                assertEquals(1f, waveHeight(0f, u, side, layer, frame), 0f)
                assertEquals(0f, waveHeight(1f, u, side, layer, frame), 0f)
                for (value in listOf(1f / 365, 0.5f, 364f / 365)) {
                    assertTrue(waveHeight(value, u, side, layer, frame) in 0f..1f)
                }
            }
        }
        val moving = MotionFrame(1f, 0.65f)
        assertTrue(waveHeight(0.5f, 0f, false, 0, moving) < waveHeight(0.5f, 1f, false, 0, moving))
    }

    @Test
    fun cachedFabricMatchesInitialProjectionAndStaysInsideTexture() {
        for ((turn, seed) in listOf(0.74 to 2.1, 0.96 to 4.2, 1.44 to 0.2, 1.82 to 5.6)) {
            val mesh = RibbonMesh(turn, seed, 1f)
            val time = 0.46
            val phase = seed + time
            val pitch = turn + 0.29 * cos(phase * 0.82)
            for (line in mesh.paths.indices) {
                val path = mesh.paths[line]
                assertTrue(path.all { it.isFinite() && abs(it) < 148f })
                val w = 2.0 * line / (mesh.paths.size - 1) - 1.0
                val wave = 0.44 * sin(phase) + 0.17 * cos(seed - time)
                val bend = wave + 0.15 * sin(phase * 0.83) + w * (0.32 + 0.23 * sin(time * 0.61 + seed))
                val r = 105 + 6 * cos(phase * 0.73 + seed) - 6 * sin(phase) + w * 6
                val z = r * sin(bend)
                val factor = 1.04 + 0.0012 * z * cos(pitch)
                assertEquals(r * cos(bend) * factor, path[0].toDouble(), 0.0001)
                assertEquals(-z * sin(pitch) * factor, path[1].toDouble(), 0.0001)
            }
            val initial = ribbonPose(0.4, turn, seed, MotionFrame())
            assertEquals(1f, initial.width, 0f)
            assertEquals(1f, initial.height, 0f)
            for (t in 0..50) {
                val frame = MotionFrame(t.toFloat(), -1f, 1f)
                val pose = ribbonPose(0.4, turn, seed, frame)
                assertTrue(pose.width in 0.8f..1.2f && pose.height in 0.5f..1.5f)
                val angle = 0.4 + (time + t * 0.455) * 0.34 + 0.32 * sin(phase + t * 0.455) - 0.65
                assertEquals(Math.toDegrees(angle), pose.degrees.toDouble(), 0.0001)
            }
        }
    }

    @Test
    fun oneListenerForThreeDrawingsAndNoneAfterTwentyPauseCycles() = runTest {
        val motion = HomeMotion()
        var listeners = 0
        var ticks = 0
        val source = TiltSource { deliver ->
            listeners++
            deliver(Tilt(0.5f, 0f))
            val stop: () -> Unit = { listeners-- }
            stop
        }
        val clock: suspend () -> Long = {
            delay(16)
            ticks++
            testScheduler.currentTime * 1_000_000L
        }
        val policy = MotionPolicy(1f, tilt = true)
        motion.run(policy, source, clock)
        assertEquals(0, ticks)
        Artwork.entries.forEach { motion.visible(it, true) }
        motion.run(MotionPolicy(), source, clock)
        assertEquals(0, ticks)
        repeat(20) {
            val before = motion.frame
            val job = launch { motion.run(policy, source, clock) }
            advanceTimeBy(200)
            assertEquals(1, listeners)
            assertTrue(motion.frame.roll > 0f)
            assertEquals(0.176f, motion.frame.seconds - before.seconds, 0.0001f)
            val paused = motion.frame
            job.cancelAndJoin()
            assertEquals(0, listeners)
            val stopped = ticks
            advanceTimeBy(60_000)
            assertEquals(stopped, ticks)
            assertEquals(paused, motion.frame)
        }
        val running = launch { motion.run(policy, source, clock) }
        runCurrent()
        motion.visible(Artwork.Orb, false)
        advanceTimeBy(100)
        assertEquals(1, listeners)
        motion.visible(Artwork.Left, false)
        motion.visible(Artwork.Right, false)
        advanceTimeBy(100)
        assertTrue(running.isCompleted)
        assertEquals(0, listeners)
    }

    @Test
    fun idleAndTouchFollowEveryDisplayFrameEvenWithoutASensor() = runTest {
        val motion = HomeMotion()
        motion.visible(Artwork.Orb, true)
        var calls = 0
        var attempts = 0
        val runner = launch {
            motion.run(MotionPolicy(1f, true), TiltSource { attempts++; null }) {
                delay(8)
                calls++
                testScheduler.currentTime * 1_000_000L
            }
        }
        advanceTimeBy(1001)
        assertEquals(125, calls)
        assertEquals(0.992f, motion.frame.seconds, 0.0001f)
        motion.touch(0.75f, 0.2f, true)
        advanceTimeBy(1000)
        assertEquals(250, calls)
        assertEquals(1.992f, motion.frame.seconds, 0.0001f)
        assertTrue(motion.frame.roll > 0.6f)
        assertEquals(1, attempts)
        motion.release()
        runner.cancelAndJoin()
    }
}

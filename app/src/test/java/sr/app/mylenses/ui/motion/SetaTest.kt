package sr.app.mylenses.ui.motion

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SetaTest {
    @Test
    fun allFivePairsMatchTheSeededPreviewAfterWrappingTheHistory() {
        // Projected samples from Seta at 0 and 30 s, before the final canvas rotation.
        val mesh = SetaMesh(26361)
        mesh.update(SetaFrame())
        val buffers = mesh.trails.map { it.veil }
        assertEquals(10, buffers.size)
        assertEquals(-79.10261f, buffers[0][0], 0.01f)
        assertEquals(-32.83583f, buffers[0][1], 0.01f)
        mesh.update(SetaFrame(30.0, 30.0))
        val expected = floatArrayOf(
            -1.85781f, -37.68154f, 24.19086f, 60.12842f, 95.94837f, -25.68757f, 74.24896f, -91.31883f,
            -49.10409f, -20.13051f, 36.63524f, 52.84539f, 111.20337f, 21.39435f, -34.76188f, -83.22723f,
            -80.06699f, -47.54997f, -35.85314f, -0.28595f
        )
        for ((i, trail) in mesh.trails.withIndex()) {
            assertSame(buffers[i], trail.veil)
            val n = 4 * (i % 3) * 27
            assertEquals(expected[2 * i], trail.veil[n], 0.01f)
            assertEquals(expected[2 * i + 1], trail.veil[n + 1], 0.01f)
            assertEquals(0, trail.colors.last() ushr 24)
        }
    }

    @Test
    fun trajectoriesVaryWithSeedAndStayContinuousAtFullTilt() {
        val mesh = SetaMesh(42)
        val other = SetaMesh(43)
        mesh.update(SetaFrame())
        other.update(SetaFrame())
        assertNotEquals(mesh.trails[0].veil[0], other.trails[0].veil[0])
        val lastX = FloatArray(10)
        val lastY = FloatArray(10)
        for (i in 0..600) {
            val t = 12.0 + i / 30.0
            mesh.update(SetaFrame(t, t, 0.84f, -0.8f))
            for (trail in mesh.trails) {
                assertTrue(trail.light.all { it in -160f..160f })
                assertTrue(trail.veil.all { it in -180f..180f })
                val x = trail.veil[0]
                val y = trail.veil[1]
                if (i > 0) {
                    assertEquals(lastX[trail.id], x, 6f)
                    assertEquals(lastY[trail.id], y, 6f)
                }
                lastX[trail.id] = x
                lastY[trail.id] = y
            }
        }
    }

    @Test
    fun pairsDriftThroughTheOriginalHighlightsWithoutFlashingAtTheLoop() {
        val mesh = SetaMesh(26361)
        val initial = listOf(0x55ecff, 0xedabff, 0x95c7ff, 0xbbabff, 0xa3e6ff)
        fun tint(id: Int) = mesh.trails[id].colors[0] and 0xffffff
        val seen = List(5) { mutableSetOf<Int>() }
        val previous = initial.toMutableList()
        var peakAlpha = 0
        for (tick in 0..1125) {
            val seconds = tick * 0.02
            mesh.update(SetaFrame(seconds, seconds))
            for (pair in initial.indices) {
                val color = tint(pair * 2)
                assertEquals(color, tint(pair * 2 + 1))
                assertEquals(255, color and 255)
                for (shift in listOf(16, 8)) {
                    val channel = (color ushr shift) and 255
                    assertTrue(abs(((previous[pair] ushr shift) and 255) - channel) <= 1)
                }
                previous[pair] = color
                if (tick % 225 == 0) seen[pair].add(color)
            }
            for (trail in mesh.trails) {
                peakAlpha = maxOf(peakAlpha, trail.colors.maxOf { it ushr 24 })
            }
        }
        // 80% opacity on the foremost leader (0.92 gain), rounded to 8 bits.
        assertEquals(188, peakAlpha)
        assertEquals(initial, previous)
        for (colors in seen) assertEquals(initial.toSet(), colors)
    }

    @Test
    fun refreshRateDoesNotSpeedUpSetaOrMultiplyIdleDraws() {
        for (hz in listOf(60, 90, 120, 144)) {
            val motion = SetaMotion()
            val dt = 1_000_000_000L / hz
            val idle = List(hz) { motion.advance(dt, 1f, Tilt()) }.filterNotNull()
            assertEquals(30, idle.size)
            assertEquals(0.60, idle.last().travel, 0.001)
            motion.press()
            val touch = List(hz / 2) { motion.advance(dt, 1f, Tilt(0.5f)) }.filterNotNull()
            assertEquals(30, touch.size)
            assertTrue(touch.last().roll in 0.35f..0.51f)
            assertTrue(touch.last().lift > 0f)
            assertTrue(touch.last().travel > touch.last().seconds)
            assertEquals(0.90, touch.last().seconds, 0.001)
        }
    }

    @Test
    fun hiddenOrbFreezesEvenWhenLiquidStillMovesAndResumesWithoutCatchUp() = runTest {
        val home = HomeMotion()
        home.visible(Artwork.Orb, true)
        home.visible(Artwork.Left, true)
        var saved = SetaFrame()
        var ticks = 0
        home.run(MotionPolicy(2f), TiltSource { null }) {
            delay(10)
            when (++ticks) {
                42 -> {
                    saved = home.orbFrame
                    assertEquals(0.12, saved.seconds, 0.001)
                    home.visible(Artwork.Orb, false)
                }
                142 -> {
                    assertSame(saved, home.orbFrame)
                    assertTrue(home.frame.seconds > 0.69f)
                    home.visible(Artwork.Orb, true)
                }
                152 -> Artwork.entries.forEach { home.visible(it, false) }
            }
            ticks * 10_000_000L
        }
        assertEquals(0.15, home.orbFrame.seconds, 0.001)
    }
}

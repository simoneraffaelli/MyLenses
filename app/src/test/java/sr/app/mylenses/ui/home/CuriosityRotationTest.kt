package sr.app.mylenses.ui.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.lang.toCuriosities

class CuriosityRotationTest {
    @Test
    fun translationAndReorderingKeepTheSameShapesAndAllowNewContent() {
        val en = linkedMapOf("cur-2" to "Second", "store" to "Shop", "cur-1" to "First", "cur-empty" to " ")
        val it = linkedMapOf("cur-1" to "Primo", "cur-2" to "Secondo", "cur-100" to "Nuovo")
        val shapes = en.toCuriosities().associate { it.id to factShape(it.id) }
        assertEquals(setOf("cur-1", "cur-2"), shapes.keys)
        val updated = it.toCuriosities().associate { fact -> fact.id to factShape(fact.id) }
        assertEquals(shapes, updated.filterKeys { key -> key in shapes })
        assertEquals(3, updated.size)
        val samples = (1..100).map { factShape("cur-" + it) }
        assertEquals(100, samples.distinct().size)
        assertTrue(samples.all { it.lines in 44..68 && it.opacity in 0.7f..0.94f })
    }

    @Test
    fun shuffledCyclesHaveNoImmediateRepeatsEvenWhenTheListIsReordered() {
        assertTrue(curiosityOrder(emptyList(), 7, null).isEmpty())
        assertEquals(listOf("only"), curiosityOrder(listOf("only"), 7, "only"))
        for (size in listOf(2, 9, 100)) {
            val ids = List(size) { "cur-" + it }
            var last: String? = null
            repeat(50) { cycle ->
                val order = curiosityOrder(ids, cycle.toLong(), last)
                assertEquals(ids.toSet(), order.toSet())
                assertEquals(size, order.size)
                assertTrue(order.first() != last)
                assertEquals(order, curiosityOrder(ids.reversed(), cycle.toLong(), last))
                last = order.last()
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cancellingRotationLeavesOtherCallbacksAloneAndRestartWaitsAFullMinute() = runTest {
        var ticks = 0
        var unrelated = 0
        launch { delay(60_000L); unrelated++ }
        val timer = launch { afterReadingInterval { ticks++ } }
        advanceTimeBy(59_999L)
        timer.cancel()
        launch { afterReadingInterval { ticks++ } }
        advanceTimeBy(59_999L)
        assertEquals(1, unrelated)
        assertEquals(0, ticks)
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, ticks)
    }
}

package sr.app.mylenses.ui.shop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct

class FavoriteFormatsTest {
    private val saved = FavoriteFormat("aria", "Aria Daily", "Luma", StoreFormat(30, 2))

    @Test
    fun onlyTheSameProductPackAndBoxCountCanOpenAComparison() {
        val option = StoreOption(30, 2, 1, 0)
        val current = StoreProduct("aria", "Aria Daily Plus", "Luma", listOf(option))
        assertEquals(Comparison("aria", current.name, saved.format), saved.resolve(listOf(current)))
        assertNull(saved.resolve(emptyList()))
        assertNull(saved.resolve(listOf(current.copy(id = "other-aria"))))
        assertNull(saved.resolve(listOf(current.copy(options = listOf(option.copy(pack = 60, boxes = 1))))))
        assertNull(saved.resolve(listOf(current.copy(options = listOf(option.copy(boxes = 1))))))
    }

    @Test
    fun searchIsLocalAndTheLinkedFavoriteComesFirst() {
        val other = saved.copy(format = StoreFormat(90, 1))
        val data = FavoriteList(listOf(other, saved), linked = saved)
        assertEquals(listOf(saved, other), data.filter("  DAILY   luma "))
        assertEquals(emptyList<FavoriteFormat>(), data.filter("toric"))
    }

    @Test
    fun hintRequiresExplicitLinkAndAtMostTwoIndividualLenses() {
        val data = FavoriteList(listOf(saved))
        assertNull(data.lowStock(0))
        val linked = data.copy(linked = saved)
        for (n in listOf(null, -1, 3, 10)) assertNull(linked.lowStock(n))
        for (n in 0..2) assertEquals(saved, linked.lowStock(n))
    }
}

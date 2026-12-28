package sr.app.mylenses.ui.shop

import org.junit.Assert.assertEquals
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreOption

class ShopFormatLabelTest {
    private val first = StoreOption(30, 1, 1, 0, "00000000-0000-4000-8000-000000000001", emptyList())
    private val second = first.copy(formatId = "00000000-0000-4000-8000-000000000002")
    private val large = first.copy(pack = 90, formatId = "00000000-0000-4000-8000-000000000003")

    @Test
    fun labelsDistinguishSameSizeFormatsIndependentlyOfQuantityAndRank() {
        val double = first.copy(boxes = 2)
        val options = listOf(second, large, first, double)
        assertEquals(" · 1/2", first.format.packSuffix(options))
        assertEquals(" · 1/2", double.format.packSuffix(options.reversed()))
        assertEquals(" · 2/2", second.format.packSuffix(options))
        assertEquals("", large.format.packSuffix(options))
        assertEquals("", first.format.packSuffix(listOf(first, double)))
    }
}

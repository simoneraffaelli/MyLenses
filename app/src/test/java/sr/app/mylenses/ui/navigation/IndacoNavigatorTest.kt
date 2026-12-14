package sr.app.mylenses.ui.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sr.app.mylenses.ui.bindEditor
import sr.app.mylenses.utils.data.enums.Type

class IndacoNavigatorTest {
    private val stack = mutableListOf<NavKey>(Route.Home)
    private val nav = IndacoNavigator(stack)

    @Test
    fun tabsAreRootsAndOnlyExplicitSelectionReturnsToHome() {
        repeat(15) {
            nav.select(Tab.Stats)
            nav.select(Tab.Shop)
            nav.select(Tab.Shop)
            assertEquals(listOf(Route.Home, Route.Shop), stack)
            nav.add()
            val add = nav.current as Route.Add
            assertEquals(Tab.Shop, nav.tab)
            nav.select(Tab.Home)
            nav.add()
            nav.stocks()
            nav.settings()
            nav.edit(12, Type.Left)
            assertEquals(listOf(Route.Home, Route.Shop, add), stack)
            nav.close(add)
            nav.close(add)
            assertEquals(Route.Shop, nav.current)
            nav.close(Route.Shop)
            assertEquals(Route.Shop, nav.current)
            nav.select(Tab.Stats)
            nav.close(Route.Stats)
            assertEquals(Route.Stats, nav.current)
            nav.select(Tab.Home)
            nav.close(Route.Home)
            assertEquals(listOf(Route.Home), stack)
        }
    }

    @Test
    fun settingsHidesTabsAndBlocksOtherEntries() {
        nav.settings()
        assertNull(nav.tab)
        nav.select(Tab.Stats)
        nav.settings()
        nav.add()
        nav.stocks()
        assertEquals(listOf(Route.Home, Route.Settings), stack)
        nav.close(Route.Settings)
        assertEquals(Tab.Home, nav.tab)
    }

    @Test
    fun aReopenedSheetRejectsDelayedDismissalsFromTheOldSession() {
        for (show in listOf(nav::stocks, nav::add, { nav.edit(7L, Type.Right) })) {
            show()
            val old = nav.current as Route.Sheet
            nav.close(old)
            show()
            val next = nav.current as Route.Sheet
            assertNotEquals(old.session, next.session)
            nav.close(old)
            assertEquals(next, nav.current)
            nav.close(next)
        }
    }

    @Test
    fun editsCannotBecomeAdditionsAndRestoredFieldsSurviveBinding() {
        nav.edit(0L, Type.Left)
        nav.edit(-1L, Type.Right)
        nav.edit(13L, Type.Undefined)
        assertEquals(listOf(Route.Home), stack)
        nav.edit(13L, Type.Right)
        val edit = nav.current as Route.Edit
        assertEquals(true, edit.right)
        val restored = SavedStateHandle(mapOf("pairId" to 13L, "Right.day" to "2026-12-10"))
        restored.bindEditor(edit)
        assertEquals(13L, restored.get<Long>("pairId"))
        assertEquals("2026-12-10", restored.get<String>("Right.day"))
        fun id(route: Route.Editor) = SavedStateHandle().apply { bindEditor(route) }.get<Long>("pairId")
        assertEquals(13L, id(edit))
        assertEquals(-1L, id(edit.copy(pairId = 0)))
        assertEquals(0L, id(Route.Add("new")))
        restored.bindEditor(edit.copy(pairId = 25L))
        assertEquals(-1L, restored.get<Long>("pairId"))
    }
}

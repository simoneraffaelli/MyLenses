package sr.app.mylenses.ui.navigation

import androidx.annotation.Keep
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import sr.app.mylenses.utils.data.enums.Type
import java.util.UUID

// Keep the names stable for Android's reflective NavKey restoration, including minified builds.
internal sealed interface Route : NavKey {
    @Keep @Serializable data object Home : Route
    @Keep @Serializable data object Stats : Route
    @Keep @Serializable data object Shop : Route
    @Keep @Serializable data object Settings : Route

    // A session survives recreation, but a second visit must never inherit the old draft.
    sealed interface Sheet : Route {
        val session: String
    }

    sealed interface Editor : Sheet

    @Keep @Serializable data class Stocks(override val session: String) : Sheet
    @Keep @Serializable data class Add(override val session: String) : Editor
    @Keep @Serializable data class Edit(
        override val session: String, val pairId: Long, val right: Boolean
    ) : Editor
}

internal val Route.tab: Tab?
    get() = when (this) {
        Route.Home -> Tab.Home
        Route.Stats -> Tab.Stats
        Route.Shop -> Tab.Shop
        else -> null
    }

internal class IndacoNavigator(private val stack: MutableList<NavKey>) {
    val current get() = stack.last() as Route
    val tab get() = if (current is Route.Sheet) (stack[stack.lastIndex - 1] as Route).tab else current.tab

    fun select(to: Tab) {
        val from = current.tab ?: return
        if (from == to) return
        if (from != Tab.Home) stack.removeAt(stack.lastIndex)
        when (to) {
            Tab.Home -> Unit
            Tab.Stats -> stack.add(Route.Stats)
            Tab.Shop -> stack.add(Route.Shop)
        }
    }

    fun settings() {
        if (current == Route.Home) stack.add(Route.Settings)
    }

    fun stocks() {
        if (current == Route.Home) stack.add(Route.Stocks(session()))
    }

    fun add() {
        if (current.tab != null) stack.add(Route.Add(session()))
    }

    fun edit(pairId: Long, eye: Type) {
        if (current == Route.Home && pairId > 0 && eye != Type.Undefined) {
            stack.add(Route.Edit(session(), pairId, eye == Type.Right))
        }
    }

    // Ignore duplicate or delayed callbacks, including those from a previous sheet.
    fun close(expected: Route) {
        if (expected.tab == null && stack.size > 1 && current == expected) stack.removeAt(stack.lastIndex)
    }

    private fun session() = UUID.randomUUID().toString()
}

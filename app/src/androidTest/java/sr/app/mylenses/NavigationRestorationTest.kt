package sr.app.mylenses

import android.os.Bundle
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.ui.navigation.Route

@RunWith(AndroidJUnit4::class)
class NavigationRestorationTest {
    @get:Rule
    val compose = createComposeRule(ComposeUiTestConfig())

    @Test
    fun oldTasksDoNotRecreateFragmentWindowsOverCompose() {
        val old = Bundle().apply { putBundle("android:support:fragments", Bundle()) }
        assertNull(composeHostState(old))
        assertNull(composeHostState(null))
        val current = Bundle().apply { putBoolean("sr.app.mylenses.composeHost", true) }
        assertSame(current, composeHostState(current))
    }

    @Test
    fun savedNavigationRebuildsTheStackIncludingTheEditorSessionAndEye() {
        val restoration = StateRestorationTester(compose)
        lateinit var stack: MutableList<NavKey>
        restoration.setContent {
            stack = rememberNavBackStack(Route.Home)
        }
        val scenarios = listOf(
            listOf(Route.Stats),
            listOf(Route.Shop, Route.Add("new")),
            listOf(Route.Edit("existing", 42L, right = true)),
            listOf(Route.Stocks("quantity")),
            listOf(Route.Settings)
        )
        for (scenario in scenarios) {
            val before = compose.runOnIdle {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                stack.addAll(scenario)
                stack
            }
            restoration.emulateSavedInstanceStateRestore()
            compose.runOnIdle {
                assertNotSame(before, stack)
                assertEquals(listOf(Route.Home) + scenario, stack.toList())
            }
        }
    }
}

package sr.app.mylenses.utils.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiPreferencesTest {
    @Test
    fun themeSurvivesReopeningTheStoreAndUnknownValuesFollowTheSystem() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = context.preferencesDataStoreFile("ui-test")
        file.delete()
        try {
            val expected = listOf(AppTheme.SYSTEM, AppTheme.DARK, AppTheme.LIGHT, AppTheme.SYSTEM)
            for ((index, selection) in expected.withIndex()) {
                val job = Job()
                val store = PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + job), produceFile = { file }
                )
                try {
                    val preferences = UiPreferences(store)
                    assertEquals(selection, preferences.readTheme())
                    val switches = preferences.switches.first()
                    assertEquals(index % 2 == 0, switches.autoRotateCuriosities)
                    preferences.setAutoRotateCuriosities(index % 2 != 0)
                    assertEquals(MotionPreferences(index != 1, index == 1 || index == 2), switches.motion)
                    preferences.setAnimations(index != 0)
                    preferences.setTilt(index < 2)
                    val next = expected.getOrNull(index + 1)
                    if (next != null) {
                        preferences.setTheme(next)
                    } else {
                        store.edit { it[stringPreferencesKey("theme")] = "unknown" }
                        assertEquals(AppTheme.SYSTEM, preferences.readTheme())
                    }
                } finally {
                    job.cancelAndJoin()
                }
            }
        } finally {
            file.delete()
        }
    }
}

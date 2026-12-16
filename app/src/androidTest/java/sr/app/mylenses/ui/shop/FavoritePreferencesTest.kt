package sr.app.mylenses.ui.shop

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.store.StoreFormat
import java.io.File

@RunWith(AndroidJUnit4::class)
class FavoritePreferencesTest {
    @Test
    fun reopeningKeepsExactFormatsAndRemovingOnlyTheLinkedOneStopsStockReminders() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("test-formats-", ".preferences_pb", context.cacheDir)
        file.delete()
        val a = FavoriteFormat("aria", "Aria Daily", "Luma", StoreFormat(30, 1))
        val b = a.copy(format = StoreFormat(30, 2))
        try {
            for (pass in 1..2) {
                val job = Job()
                val store = PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(job + Dispatchers.IO), produceFile = { file }
                )
                try {
                    val prefs = FavoritePreferences(store)
                    if (pass == 1) {
                        prefs.save(a, true)
                        prefs.save(b, true)
                        prefs.save(a, true)
                        assertNull(prefs.state.first().linked)
                        prefs.link(a, true)
                        prefs.link(b, true)
                    } else {
                        assertEquals(setOf(a, b), prefs.state.first().entries.toSet())
                        assertEquals(b, prefs.state.first().linked)
                        prefs.link(b, false)
                        assertNull(prefs.state.first().linked)
                        prefs.link(b, true)
                        prefs.save(a, false)
                        assertEquals(b, prefs.state.first().linked)
                        prefs.save(b, false)
                        prefs.link(b, true)
                        assertEquals(FavoriteList(), prefs.state.first())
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

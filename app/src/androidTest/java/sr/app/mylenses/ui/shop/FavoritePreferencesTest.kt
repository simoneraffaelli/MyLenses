package sr.app.mylenses.ui.shop

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.store.StoreFormat
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FavoritePreferencesTest {
    private fun identifier(seed: String) = UUID.nameUUIDFromBytes(seed.toByteArray()).toString()
    private val a = FavoriteFormat(identifier("aria"), "Aria Daily", "Luma", StoreFormat(30, 1, identifier("aria/30")))

    // Run in separate processes only on the dedicated synthetic v2 installation after updating its APK.
    @Test
    fun verifyIsolatedUpgrade() = runBlocking<Unit> {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("upgradeAction")
        assumeTrue("Requires an isolated v2 installation", mode != null)
        val expected = requireNotNull(args.getString("expectedStocks")).toInt()
        val root = InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir
        val old = root.resolve("shop-favorites.preferences_pb")
        val snapshot = old.readBytes()
        assertTrue(snapshot.isNotEmpty())
        val stocks = RepositoryManager.lensesRepository.stocks
        assertEquals(expected, stocks.first())
        when (mode) {
            "verify" -> assertEquals(FavoriteList(), shopFavorites.state.first())
            "save", "reopen" -> {
                if (mode == "save") {
                    assertEquals(FavoriteList(), shopFavorites.state.first())
                    shopFavorites.save(a, true)
                    shopFavorites.link(a, true)
                }
                val state = shopFavorites.state.first()
                assertEquals(FavoriteList(listOf(a), a), state)
                assertEquals(if (expected in 0..2) a else null, state.lowStock(stocks.first()))
                assertTrue(root.resolve(FAVORITES_FILE).isFile)
            }
            else -> error("Unknown upgrade test mode")
        }
        assertEquals(expected, stocks.first())
        assertArrayEquals(snapshot, old.readBytes())
    }

    @Test
    fun reopeningKeepsExactFormatsAndRemovingOnlyTheLinkedOneStopsStockReminders() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("test-formats-", ".preferences_pb", context.cacheDir)
        file.delete()
        val b = a.copy(format = a.format.copy(boxes = 2))
        val c = a.copy(format = a.format.copy(formatId = identifier("aria/other-30")))
        assertEquals("shop-favorites-v3-IT.preferences_pb", FAVORITES_FILE)
        try {
            for (pass in 1..2) {
                val job = Job()
                val store = PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(job + Dispatchers.IO), produceFile = { file }
                )
                try {
                    val prefs = FavoritePreferences(store)
                    if (pass == 1) {
                        // Even a syntactically valid v3 row is unusable under beta or foreign-market keys.
                        store.edit {
                            for (scope in listOf("IT", "v3-PL")) {
                                it[stringSetPreferencesKey("formats-$scope")] = setOf(Json.encodeToString(a))
                                it[stringPreferencesKey("linked-$scope")] = a.key
                            }
                        }
                        assertEquals(FavoriteList(), prefs.state.first())
                        prefs.save(a, true)
                        prefs.save(b, true)
                        prefs.save(c, true)
                        prefs.save(a, true)
                        assertNull(prefs.state.first().linked)
                        prefs.link(a, true)
                        prefs.link(b, true)
                    } else {
                        assertEquals(setOf(a, b, c), prefs.state.first().entries.toSet())
                        prefs.save(c, false)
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
                        val preserved = store.data.first()
                        assertEquals(setOf(Json.encodeToString(a)), preserved[stringSetPreferencesKey("formats-IT")])
                        assertEquals(a.key, preserved[stringPreferencesKey("linked-IT")])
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

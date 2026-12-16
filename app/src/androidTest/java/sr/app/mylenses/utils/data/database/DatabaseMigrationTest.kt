package sr.app.mylenses.utils.data.database

import android.content.Context
import androidx.core.content.edit
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.joda.time.DateTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.preferences.*

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val name = "migration-test"
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, AppDatabase::class.java)

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
        context.deleteSharedPreferences(name)
    }

    private fun seed(version: Int) {
        helper.createDatabase(name, version).use { db ->
            db.execSQL("INSERT INTO lens VALUES (1, 0, 7, 1000, 2000), (2, 1, 14, 1100, 2000)")
            db.execSQL("INSERT INTO lens VALUES (3, 0, 7, 3000, NULL), (4, 1, 31, 4000, NULL)")
            db.execSQL("INSERT INTO lens_pair VALUES (1, 0, 1, 2), (2, 1, 3, 4)")
            db.execSQL("INSERT INTO resources VALUES ('it.json', 'test-url', 'lang', 50, 60)")
        }
        preferences.edit(commit = true) {
            putInt(stocksKey, 9)
            putInt(lastLeftLensDurationKey, 7)
            putInt(lastRightLensDurationKey, 7)
        }
    }

    private inline fun withDatabase(block: (AppDatabase) -> Unit) {
        val database = AppDatabase.buildDatabase(context, name, name)
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    @Test
    fun versionOneMatchesVersionOneHundred() {
        seed(1)
        helper.runMigrationsAndValidate(name, 100, true, migration1To100).use { db ->
            db.query("SELECT COUNT(*) FROM lens").use {
                assertTrue(it.moveToFirst())
                assertEquals(4, it.getInt(0))
            }
        }
    }

    @Test
    fun upgradeFrom102PreservesClosingInstantsAndPinsOnlyClosedDays() {
        helper.createDatabase(name, 102).use { db ->
            db.execSQL(
                """INSERT INTO lens (id, type, duration, init_date, end_date, init_day, reminder_muted)
                    VALUES (1, 0, 120, 1000, 2000, '1970-01-01', 1),
                           (2, 1, 31, 3000, NULL, '1970-01-01', 0)"""
            )
        }
        helper.runMigrationsAndValidate(name, 103, true, migration102To103).use { db ->
            db.query("SELECT end_day, end_date, reminder_muted, duration FROM lens ORDER BY id").use {
                assertTrue(it.moveToFirst())
                assertEquals(DateTime(2000L).toLocalDate().toString(), it.getString(0))
                assertEquals(2000L, it.getLong(1))
                assertEquals(1, it.getInt(2))
                assertEquals(120, it.getInt(3))
                assertTrue(it.moveToNext())
                assertTrue(it.isNull(0))
            }
        }
    }

    @Test
    fun upgradeFromOneHundredAndOnePreservesStateAndStartsUnmuted() = runBlocking {
        seed(101)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use {
            it.execSQL("INSERT INTO lens_state VALUES (1, 5, 7, 31)")
        }
        withDatabase { database ->
            val dao = database.lensesDao()
            val active = requireNotNull(dao.getActiveLensPair())
            assertEquals(5, dao.getLensState().stocks)
            assertEquals(2L, active.pair.id)
            assertEquals(3000L, active.leftLens.initDate.millis)
            assertEquals(active.leftLens.initDate.toLocalDate().toString(), active.leftLens.initDay)
            assertFalse(active.leftLens.reminderMuted)
            assertFalse(active.rightLens.reminderMuted)
            assertNull(active.leftLens.remindedOn)
            assertNull(active.rightLens.remindedOn)
        }
    }

    @Test
    fun upgradeFromOne() = runBlocking {
        seed(1)
        verifyUpgrade()
    }

    @Test
    fun upgradeFromOneHundred() = runBlocking {
        seed(100)
        verifyUpgrade()
    }

    @Test
    fun upgradeFrom103DropsOnlyTheDictionaryIndex() {
        helper.createDatabase(name, 103).use { db ->
            db.execSQL("INSERT INTO resources VALUES ('it.json', 'url', 'lang', 50, 60)")
            db.execSQL("INSERT INTO lens_state VALUES (1, 8, 120, 31)")
            db.execSQL("""INSERT INTO lens (id,type,duration,init_date,init_day,reminder_muted,reminded_on)
                VALUES (1,0,120,1000,'1970-01-01',1,'1970-01-02')""")
        }
        helper.runMigrationsAndValidate(name, 104, true, migration103To104).use { db ->
            db.query("SELECT stocks, left_duration FROM lens_state").use {
                assertTrue(it.moveToFirst())
                assertEquals(8, it.getInt(0))
                assertEquals(120, it.getInt(1))
            }
            db.query("SELECT reminder_muted, reminded_on FROM lens").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
                assertEquals("1970-01-02", it.getString(1))
            }
        }
    }

    private suspend fun verifyUpgrade() {
        withDatabase { database ->
            val dao = database.lensesDao()
            val active = requireNotNull(dao.getActiveLensPair())
            assertEquals(2L, active.pair.id)
            assertEquals(3L, active.leftLens.id)
            assertEquals(4L, active.rightLens.id)
            assertEquals(3000L, active.leftLens.initDate.millis)
            assertEquals(4000L, active.rightLens.initDate.millis)
            assertNull(active.leftLens.endDate)
            assertNull(active.rightLens.endDate)
            val state = dao.getLensState()
            assertEquals(9, state.stocks)
            assertEquals(Duration.weekly, state.leftDuration)
            assertEquals(Duration.monthly, state.rightDuration)

            val db = database.openHelper.readableDatabase
            assertEquals(104, db.version)
            db.query("SELECT id, init_date, end_date FROM lens WHERE id IN (1, 2) ORDER BY id").use {
                assertEquals(2, it.count)
                assertTrue(it.moveToFirst())
                assertEquals(1000L, it.getLong(1))
                assertEquals(2000L, it.getLong(2))
                assertTrue(it.moveToNext())
                assertEquals(1100L, it.getLong(1))
                assertEquals(2000L, it.getLong(2))
            }
            db.query("SELECT * FROM lens_pair WHERE id = 1 AND is_active = 0 AND left_lens_id = 1 AND right_lens_id = 2").use {
                assertEquals(1, it.count)
            }
            db.query("SELECT name FROM sqlite_master WHERE name='resources'").use {
                assertEquals(0, it.count)
            }
        }
        assertFalse(preferences.contains(stocksKey))
        assertFalse(preferences.contains(lastLeftLensDurationKey))
        assertFalse(preferences.contains(lastRightLensDurationKey))
    }

    @Test
    fun retryAfterRoomCommitNeverOverwritesNewStock() = runBlocking {
        preferences.edit(commit = true) {
            putInt(stocksKey, 10)
            putInt(lastLeftLensDurationKey, 14)
            putInt(lastRightLensDurationKey, 31)
        }
        withDatabase {
            val state = it.lensesDao().getLensState()
            assertEquals(10, state.stocks)
            assertEquals(Duration.biWeekly, state.leftDuration)
            assertEquals(Duration.monthly, state.rightDuration)
            it.lensesDao().setStocks(6)
        }
        // Simulate process death before the old keys were removed from disk.
        preferences.edit(commit = true) { putInt(stocksKey, 10) }
        withDatabase { assertEquals(6, it.lensesDao().getLensState().stocks) }
        assertFalse(preferences.contains(stocksKey))
    }

    @Test
    fun unknownVersionOneIsRejectedWithoutDeletingData() {
        seed(1)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use {
            it.execSQL("UPDATE room_master_table SET identity_hash = 'older-development-schema'")
        }
        withDatabase { database ->
            assertThrows(IllegalStateException::class.java) { database.openHelper.writableDatabase }
        }
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            assertEquals(1, db.version)
            db.rawQuery("SELECT COUNT(*) FROM lens", null).use {
                assertTrue(it.moveToFirst())
                assertEquals(4, it.getInt(0))
            }
        }
        assertEquals(9, preferences.getInt(stocksKey, -1))
    }
}

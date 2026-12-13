package sr.app.mylenses.utils.data.database

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.joda.time.DateTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.repository.LensesRepository

@RunWith(AndroidJUnit4::class)
class LensTransactionsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "lens-transaction-test"
    private val database = AppDatabase.buildDatabase(context, name, name)
    private val dao = database.lensesDao()
    private val repository = LensesRepository(dao)
    private val db get() = database.openHelper.writableDatabase

    @After
    fun cleanUp() {
        database.close()
        context.deleteDatabase(name)
        context.deleteSharedPreferences(name)
    }

    private fun pair(id: Long = 0, left: Duration = Duration.weekly, right: Duration = Duration.monthly) =
        LensPair(
            Lens(Type.Left, left, DateTime(3000L)),
            Lens(Type.Right, right, DateTime(4000L)),
            isActive = true,
            id = id
        )

    @Test
    fun addEditReplaceAndDeactivateAlwaysReadCurrentPair() = runBlocking {
        assertNull(repository.getActiveLensPair())
        repository.setStocks(3)
        repository.addPair(pair())
        val first = requireNotNull(repository.getActiveLensPair())
        assertEquals(1, dao.getLensState().stocks)
        assertEquals(Duration.weekly to Duration.monthly, repository.lastDurations())

        val edit = pair(first.id, Duration.biWeekly, Duration.quarterly)
        assertTrue(repository.editActivePair(edit))
        assertEquals(Duration.biWeekly, repository.getActiveLensPair()?.leftLens?.duration)
        assertEquals(Duration.quarterly, repository.getActiveLensPair()?.rightLens?.duration)
        assertEquals(Duration.biWeekly to Duration.quarterly, repository.lastDurations())
        assertEquals(1, dao.getLensState().stocks)

        repository.addPair(pair())
        val second = requireNotNull(repository.getActiveLensPair())
        assertNotEquals(first.id, second.id)
        assertEquals(0, dao.getLensState().stocks)
        assertFalse(repository.editActivePair(edit))
        assertFalse(repository.deactivateActiveLenses(first.id))
        assertEquals(Duration.weekly to Duration.monthly, repository.lastDurations())
        db.query("SELECT COUNT(*) FROM lens_pair WHERE is_active = 1").use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
        }

        assertTrue(repository.deactivateActiveLenses(second.id))
        assertFalse(repository.deactivateActiveLenses())
        assertNull(repository.getActiveLensPair())
        db.query("SELECT COUNT(*) FROM lens WHERE end_date IS NOT NULL").use {
            assertTrue(it.moveToFirst())
            assertEquals(4, it.getInt(0))
        }
    }

    @Test
    fun editingTheRightEyePreservesTheLeftOpeningInstantAndMuteAfterTravel() = runBlocking {
        repository.addPair(pair())
        val active = requireNotNull(dao.getActiveLensPair())
        dao.muteReminders(listOf(active.leftLens.id))
        // Simulate a change of time zone where the recorded day is now tomorrow.
        val opening = active.leftLens.initDate.plusDays(1).toLocalDate().toString()
        db.execSQL("UPDATE lens SET init_day = ? WHERE id = ?", arrayOf<Any?>(opening, active.leftLens.id))
        val before = requireNotNull(repository.getActiveLensPair())
        val right = Lens(Type.Right, Duration.annual, before.rightLens.initDate)
        assertTrue(repository.editActivePair(LensPair(before.leftLens, right, true, before.id)))
        val left = requireNotNull(dao.getActiveLensPair()).leftLens
        assertEquals(active.leftLens.initDate.millis, left.initDate.millis)
        assertEquals(opening, left.initDay)
        assertEquals(before.leftLens.expirationDate, left.map().expirationDate)
        assertTrue(left.reminderMuted)
    }

    @Test
    fun addChecksTheOriginalHistoryInsideTheStockTransaction() = runBlocking {
        repository.setStocks(8)
        val before = repository.latestPairId()
        assertTrue(repository.addPair(pair(), before))
        assertFalse(repository.addPair(pair(), before))
        assertTrue(repository.deactivateActiveLenses())
        assertFalse(repository.addPair(pair(), before))
        assertEquals(6, dao.getLensState().stocks)
        assertNull(repository.getActiveLensPair())
        assertTrue(repository.addPair(pair(), repository.latestPairId()))
        assertEquals(4, dao.getLensState().stocks)
    }

    @Test
    fun historyUsesActualWearIncludingBothWindowBoundaries() = runBlocking {
        val today = DateTime(2026, 12, 12, 12, 0).toLocalDate()
        val first = today.minusDays(89)
        fun insert(id: Int, duration: Int, start: String, end: String?) {
            db.execSQL(
                """INSERT INTO lens (id, type, duration, init_date, end_date, init_day, end_day)
                   VALUES (?, 0, ?, ?, ?, ?, ?)""",
                arrayOf<Any?>(id, duration, id * 1000L, end?.let { 9000L }, start, end)
            )
        }
        insert(1, 365, "2026-01-01", "2026-01-02")
        insert(2, 7, "2026-08-01", "2026-12-11")
        insert(3, 31, "2027-01-01", null)
        insert(4, 14, "2026-08-01", first.toString())
        insert(5, 120, "2026-08-01", first.minusDays(1).toString())
        insert(6, 60, today.toString(), null)
        insert(7, 180, "2026-03-01", null)
        val history = repository.historyBetween(first, today).first()
        assertEquals(listOf(7, 14, 60, 180), history.map { it.duration.days })
    }

    @Test
    fun stockObserversReceiveManualAndAutomaticUpdates() = runBlocking {
        val values = Channel<Int>(Channel.UNLIMITED)
        val observer = launch { repository.stocks.collect { values.send(it) } }
        try {
            withTimeout(10000) {
                assertEquals(0, values.receive())
                repository.setStocks(8)
                assertEquals(8, values.receive())
                repository.addPair(pair())
                assertEquals(6, values.receive())
                repository.setStocks(0)
                assertEquals(0, values.receive())
            }
        } finally {
            observer.cancelAndJoin()
        }
    }

    @Test
    fun reminderFailureAfterCommitDoesNotTurnAnInsertIntoARetry() = runBlocking {
        val failingReminders = LensesRepository(dao) { error("reminders unavailable") }
        failingReminders.setStocks(8)
        failingReminders.addPair(pair())
        assertNotNull(failingReminders.getActiveLensPair())
        assertEquals(6, dao.getLensState().stocks)
    }

    @Test
    fun interruptedEditRollsBackLeftLens() = runBlocking {
        verifyRollback("UPDATE ON lens WHEN NEW.type = 1") { id ->
            repository.editActivePair(pair(id, Duration.annual, Duration.biWeekly))
        }
    }

    @Test
    fun interruptedDeactivationRollsBackEndDates() = runBlocking {
        verifyRollback("UPDATE ON lens_pair") { repository.deactivateActiveLenses(it) }
    }

    @Test
    fun interruptedStockUpdateRollsBackWholeReplacement() = runBlocking {
        verifyRollback("UPDATE ON lens_state") {
            repository.addPair(pair(left = Duration.annual))
        }
    }

    private suspend fun verifyRollback(trigger: String, operation: suspend (Long) -> Unit) {
        repository.setStocks(10)
        repository.addPair(pair())
        val id = requireNotNull(repository.getActiveLensPair()).id
        db.execSQL("CREATE TRIGGER interrupt BEFORE $trigger BEGIN SELECT RAISE(ABORT, 'interrupted'); END")
        try {
            operation(id)
            fail("Expected the trigger to interrupt the write")
        } catch (failure: SQLiteException) {
            assertTrue(failure.message.orEmpty().contains("interrupted"))
        }
        val active = requireNotNull(repository.getActiveLensPair())
        assertEquals(id, active.id)
        assertEquals(Duration.weekly, active.leftLens.duration)
        assertEquals(Duration.monthly, active.rightLens.duration)
        assertNull(active.leftLens.endDate)
        assertNull(active.rightLens.endDate)
        assertEquals(8, dao.getLensState().stocks)
        assertEquals(Duration.weekly to Duration.monthly, repository.lastDurations())
        db.query("SELECT COUNT(*) FROM lens").use {
            assertTrue(it.moveToFirst())
            assertEquals(2, it.getInt(0))
        }
    }
}

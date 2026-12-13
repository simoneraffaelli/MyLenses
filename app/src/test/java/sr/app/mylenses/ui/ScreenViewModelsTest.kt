package sr.app.mylenses.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sr.app.mylenses.ui.addnewlenses.LensEditorViewModel
import sr.app.mylenses.ui.addnewlenses.OpeningDays
import sr.app.mylenses.ui.addnewlenses.pickerDay
import sr.app.mylenses.ui.addnewlenses.pickerMillis
import sr.app.mylenses.ui.charts.ChartsViewModel
import sr.app.mylenses.ui.home.HomeViewModel
import sr.app.mylenses.ui.settings.SettingsViewModel
import sr.app.mylenses.ui.stocks.StocksViewModel
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.repository.LensStore
import java.io.IOException
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class ScreenViewModelsTest {
    private val now = DateTime(2026, 12, 20, 18, 30)
    private val store = FakeStore()
    private val models = mutableListOf<ViewModel>()

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun cleanUp() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun <T : ViewModel> T.track() = also { models.add(it) }

    private fun editor(handle: SavedStateHandle = SavedStateHandle()) =
        LensEditorViewModel(store, handle) { now }.track()

    private fun pair(id: Long) = LensPair(
        Lens(Type.Left, Duration.weekly, now.minusDays(1)),
        Lens(Type.Right, Duration.monthly, now.minusDays(2)),
        isActive = true, id = id
    )

    @Test
    fun homeObservesRemovalOfTheDisplayedPairWithoutChangingStocks() = runTest {
        val home = HomeViewModel(store).track()
        store.activePair.value = pair(12)
        store.stocks.value = 9
        runCurrent()
        assertEquals(9, home.uiState.value.stocks)
        assertEquals(12L, home.uiState.value.pair?.id)
        val edit = editor(SavedStateHandle(mapOf("pairId" to 12L)))
        runCurrent()
        edit.requestRemoval()
        edit.confirmRemoval()
        edit.confirmRemoval()
        runCurrent()
        assertEquals(listOf(12L), store.closed)
        assertNull(home.uiState.value.pair)
        assertEquals(9, home.uiState.value.stocks)
    }

    @Test
    fun removalNeedsAnExistingPairAndExplicitConfirmationAndCanBeCancelled() = runTest {
        store.activePair.value = pair(3)
        val add = editor()
        val edit = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        add.requestRemoval()
        add.confirmRemoval()
        assertFalse(add.uiState.value.confirmingRemoval)
        edit.confirmRemoval()
        edit.selectDuration(Type.Right, Duration.annual)
        val draft = edit.uiState.value
        edit.requestRemoval()
        edit.save()
        edit.selectDuration(Type.Right, Duration.weekly)
        edit.cancelRemoval()
        edit.confirmRemoval()
        runCurrent()
        assertEquals(draft, edit.uiState.value)
        assertTrue(store.edited.isEmpty())
        assertTrue(store.closed.isEmpty())
    }

    @Test
    fun removalRetriesAfterIoAndSharesTheWriteLockWithSave() = runTest {
        store.activePair.value = pair(3)
        val edit = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        edit.selectDuration(Type.Left, Duration.annual)
        edit.requestRemoval()
        store.fail = true
        edit.confirmRemoval()
        runCurrent()
        assertTrue(edit.uiState.value.failed)
        assertTrue(edit.uiState.value.confirmingRemoval)
        assertEquals(Duration.annual, edit.uiState.value.left?.duration)
        store.fail = false
        store.gate = CompletableDeferred()
        edit.confirmRemoval()
        runCurrent()
        assertTrue(edit.uiState.value.saving)
        edit.cancelRemoval()
        edit.save()
        edit.confirmRemoval()
        assertTrue(edit.uiState.value.confirmingRemoval)
        store.gate?.complete(Unit)
        runCurrent()
        assertTrue(edit.uiState.value.saved)
        assertEquals(listOf(3L), store.closed)
        assertTrue(store.edited.isEmpty())
    }

    @Test
    fun replacementDuringConfirmationCannotBeRemovedOrOverwritten() = runTest {
        store.activePair.value = pair(3)
        val edit = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        edit.requestRemoval()
        store.activePair.value = pair(4)
        edit.confirmRemoval()
        runCurrent()
        assertTrue(edit.uiState.value.stale)
        assertFalse(edit.uiState.value.confirmingRemoval)
        edit.save()
        edit.requestRemoval()
        edit.confirmRemoval()
        runCurrent()
        assertTrue(store.closed.isEmpty())
        assertTrue(store.edited.isEmpty())
        assertEquals(4L, store.activePair.value?.id)
    }

    @Test
    fun draftRestoresEachEyeAndAnExplicitNewSessionStartsFresh() = runTest {
        val handle = SavedStateHandle()
        val add = editor(handle)
        runCurrent()
        assertEquals(Duration.biWeekly, add.uiState.value.left?.duration)
        assertEquals(Duration.monthly, add.uiState.value.right?.duration)
        add.selectDuration(Type.Left, Duration.annual)
        add.selectDuration(Type.Right, Duration.weekly)
        add.selectDay(Type.Left, LocalDate(2026, 12, 11))
        add.selectDay(Type.Right, LocalDate(2026, 12, 19))
        val restored = editor(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val fresh = editor()
        runCurrent()
        assertEquals(add.uiState.value, restored.uiState.value)
        assertEquals(Duration.biWeekly, fresh.uiState.value.left?.duration)
        assertTrue(store.added.isEmpty())
        restored.save()
        restored.save()
        runCurrent()
        restored.save()
        runCurrent()
        val saved = store.added.single()
        assertEquals(Duration.annual, saved.leftLens.duration)
        assertEquals(Duration.weekly, saved.rightLens.duration)
        assertEquals(11, saved.leftLens.initDate.dayOfMonth)
        assertEquals(19, saved.rightLens.initDate.dayOfMonth)
        assertTrue(restored.uiState.value.saved)
    }

    @Test
    fun pickerIncludesTodayAcrossDaylightSavingChanges() {
        val rome = DateTimeZone.forID("Europe/Rome")
        val dates = listOf(
            DateTime(2026, 3, 29, 12, 0, rome),
            DateTime(2026, 10, 25, 12, 0, rome),
            DateTime(2026, 11, 1, 12, 0, DateTimeZone.forID("America/New_York")),
            DateTime(2028, 2, 29, 23, 55, DateTimeZone.forID("Asia/Tokyo")),
            DateTime(2027, 1, 1, 0, 5, rome)
        )
        for (current in dates) {
            val today = current.toLocalDate()
            val first = LocalDate(current.year - 1, 1, 1)
            val days = OpeningDays(today, first, today.minusDays(1))
            assertEquals(today, days.dayAt(0))
            assertEquals(today.minusDays(1), days.dayAt(days.selectedIndex))
            assertEquals(first, days.dayAt(days.size - 1))
            assertEquals(today, pickerDay(today.pickerMillis()))
            assertEquals(0, DateTime(today.pickerMillis(), DateTimeZone.UTC).millisOfDay)
            val travelled = OpeningDays(today, first, today.plusDays(1))
            assertEquals(today.plusDays(1), travelled.dayAt(travelled.selectedIndex))
            assertFalse(travelled.selectable(today.plusDays(1)))
            assertTrue(travelled.selectable(today))
            assertFalse(travelled.selectable(first.minusDays(1)))
        }
    }

    @Test
    fun calendarChangesAtMidnightWithoutARoomUpdate() = runTest {
        val start = now.withTime(23, 59, 59, 900)
        val days = calendarDays { start.plus(testScheduler.currentTime) }.take(2).toList()
        assertEquals(listOf(start.toLocalDate(), start.plusDays(1).toLocalDate()), days)
        assertEquals(100L, testScheduler.currentTime)
    }

    @Test
    fun editorRejectsFutureSelectionsAndBoundsOldDrafts() = runTest {
        val today = now.toLocalDate()
        val add = editor(SavedStateHandle(mapOf("Left.day" to today.plusDays(7).toString())))
        runCurrent()
        assertEquals(today, add.uiState.value.left?.start?.toLocalDate())
        add.selectDay(Type.Right, today.minusDays(2))
        add.selectDay(Type.Right, today.plusDays(1))
        add.save()
        runCurrent()
        assertEquals(today.minusDays(2), store.added.single().rightLens.initDate.toLocalDate())
    }

    @Test
    fun rollingTheClockBackRequiresASecondSaveWithCorrectedDays() = runTest {
        var clock = now
        val add = LensEditorViewModel(store, SavedStateHandle()) { clock }.track()
        runCurrent()
        clock = clock.minusDays(1)
        add.save()
        runCurrent()
        assertTrue(add.uiState.value.failed)
        assertTrue(store.added.isEmpty())
        assertEquals(clock.toLocalDate(), add.uiState.value.left?.start?.toLocalDate())
        assertEquals(clock.toLocalDate(), add.uiState.value.right?.start?.toLocalDate())
        add.save()
        runCurrent()
        assertEquals(clock.toLocalDate(), store.added.single().leftLens.initDate.toLocalDate())
    }

    @Test
    fun addSnapshotTakenBeforeCommitCannotBeSubmittedAgainAfterRestore() = runTest {
        val handle = SavedStateHandle()
        val add = editor(handle)
        runCurrent()
        store.gate = CompletableDeferred()
        add.save()
        runCurrent()
        val snapshot = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        store.gate?.complete(Unit)
        runCurrent()
        val restored = editor(snapshot)
        runCurrent()
        assertTrue(restored.uiState.value.stale)
        restored.save()
        runCurrent()
        assertEquals(1, store.added.size)
    }

    @Test
    fun failedSaveRetainsSelectionAndRetryCannotSubmitTwice() = runTest {
        val add = editor()
        runCurrent()
        add.selectDuration(Type.Right, Duration.quarterly)
        store.fail = true
        add.save()
        runCurrent()
        assertTrue(add.uiState.value.failed)
        assertEquals(Duration.quarterly, add.uiState.value.right?.duration)
        store.fail = false
        store.gate = CompletableDeferred()
        add.save()
        runCurrent()
        assertTrue(add.uiState.value.saving)
        add.save()
        store.gate?.complete(Unit)
        runCurrent()
        assertEquals(Duration.quarterly, store.added.single().rightLens.duration)
        assertTrue(add.uiState.value.saved)
    }

    @Test
    fun editorRejectsAReplacedPairAtLoadAndAtSave() = runTest {
        store.activePair.value = pair(3)
        val edit = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        assertEquals(19, edit.uiState.value.left?.start?.dayOfMonth)
        store.activePair.value = pair(4)
        edit.save()
        val reopened = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        assertTrue(edit.uiState.value.stale)
        assertTrue(reopened.uiState.value.stale)
        assertTrue(store.edited.isEmpty())
        assertTrue(store.added.isEmpty())
    }

    @Test
    fun editKeepsTheOriginalIdAndUntouchedEye() = runTest {
        val original = pair(3)
        store.activePair.value = original
        val edit = editor(SavedStateHandle(mapOf("pairId" to 3L)))
        runCurrent()
        edit.selectDuration(Type.Right, Duration.semiAnnual)
        edit.save()
        edit.save()
        runCurrent()
        val saved = store.edited.single()
        assertEquals(3L, saved.id)
        assertEquals(original.leftLens.initDate, saved.leftLens.initDate)
        assertEquals(Duration.semiAnnual, saved.rightLens.duration)
        assertTrue(store.added.isEmpty())
    }

    @Test
    fun editingTheOtherEyePreservesAStoredDayAheadOfTheLocalClock() = runTest {
        val original = Lens(Type.Left, Duration.weekly, now.plusDays(1))
        store.activePair.value = LensPair(original, pair(3).rightLens, isActive = true, id = 3)
        val handle = SavedStateHandle(mapOf("pairId" to 3L))
        val edit = editor(handle)
        runCurrent()
        edit.selectDay(Type.Left, now.plusDays(2).toLocalDate())
        edit.selectDuration(Type.Right, Duration.annual)
        val restored = editor(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        runCurrent()
        restored.save()
        runCurrent()
        val saved = store.edited.single()
        assertEquals(original.initDate, saved.leftLens.initDate)
        assertEquals(original.expirationDate, saved.leftLens.expirationDate)
        assertEquals(Duration.annual, saved.rightLens.duration)
    }

    @Test
    fun invalidStockDraftSurvivesUpdatesAndOnlyResetClearsStock() = runTest {
        val handle = SavedStateHandle()
        val stocks = StocksViewModel(store, handle).track()
        runCurrent()
        for (invalid in listOf("-2", "9999999999999", "")) {
            stocks.edit(invalid)
            stocks.save()
            assertNull(stocks.uiState.value.value)
        }
        store.stocks.value = 17
        val restored = StocksViewModel(store, handle).track()
        runCurrent()
        assertEquals("", restored.uiState.value.draft)
        assertTrue(store.stockWrites.isEmpty())
        restored.reset()
        restored.reset()
        runCurrent()
        assertEquals(listOf(0), store.stockWrites)
    }

    @Test
    fun stockDraftSurvivesAStoreUpdateAndPendingSaveIgnoresFurtherActions() = runTest {
        val handle = SavedStateHandle()
        val stocks = StocksViewModel(store, handle).track()
        runCurrent()
        stocks.edit("8")
        store.stocks.value = 12
        runCurrent()
        assertEquals(12, stocks.uiState.value.stocks)
        assertEquals("8", stocks.uiState.value.draft)
        val restored = StocksViewModel(store, handle).track()
        runCurrent()
        assertEquals(8, restored.uiState.value.value)
        val gate = CompletableDeferred<Unit>()
        store.gate = gate
        restored.save()
        runCurrent()
        assertTrue(restored.uiState.value.saving)
        restored.edit("1")
        restored.reset()
        restored.save()
        assertEquals("8", restored.uiState.value.draft)
        assertTrue(store.stockWrites.isEmpty())
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(8), store.stockWrites)
        assertTrue(restored.uiState.value.saved)
    }

    @Test
    fun stockErrorPreservesTheTypedValue() = runTest {
        val stocks = StocksViewModel(store, SavedStateHandle()).track()
        runCurrent()
        stocks.edit("24")
        store.fail = true
        stocks.save()
        runCurrent()
        assertTrue(stocks.uiState.value.failed)
        assertEquals("24", stocks.uiState.value.draft)
        store.fail = false
        stocks.save()
        stocks.save()
        runCurrent()
        assertEquals(listOf(24), store.stockWrites)
    }

    @Test
    fun chartsUseNinetyDaysAndTheEntireExpirationDay() = runTest {
        val charts = ChartsViewModel(store) { now }.track()
        backgroundScope.launch { charts.uiState.collect {} }
        runCurrent()
        assertEquals(now.toLocalDate().minusDays(89), store.since)
        assertEquals(now.toLocalDate(), store.through)
        assertEquals(0, charts.uiState.value.total)
        val morning = now.withHourOfDay(8)
        store.history.value = listOf(
            Lens(Type.Left, Duration.weekly, morning.minusDays(7)),
            Lens(Type.Right, Duration.monthly, morning.minusDays(31), now),
            Lens(Type.Left, Duration.weekly, morning.minusDays(8), now)
        )
        runCurrent()
        val stats = charts.uiState.value
        assertEquals(3, stats.total)
        assertEquals(2, stats.withinDeadline)
        assertEquals(1, stats.overdue)
        assertEquals(2, stats.byDuration[Duration.weekly])
        assertEquals(1, stats.byDuration[Duration.monthly])
    }

    @Test
    fun chartsRecheckActiveLensesAndMoveTheWindowAtMidnightWithoutDatabaseWrites() = runTest {
        val start = now.withTimeAtStartOfDay().plusDays(1).minusMillis(100)
        store.history.value = listOf(
            Lens(Type.Left, Duration.weekly, start.minusDays(7)),
            Lens(Type.Right, Duration.monthly, start.minusDays(32))
        )
        val charts = ChartsViewModel(store) { start.plus(testScheduler.currentTime) }.track()
        backgroundScope.launch { charts.uiState.collect {} }
        runCurrent()
        val before = charts.uiState.value
        assertEquals(2, before.total)
        assertEquals(1, before.withinDeadline)
        assertEquals(1, before.overdue)
        assertEquals(start.toLocalDate().minusDays(89), store.since)
        advanceTimeBy(100L)
        runCurrent()
        val after = charts.uiState.value
        assertEquals(0, after.withinDeadline)
        assertEquals(2, after.overdue)
        assertEquals(before.byDuration, after.byDuration)
        assertEquals(start.toLocalDate().minusDays(88), store.since)
        assertEquals(start.toLocalDate().plusDays(1), store.through)
    }

    @Test
    fun chartsCountEachLensOnceAcrossAllDurationsAndClearOldCounts() = runTest {
        val charts = ChartsViewModel(store) { now }.track()
        backgroundScope.launch { charts.uiState.collect {} }
        val durations = Duration.entries.filterNot { it == Duration.undefined }
        store.history.value = durations.map { Lens(Type.Left, it, now.minusDays(it.days)) }
        runCurrent()
        val stats = charts.uiState.value
        assertEquals(7, stats.total)
        assertEquals(stats.total, stats.withinDeadline)
        assertEquals(0, stats.overdue)
        assertEquals(durations.associateWith { 1 }, stats.byDuration)
        assertEquals(stats.total, stats.byDuration.values.sum())
        store.history.value = emptyList()
        runCurrent()
        assertEquals(0, charts.uiState.value.total)
        assertTrue(charts.uiState.value.byDuration.isEmpty())
    }

    @Test
    fun chartsUseTheRecordedClosingDayAfterTravelling() = runTest {
        val charts = ChartsViewModel(store) { now }.track()
        backgroundScope.launch { charts.uiState.collect {} }
        val start = now.minusDays(10)
        val closed = start.plusDays(7).toLocalDate()
        store.history.value = listOf(Lens(Type.Left, Duration.weekly, start, start.plusDays(8), closed))
        runCurrent()
        assertEquals(1, charts.uiState.value.withinDeadline)
    }

    @Test
    fun settingsCanRetryAReadWithoutReopeningTheScreen() = runTest {
        var reads = 0
        val time = flow {
            if (++reads == 1) throw IOException("unavailable")
            emit(LocalTime.NOON)
        }
        val settings = SettingsViewModel(time) {}.track()
        runCurrent()
        assertTrue(settings.uiState.value.readFailed)
        assertFalse(settings.uiState.value.failed)
        settings.retryRead()
        settings.retryRead()
        runCurrent()
        assertEquals(2, reads)
        assertFalse(settings.uiState.value.readFailed)
        assertEquals(LocalTime.NOON, settings.uiState.value.time)
    }

    @Test
    fun settingsShowWriteFailureAndObserveTheSavedTime() = runTest {
        val time = MutableStateFlow(LocalTime.of(9, 0))
        var calls = 0
        val settings = SettingsViewModel(time) {
            if (++calls == 1) throw IOException("unavailable")
            time.value = it
        }.track()
        runCurrent()
        val next = LocalTime.of(14, 30)
        settings.setTime(next)
        settings.setTime(next)
        runCurrent()
        assertTrue(settings.uiState.value.failed)
        assertEquals(next, settings.uiState.value.retryTime)
        assertEquals(LocalTime.of(9, 0), settings.uiState.value.time)
        settings.setTime(next)
        runCurrent()
        assertEquals(next, settings.uiState.value.time)
        assertNull(settings.uiState.value.retryTime)
        assertEquals(2, calls)
    }

    @Test
    fun retryRearmsAnAlarmEvenIfTheTimeWasAlreadyWritten() = runTest {
        val time = MutableStateFlow(LocalTime.of(9, 0))
        var calls = 0
        val settings = SettingsViewModel(time) {
            time.value = it
            if (++calls == 1) throw IOException("alarm write failed")
        }.track()
        runCurrent()
        val next = LocalTime.of(10, 0)
        settings.setTime(next)
        runCurrent()
        assertTrue(settings.uiState.value.failed)
        assertEquals(next, settings.uiState.value.time)
        settings.errorShown()
        settings.setTime(next)
        runCurrent()
        assertEquals(2, calls)
        assertNull(settings.uiState.value.retryTime)
    }

    private class FakeStore : LensStore {
        override val activePair = MutableStateFlow<LensPair?>(null)
        override val stocks = MutableStateFlow(6)
        val history = MutableStateFlow(emptyList<Lens>())
        var since: LocalDate? = null
        var through: LocalDate? = null
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        val closed = mutableListOf<Long>()
        val stockWrites = mutableListOf<Int>()
        val added = mutableListOf<LensPair>()
        val edited = mutableListOf<LensPair>()

        override fun historyBetween(firstDay: LocalDate, throughDay: LocalDate) = history.also {
            since = firstDay
            through = throughDay
        }
        override suspend fun getActiveLensPair() = activePair.value
        override suspend fun lastDurations() = Duration.biWeekly to Duration.monthly

        override suspend fun setStocks(stocks: Int) {
            if (fail) throw IOException("unavailable")
            gate?.await()
            stockWrites.add(stocks)
            this.stocks.value = stocks
        }

        override suspend fun latestPairId() = added.size.toLong()

        override suspend fun addPair(pair: LensPair, expectedLatestId: Long?): Boolean {
            if (expectedLatestId != null && expectedLatestId != latestPairId()) return false
            if (fail) throw IOException("unavailable")
            gate?.await()
            added.add(pair)
            return true
        }

        override suspend fun editActivePair(pair: LensPair): Boolean {
            if (pair.id != activePair.value?.id) return false
            edited.add(pair)
            return true
        }

        override suspend fun deactivateActiveLenses(expectedId: Long?): Boolean {
            if (fail) throw IOException("unavailable")
            gate?.await()
            val current = activePair.value ?: return false
            if (expectedId != current.id) return false
            closed.add(current.id)
            activePair.value = null
            return true
        }
    }
}

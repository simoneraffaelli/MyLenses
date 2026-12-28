package sr.app.mylenses.utils.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.joda.time.LocalDate
import sr.app.mylenses.utils.data.database.dao.LensesDao
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w

interface LensStore {
    val activePair: Flow<LensPair?>
    val stocks: Flow<Int>
    fun historyBetween(firstDay: LocalDate, throughDay: LocalDate): Flow<List<Lens>>
    suspend fun getActiveLensPair(): LensPair?
    suspend fun lastDurations(): Pair<Duration, Duration>
    suspend fun setStocks(stocks: Int)
    suspend fun latestPairId(): Long
    suspend fun addPair(pair: LensPair, expectedLatestId: Long? = null): Boolean
    suspend fun editActivePair(pair: LensPair): Boolean
    suspend fun deactivateActiveLenses(expectedId: Long? = null): Boolean
}

class LensesRepository(
    private val dao: LensesDao,
    private val onPairChanged: suspend () -> Unit = {}
) : LensStore {

    override suspend fun getActiveLensPair(): LensPair? = dao.getActiveLensPair()?.map()

    override val stocks by lazy { dao.observeStocks().distinctUntilChanged() }

    override suspend fun setStocks(stocks: Int) {
        check(dao.setStocks(stocks.coerceAtLeast(0)) == 1)
    }

    override suspend fun lastDurations(): Pair<Duration, Duration> {
        val state = dao.getLensState()
        return state.leftDuration to state.rightDuration
    }

    override val activePair by lazy {
        dao.observeActivePair().map { it?.map() }
    }

    override fun historyBetween(firstDay: LocalDate, throughDay: LocalDate) =
        dao.observeHistory(firstDay.toString(), throughDay.toString()).map { rows -> rows.map { it.map() } }

    override suspend fun latestPairId() = dao.latestPairId()

    override suspend fun addPair(pair: LensPair, expectedLatestId: Long?): Boolean = withContext(NonCancellable) {
        dao.addNewLenses(pair, expectedLatestId).also { if (it) refreshReminders() }
    }

    override suspend fun editActivePair(pair: LensPair): Boolean = withContext(NonCancellable) {
        dao.editActivePair(pair).also { if (it) refreshReminders() }
    }

    override suspend fun deactivateActiveLenses(expectedId: Long?): Boolean = withContext(NonCancellable) {
        dao.deactivateActiveLenses(expectedId).also { if (it) refreshReminders() }
    }

    private suspend fun refreshReminders() {
        // Room already committed. Reporting a failed save here would let a retry consume two more lenses.
        try {
            onPairChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            w(LogEvent.LENSES_REFRESH, failure)
        }
    }
}

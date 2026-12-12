package sr.app.mylenses.utils.data.repository

import androidx.lifecycle.LiveData
import androidx.lifecycle.distinctUntilChanged
import androidx.lifecycle.map
import org.joda.time.DateTime
import sr.app.mylenses.utils.data.database.dao.LensesDao
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair

class LensesRepository(private val dao: LensesDao) {

    suspend fun getActiveLensPair(): LensPair? = dao.getActiveLensPair()?.map()

    val stocks by lazy { dao.observeStocks().distinctUntilChanged() }

    suspend fun setStocks(stocks: Int) {
        check(dao.setStocks(stocks.coerceAtLeast(0)) == 1)
    }

    suspend fun lastDurations(): Pair<Duration, Duration> {
        val state = dao.getLensState()
        return state.leftDuration to state.rightDuration
    }

    val activeLensPairLiveData by lazy {
        dao.getActiveLensPairLiveData().map { it?.map() }
    }

    fun getLensesHistory(lastPeriod: Boolean = true): LiveData<List<Lens>> {
        val now = DateTime.now()
        val dateFilter = if (lastPeriod) now.minusDays(90).millis else 0
        return dao.getLastMonthLenses(dateFilter).map { it.map { it.map() } }
    }

    suspend fun addPair(pair: LensPair) {
        dao.addNewLenses(pair)
    }

    suspend fun editActivePair(pair: LensPair): Boolean = dao.editActivePair(pair)

    suspend fun deactivateActiveLenses(expectedId: Long? = null): Boolean =
        dao.deactivateActiveLenses(expectedId)
}

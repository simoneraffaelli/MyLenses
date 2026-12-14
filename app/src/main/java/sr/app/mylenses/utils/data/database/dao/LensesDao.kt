package sr.app.mylenses.utils.data.database.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.joda.time.DateTime
import sr.app.mylenses.utils.data.database.models.LensModel
import sr.app.mylenses.utils.data.database.models.LensPairEmbeddedModel
import sr.app.mylenses.utils.data.database.models.LensPairModel
import sr.app.mylenses.utils.data.database.models.LensStateModel
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair

@Dao
abstract class LensesDao {
    @Transaction
    @Query("SELECT * FROM lens_pair WHERE is_active = 1")
    abstract fun observeActivePair(): Flow<LensPairEmbeddedModel?>

    @Transaction
    @Query("SELECT * FROM lens_pair WHERE is_active = 1")
    abstract suspend fun getActiveLensPair(): LensPairEmbeddedModel?

    @Query(
        """
        SELECT * FROM lens
        WHERE init_day <= :throughDay
          AND (end_day IS NULL OR (end_day >= :firstDay AND end_day >= init_day))
        ORDER BY init_date
        """
    )
    abstract fun observeHistory(firstDay: String, throughDay: String): Flow<List<LensModel>>

    @Query("UPDATE lens SET reminder_muted = 1 WHERE id IN (:ids) AND end_date IS NULL")
    abstract suspend fun muteReminders(ids: List<Long>): Int

    @Query("UPDATE lens SET reminded_on = :day WHERE id IN (:ids) AND end_date IS NULL")
    abstract suspend fun markReminded(ids: List<Long>, day: String): Int

    @Query("UPDATE lens SET reminded_on = :previous WHERE id = :id AND reminded_on = :day AND end_date IS NULL")
    abstract suspend fun restoreReminder(id: Long, day: String, previous: String?)

    @Query("SELECT stocks FROM lens_state WHERE id = 1")
    abstract fun observeStocks(): Flow<Int>

    @Query("SELECT * FROM lens_state WHERE id = 1")
    abstract suspend fun getLensState(): LensStateModel

    @Query("UPDATE lens_state SET stocks = :stocks WHERE id = 1")
    abstract suspend fun setStocks(stocks: Int): Int

    @Query(
        """
        UPDATE lens_state SET left_duration = :left, right_duration = :right,
            stocks = MAX(0, stocks - :used)
        WHERE id = 1
        """
    )
    protected abstract suspend fun updateState(left: Duration, right: Duration, used: Int): Int

    @Query("UPDATE lens_pair SET is_active = 0 WHERE is_active = 1")
    protected abstract suspend fun deactivateLensPair(): Int

    @Query("UPDATE lens SET end_date = :endDate, end_day = :endDay WHERE id IN (:leftId, :rightId)")
    protected abstract suspend fun setEndDate(leftId: Long, rightId: Long, endDate: DateTime, endDay: String): Int

    @Insert
    protected abstract suspend fun insert(lens: LensModel): Long

    @Insert
    protected abstract suspend fun insertPair(pair: LensPairModel)

    @Update
    protected abstract suspend fun update(model: LensModel): Int

    @Query("SELECT COALESCE(MAX(id), 0) FROM lens_pair")
    abstract suspend fun latestPairId(): Long

    @Transaction
    open suspend fun addNewLenses(pair: LensPair, expectedLatestId: Long?): Boolean {
        // A restored draft may predate a successful insert, even if that pair is already closed.
        if (expectedLatestId != null && latestPairId() != expectedLatestId) return false
        closeActivePair(null)
        val leftId = insert(pair.leftLens.map())
        val rightId = insert(pair.rightLens.map())
        insertPair(LensPairModel(isActive = true, leftLensId = leftId, rightLensId = rightId))
        check(updateState(pair.leftLens.duration, pair.rightLens.duration, used = 2) == 1)
        return true
    }

    @Transaction
    open suspend fun editActivePair(pair: LensPair): Boolean {
        val active = getActiveLensPair() ?: return false
        if (active.pair.id != pair.id) return false

        active.leftLens.applyEdit(pair.leftLens)
        active.rightLens.applyEdit(pair.rightLens)
        check(update(active.leftLens) == 1)
        check(update(active.rightLens) == 1)
        check(updateState(pair.leftLens.duration, pair.rightLens.duration, used = 0) == 1)
        return true
    }

    @Transaction
    open suspend fun deactivateActiveLenses(expectedId: Long?): Boolean = closeActivePair(expectedId)

    private fun LensModel.applyEdit(lens: Lens) {
        if (map().expirationDate.toLocalDate() != lens.expirationDate.toLocalDate()) {
            reminderMuted = false
        }
        duration = lens.duration
        val day = lens.initDate.toLocalDate().toString()
        if (day != initDay) {
            initDate = lens.initDate
            initDay = day
        }
    }

    private suspend fun closeActivePair(expectedId: Long?): Boolean {
        val active = getActiveLensPair()?.pair ?: return false
        if (expectedId != null && active.id != expectedId) return false

        val end = DateTime.now()
        check(setEndDate(active.leftLensId, active.rightLensId, end, end.toLocalDate().toString()) == 2)
        check(deactivateLensPair() == 1)
        return true
    }
}

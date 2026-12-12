package sr.app.mylenses.utils.data.database.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.errorprone.annotations.Keep
import org.joda.time.DateTime
import org.joda.time.LocalDate
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.mapper.Mapper
import sr.app.mylenses.utils.data.model.Lens

@Keep
@Entity(tableName = "lens")
class LensModel(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    var id: Long = 0,
    @ColumnInfo(name = "type")
    val type: Type,
    @ColumnInfo(name = "duration")
    var duration: Duration,
    @ColumnInfo(name = "init_date")
    var initDate: DateTime,
    @ColumnInfo(name = "end_date")
    val endDate: DateTime?,
    @ColumnInfo(name = "init_day")
    var initDay: String? = initDate.toLocalDate().toString(),
    @ColumnInfo(name = "reminder_muted", defaultValue = "0")
    var reminderMuted: Boolean = false,
    @ColumnInfo(name = "reminded_on")
    val remindedOn: String? = null,
    @ColumnInfo(name = "end_day")
    val endDay: String? = endDate?.toLocalDate()?.toString()
) : Mapper<Lens> {
    override fun map(): Lens {
        val start = initDay?.let { initDate.withDate(LocalDate.parse(it)) } ?: initDate
        val closed = endDay?.let { LocalDate.parse(it) } ?: endDate?.toLocalDate()
        return Lens(type, duration, start, endDate, closed)
    }

}

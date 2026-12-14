package sr.app.mylenses.utils.data.database.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import sr.app.mylenses.utils.data.enums.Duration

@Entity(tableName = "lens_state")
data class LensStateModel(
    @PrimaryKey
    val id: Int = 1,
    val stocks: Int,
    @ColumnInfo(name = "left_duration")
    val leftDuration: Duration,
    @ColumnInfo(name = "right_duration")
    val rightDuration: Duration
)

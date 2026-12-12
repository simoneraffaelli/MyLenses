package sr.app.mylenses.utils.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// The exported v1 schema matches v100. Earlier development builds reused version 1.
internal val migration1To100 = object : Migration(1, 100) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            check(it.moveToFirst() && it.getString(0) == "f7ef9dac96608d3865bc4d041fa8c64a") {
                "Unrecognized MyLenses v1 schema"
            }
        }
    }
}

internal val migration100To101 = object : Migration(100, 101) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE lens_state (
                id INTEGER NOT NULL PRIMARY KEY,
                stocks INTEGER NOT NULL,
                left_duration INTEGER NOT NULL,
                right_duration INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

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

internal val migration101To102 = object : Migration(101, 102) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE lens ADD COLUMN init_day TEXT")
        db.execSQL("ALTER TABLE lens ADD COLUMN reminder_muted INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE lens ADD COLUMN reminded_on TEXT")
        // Older rows only have an instant. Keep the date visible on the device during upgrade.
        db.execSQL("UPDATE lens SET init_day = date(init_date / 1000, 'unixepoch', 'localtime')")
    }
}

internal val migration102To103 = object : Migration(102, 103) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE lens ADD COLUMN end_day TEXT")
        // Historical instants carry no original zone. Freeze the day visible during upgrade.
        db.execSQL("UPDATE lens SET end_day = date(end_date / 1000, 'unixepoch', 'localtime') WHERE end_date IS NOT NULL")
        db.execSQL("UPDATE lens SET init_day = date(init_date / 1000, 'unixepoch', 'localtime') WHERE init_day IS NULL")
    }
}

internal val migration103To104 = object : Migration(103, 104) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE resources")
    }
}

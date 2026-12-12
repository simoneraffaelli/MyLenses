package sr.app.mylenses.utils.data.database

import android.content.Context
import androidx.core.content.edit
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import sr.app.mylenses.utils.preferences.lastLeftLensDurationKey
import sr.app.mylenses.utils.preferences.lastRightLensDurationKey
import sr.app.mylenses.utils.preferences.stocksKey

internal class LensStateImport(
    private val context: Context,
    private val preferencesName: String
) : RoomDatabase.Callback() {

    override fun onOpen(db: SupportSQLiteDatabase) {
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val keys = listOf(stocksKey, lastLeftLensDurationKey, lastRightLensDurationKey)

        // The row is the import marker. A restart after the insert can only retry cleanup.
        val imported = db.query("SELECT 1 FROM lens_state WHERE id = 1").use { it.moveToFirst() }
        if (!imported) {
            val stocks = preferences.getInt(stocksKey, 0).coerceAtLeast(0)
            var left = preferences.getInt(lastLeftLensDurationKey, -1)
            var right = preferences.getInt(lastRightLensDurationKey, -1)

            // Older versions saved the left duration for both eyes in preferences.
            db.query(
                """
                SELECT l.duration, r.duration FROM lens_pair p
                JOIN lens l ON l.id = p.left_lens_id
                JOIN lens r ON r.id = p.right_lens_id
                ORDER BY p.is_active DESC, p.id DESC LIMIT 1
                """.trimIndent()
            ).use {
                if (it.moveToFirst()) {
                    left = it.getInt(0)
                    right = it.getInt(1)
                }
            }

            db.execSQL(
                "INSERT OR IGNORE INTO lens_state (id, stocks, left_duration, right_duration) VALUES (1, ?, ?, ?)",
                arrayOf(stocks, left, right)
            )
        }

        // DataStore migrates the update timestamp independently from the same file.
        if (keys.any(preferences::contains)) {
            preferences.edit { keys.forEach { remove(it) } }
        }
    }
}

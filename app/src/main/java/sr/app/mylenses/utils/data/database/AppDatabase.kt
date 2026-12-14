package sr.app.mylenses.utils.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.google.errorprone.annotations.Keep
import sr.app.mylenses.utils.data.database.converters.Converters
import sr.app.mylenses.utils.data.database.dao.LensesDao
import sr.app.mylenses.utils.data.database.dao.ResourcesDao
import sr.app.mylenses.utils.data.database.models.LensModel
import sr.app.mylenses.utils.data.database.models.LensPairModel
import sr.app.mylenses.utils.data.database.models.LensStateModel
import sr.app.mylenses.utils.data.database.models.ResourceModel
import sr.app.mylenses.utils.data.databaseName
import sr.app.mylenses.utils.preferences.SPFileName

@Keep
@Database(
    entities = [LensModel::class, LensPairModel::class, ResourceModel::class, LensStateModel::class],
    version = 103,
    exportSchema = true,
    autoMigrations = []
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lensesDao(): LensesDao
    abstract fun resourcesDao() : ResourcesDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        operator fun invoke(context: Context) = instance ?: synchronized(this) {
            instance ?: buildDatabase(context).also { instance = it }
        }

        internal fun buildDatabase(
            context: Context,
            name: String = databaseName,
            preferencesName: String = SPFileName
        ) = Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
            .addMigrations(migration1To100, migration100To101, migration101To102, migration102To103)
            .addCallback(LensStateImport(context.applicationContext, preferencesName))
            .build()
    }
}

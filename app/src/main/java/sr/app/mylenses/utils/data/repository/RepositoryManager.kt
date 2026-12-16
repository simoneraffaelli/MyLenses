package sr.app.mylenses.utils.data.repository

import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.utils.data.api.ApiCallList
import sr.app.mylenses.utils.data.api.ServiceGenerator
import sr.app.mylenses.utils.data.database.AppDatabase
import sr.app.mylenses.utils.data.store.StoreAppCheck
import sr.app.mylenses.utils.data.store.StoreClient
import sr.app.mylenses.utils.data.store.StoreRepository
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.notifications.local.ReminderManager
import sr.app.mylenses.utils.preferences.ReminderPreferences
import sr.app.mylenses.utils.preferences.reminderDataStore

object RepositoryManager {

    private val ctx get() = MyLensesApp.instance

    internal val reminders by lazy {
        ReminderManager(ctx, AppDatabase(ctx), ReminderPreferences(ctx.reminderDataStore))
    }

    val lensesRepository: LensesRepository by lazy {
        val db = AppDatabase(ctx)
        LensesRepository(db.lensesDao()) { reminders.refresh() }
    }

    internal val storeRepository by lazy { StoreRepository(StoreClient(), StoreAppCheck) }

    internal val resourcesRepository: ResourcesRepository by lazy {
        val db = AppDatabase(ctx)
        ResourcesRepository(db.resourcesDao(), ServiceGenerator.createService(ApiCallList::class.java), StringsManager.files)
    }
}

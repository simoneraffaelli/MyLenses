package sr.app.mylenses.utils.worker

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import kotlinx.coroutines.flow.first
import org.joda.time.DateTime
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.utils.preferences.SyncPreferences
import sr.app.mylenses.utils.preferences.syncDataStore

class SyncManager {
    companion object {

        private val preferences by lazy { SyncPreferences(MyLensesApp.instance.syncDataStore) }

        suspend fun lastUpdateCheck(): DateTime? = preferences.lastUpdateCheck.first()

        suspend fun recordUpdateCheck() {
            preferences.recordUpdateCheck(DateTime.now())
        }

        fun createDownloadWorker(ctx: Context) {
            val tag = ctx.resources.getString(R.string.download_worker_service_tag)
            val oneTimeRequest: OneTimeWorkRequest =
                OneTimeWorkRequestBuilder<UpdateResourcesWorker>()
                    .addTag(tag)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            this.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                        }
                    }
                    .build()

            WorkManager.getInstance(ctx).enqueueUniqueWork(
                tag,
                ExistingWorkPolicy.REPLACE,
                oneTimeRequest
            )
        }
    }
}

package sr.app.mylenses.utils.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit
import sr.app.mylenses.utils.data.curiosities.SyncOutcome
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w

// Keep the persisted class and unique work name so jobs queued by versions 108/109 run the new sync.
class UpdateResourcesWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val outcome = try {
            RepositoryManager.curiosities.refresh(retry = runAttemptCount > 0)
        } catch (failure: IOException) {
            w(LogEvent.CURIOSITIES_STORAGE, failure)
            SyncOutcome.Retry
        }
        return when (outcome) {
            SyncOutcome.Success -> Result.success()
            SyncOutcome.Retry -> if (runAttemptCount < 3) Result.retry() else Result.failure()
            SyncOutcome.Rejected -> Result.failure()
        }
    }

    companion object {
        internal suspend fun scheduleIfDue(context: Context) {
            val due = try {
                RepositoryManager.curiosities.isDue()
            } catch (failure: IOException) {
                w(LogEvent.CURIOSITIES_CACHE_READ, failure)
                true
            }
            if (!due) return
            val request = OneTimeWorkRequestBuilder<UpdateResourcesWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "download_worker_service_tag", ExistingWorkPolicy.KEEP, request
            )
        }
    }
}

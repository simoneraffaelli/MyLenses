package sr.app.mylenses.utils.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sr.app.mylenses.utils.data.repository.SyncResult

class UpdateResourcesWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        when (SyncManager.run("$id-$runAttemptCount").bounded(runAttemptCount)) {
            SyncResult.Success -> Result.success()
            SyncResult.Retry -> Result.retry()
            SyncResult.Failure -> Result.failure()
        }
    }
}

internal fun SyncResult.bounded(attempt: Int) =
    if (this == SyncResult.Retry && attempt >= 3) SyncResult.Failure else this

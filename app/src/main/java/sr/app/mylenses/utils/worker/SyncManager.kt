package sr.app.mylenses.utils.worker

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.joda.time.DateTime
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.utils.checkUpdatePeriod
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.repository.SyncResult
import sr.app.mylenses.utils.data.repository.attemptSync
import sr.app.mylenses.utils.preferences.SyncPreferences
import sr.app.mylenses.utils.preferences.syncDataStore
import java.util.concurrent.TimeUnit

internal object SyncManager {
    private val preferences by lazy { SyncPreferences(MyLensesApp.instance.syncDataStore) }
    private val queue = SyncQueue()

    suspend fun checkOnStartup(context: Context) = withContext(Dispatchers.IO) {
        val last = preferences.lastUpdateCheck.first()
        if (isCheckDue(last, DateTime.now()) || RepositoryManager.resourcesRepository.needsRepair()) {
            enqueue(context, push = false)
        }
    }

    fun onPush(context: Context) = enqueue(context, push = true)

    private fun enqueue(context: Context, push: Boolean) {
        val tag = context.getString(R.string.download_worker_service_tag)
        queue.enqueue(WorkManager.getInstance(context), tag, push)
    }

    suspend fun run(id: String): SyncResult = queue.run(id) {
        syncResources(
            download = { RepositoryManager.resourcesRepository.synchronize() },
            recordSuccess = { preferences.recordUpdateCheck(DateTime.now()) }
        )
    }
}

internal fun isCheckDue(last: DateTime?, now: DateTime) =
    last == null || last.isAfter(now) || !last.plusDays(checkUpdatePeriod).isAfter(now)

// KEEP merges pending pushes. Once a fetch begins, new pushes share one follow-up name.
// The mutex also serializes work restored by WorkManager after process death.
internal class SyncQueue(
    private val newRequest: () -> OneTimeWorkRequest.Builder = { OneTimeWorkRequestBuilder<UpdateResourcesWorker>() }
) {
    private val mutex = Mutex()

    @Volatile
    private var started: String? = null

    fun pushName(tag: String) = started?.let { "$tag-$it" } ?: tag

    fun enqueue(manager: WorkManager, tag: String, push: Boolean): Operation {
        val name = if (push) pushName(tag) else tag
        val request = newRequest()
            .addTag(tag)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .apply {
                if (push && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
            }
            .build()

        return manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
    }

    suspend fun run(id: String, block: suspend () -> SyncResult) = mutex.withLock {
        started = id
        block()
    }
}

internal suspend fun syncResources(
    download: suspend () -> SyncResult,
    recordSuccess: suspend () -> Unit
): SyncResult = attemptSync {
    val result = download()
    currentCoroutineContext().ensureActive()
    if (result == SyncResult.Success) recordSuccess()
    result
}

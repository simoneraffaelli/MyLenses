package sr.app.mylenses.utils.worker

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.joda.time.DateTime
import sr.app.mylenses.utils.data.api.ApiManager
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.saveByteStreamToInternalStorage
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.notifications.local.NotificationBuilder
import sr.app.mylenses.utils.notifications.local.downloadWorkerNotificationId
import sr.app.mylenses.utils.notifications.local.workers.ProgressModel

class UpdateResourcesWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        runCatching {
            displayServiceNotification(createForegroundInfo(StringsManager.get("checkingUpdates")))
            checkForUpdates()
            displayServiceNotification(createForegroundInfo(StringsManager.get("downloadStarting")))
            download()
        }.onFailure {
            w(it)
            return Result.failure()
        }

        return Result.success()
    }

    private suspend fun displayServiceNotification(foregroundInfo: ForegroundInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setForeground(foregroundInfo)
        }
    }

    private suspend fun checkForUpdates() {
        val resources = ApiManager.checkResourcesUpdate.invoke()
        resources.body()?.forEach {
            RepositoryManager.resourcesRepository.updateFromApi(it.map())
        }

        SyncManager.lastUpdateCheck = DateTime.now()
    }

    private suspend fun download() {
        val res = RepositoryManager.resourcesRepository.resourcesToDownload
        val max = res.count()
        val now = DateTime.now()
        res.forEachIndexed { idx, resource ->
            runCatching {
                val resp = ApiManager.downloadResource.invoke(resource.url)
                saveByteStreamToInternalStorage(
                    context = applicationContext,
                    byteStream = resp.body().toString().toByteArray().inputStream(),
                    fileName = resource.fileName,
                    fullPath = resource.filePath(applicationContext)
                )

                displayServiceNotification(
                    createForegroundInfo(
                        StringsManager.get("downloadProgress", "$idx", "$max"),
                        ProgressModel(idx, max)
                    )
                )

                RepositoryManager.resourcesRepository.updateSyncDate(resource.fileName, now)
            }.onFailure {
                w(it)

                displayServiceNotification(
                    createForegroundInfo(
                        StringsManager.get("downloadProgress", "$idx", "$max"),
                        ProgressModel(idx, max)
                    )
                )
            }
        }
    }

    private fun createForegroundInfo(
        notificationText: String,
        progressModel: ProgressModel? = null
    ): ForegroundInfo {
        val notification = NotificationBuilder.buildWorkerServiceNotification(
            applicationContext,
            notificationText,
            WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            progressModel
        )

        return ForegroundInfo(downloadWorkerNotificationId, notification.build())
    }
}
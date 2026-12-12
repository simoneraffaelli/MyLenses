package sr.app.mylenses.utils.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.HttpException
import retrofit2.Response
import sr.app.mylenses.utils.data.api.ApiCallList
import sr.app.mylenses.utils.data.database.dao.ResourcesDao
import sr.app.mylenses.utils.data.model.Resource
import sr.app.mylenses.utils.lang.LanguageFiles
import sr.app.mylenses.utils.lang.isLanguageFile

internal class ResourcesRepository(
    private val dao: ResourcesDao,
    private val api: ApiCallList,
    private val files: LanguageFiles
) {
    suspend fun needsRepair(): Boolean {
        // Older workers could record a successful check even when the manifest request failed.
        val languages = dao.languages().filter { isLanguageFile(it.fileName) }
        return languages.isEmpty() || languages.any {
            it.lastSynchronized?.millis != it.lastUpdated.millis || !files.isValid(it.fileName)
        }
    }

    suspend fun synchronize(): SyncResult {
        val resources = api.checkResourcesUpgrade().requireBody().map { it.map() }
        require(resources.isNotEmpty() && resources.distinctBy { it.fileName }.size == resources.size)

        var result = SyncResult.Success
        for (resource in resources) {
            currentCoroutineContext().ensureActive()
            when (attemptSync { install(resource) }) {
                SyncResult.Success -> Unit
                SyncResult.Retry -> result = SyncResult.Retry
                SyncResult.Failure -> if (result == SyncResult.Success) result = SyncResult.Failure
            }
        }
        return result
    }

    private suspend fun install(resource: Resource): SyncResult {
        val name = resource.fileName
        val version = resource.lastUpdated.millis
        val stored = dao.getResource(name)
        if (stored != null && stored.url == resource.url && stored.lastUpdated.millis == version &&
            stored.lastSynchronized?.millis == version && files.isValid(name)
        ) return SyncResult.Success

        // Pending rows survive cancellation. A valid older file stays readable during the download.
        dao.update(resource.map())
        val content = api.downloadResource(resource.url).requireBody()
        files.save(name, content)
        currentCoroutineContext().ensureActive()
        check(dao.markInstalled(name, version) == 1)
        return SyncResult.Success
    }

    private fun <T> Response<T>.requireBody(): T {
        if (!isSuccessful) throw HttpException(this)
        return requireNotNull(body()) { "Empty resource response" }
    }
}

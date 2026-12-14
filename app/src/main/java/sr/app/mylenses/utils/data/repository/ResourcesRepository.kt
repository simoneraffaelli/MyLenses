package sr.app.mylenses.utils.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.joda.time.DateTime
import retrofit2.HttpException
import retrofit2.Response
import sr.app.mylenses.utils.data.api.ApiCallList
import sr.app.mylenses.utils.data.database.dao.ResourcesDao
import sr.app.mylenses.utils.data.database.models.ResourceModel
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
        if (result == SyncResult.Success) {
            currentCoroutineContext().ensureActive()
            // Only a complete, validated manifest can retire pending rows. Keep cached files readable.
            val current = resources.map { it.fileName }
            for (obsolete in dao.languages()) {
                if (obsolete.fileName !in current && isLanguageFile(obsolete.fileName)) {
                    files.installedRevision(obsolete.fileName, obsolete.legacyRevision())
                }
            }
            dao.removeObsoleteLanguages(current)
        }
        return result
    }

    // Older builds stored device timestamps. A later clock is not a verified server revision.
    private fun ResourceModel.legacyRevision() =
        lastSynchronized?.millis?.takeIf { it <= lastUpdated.millis }

    private suspend fun install(resource: Resource): SyncResult {
        val name = resource.fileName
        val version = resource.lastUpdated.millis
        val stored = dao.getResource(name)
        val installed = files.installedRevision(name, stored?.legacyRevision())?.let { DateTime(it) }
        if (installed != null && (installed.millis > version ||
                installed.millis == version && stored?.url == resource.url)
        ) {
            if (stored == null || stored.lastUpdated.millis != installed.millis ||
                stored.lastSynchronized?.millis != installed.millis
            ) {
                // A retained, newer file can outlive its Room row. Its source URL is then unknown.
                val url = stored?.url.orEmpty()
                dao.update(Resource(name, url, resource.type, installed, installed).map())
            }
            return SyncResult.Success
        }

        // The cached file already holds the verified revision. Invalidate the URL until the new
        // bytes are committed, even if the server changed only the URL. Manifest URLs are nonblank.
        dao.update(Resource(name, "", resource.type, resource.lastUpdated).map())
        val content = api.downloadResource(resource.url).requireBody()
        files.save(name, content, version)
        currentCoroutineContext().ensureActive()
        check(dao.markInstalled(name, version, resource.url) == 1)
        return SyncResult.Success
    }

    private fun <T> Response<T>.requireBody(): T {
        if (!isSuccessful) throw HttpException(this)
        return requireNotNull(body()) { "Empty resource response" }
    }
}

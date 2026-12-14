package sr.app.mylenses.utils.worker

import android.content.Context
import android.util.AtomicFile
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.gson.JsonObject
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.joda.time.DateTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import sr.app.mylenses.utils.data.api.ApiCallList
import sr.app.mylenses.utils.data.api.models.ResourceApiResponse
import sr.app.mylenses.utils.data.database.AppDatabase
import sr.app.mylenses.utils.data.repository.ResourcesRepository
import sr.app.mylenses.utils.data.repository.SyncResult
import sr.app.mylenses.utils.lang.LanguageFiles
import sr.app.mylenses.utils.preferences.SyncPreferences
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ResourceSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "sync-test").apply { mkdirs() }
    private val files = LanguageFiles(directory) { context.assets.open("languages/$it") }
    private val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val dao = database.resourcesDao()
    private val job = Job()
    private val storeFile = context.preferencesDataStoreFile("resource-sync-test")
    private val preferences = SyncPreferences(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job), produceFile = { storeFile })
    )
    private val version = DateTime(2040, 1, 1, 12, 0)
    private val now = DateTime(2026, 12, 12, 9, 0)
    private val name = "lang-it.json"
    private val italian = ResourceApiResponse(name, "it.json", "lang", version)
    private val english = italian.copy(fileName = "lang-en.json", url = "en.json")
    private val calls = mutableListOf<String>()
    private var manifest: () -> Response<List<ResourceApiResponse>> = { Response.success(listOf(italian)) }
    private var download: (String) -> Response<JsonObject> = { Response.success(labels("Nuovo")) }
    private val api = object : ApiCallList {
        override suspend fun checkResourcesUpgrade() = manifest()
        override suspend fun downloadResource(url: String): Response<JsonObject> {
            calls.add(url)
            return download(url)
        }
    }
    private val repository = ResourcesRepository(dao, api, files)

    @After
    fun cleanUp() = runBlocking<Unit> {
        database.close()
        job.cancelAndJoin()
        storeFile.delete()
        directory.deleteRecursively()
    }

    private fun labels(text: String) = JsonObject().apply { addProperty("hi", text) }

    private suspend fun sync() = syncResources(
        download = { repository.synchronize() },
        recordSuccess = { preferences.recordUpdateCheck(now) }
    )

    class LocalWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
        override fun doWork() = Result.success()
    }

    @Test
    fun repeatedPushKeepsTheOriginalNetworkConstrainedWork() {
        val manager = WorkManager.getInstance(context)
        val tag = "test-sync-" + UUID.randomUUID()
        var initial = true
        val queue = SyncQueue {
            OneTimeWorkRequestBuilder<LocalWorker>().apply {
                // Keep the first request pending even when this test runs on a connected device.
                if (initial) setInitialDelay(1, TimeUnit.DAYS)
            }
        }
        fun pending() = manager.getWorkInfosForUniqueWork(tag).get(10, TimeUnit.SECONDS).single()
        try {
            queue.enqueue(manager, tag, push = false).result.get(10, TimeUnit.SECONDS)
            initial = false
            val original = pending()
            assertEquals(NetworkType.CONNECTED, original.constraints.requiredNetworkType)
            repeat(5) {
                queue.enqueue(manager, tag, push = true).result.get(10, TimeUnit.SECONDS)
            }
            val kept = pending()
            assertEquals(original.id, kept.id)
            assertEquals(WorkInfo.State.ENQUEUED, kept.state)
            assertEquals(0, kept.runAttemptCount)
        } finally {
            manager.cancelUniqueWork(tag).result.get(10, TimeUnit.SECONDS)
        }
    }

    @Test
    fun badManifestNeverStartsDownloadsOrAdvancesLastCheck() = runBlocking {
        preferences.recordUpdateCheck(now.minusDays(8))
        assertTrue(repository.needsRepair())
        manifest = { Response.error(503, "".toResponseBody()) }
        assertEquals(SyncResult.Retry, sync())
        manifest = { Response.success(null) }
        assertEquals(SyncResult.Failure, sync())
        for (invalid in listOf(
            emptyList(), listOf(italian, italian), listOf(italian, english.copy(type = "other")),
            listOf(italian.copy(fileName = "../other.json")), listOf(italian.copy(url = "")),
            listOf(italian.copy(lastUpdated = null))
        )) {
            manifest = { Response.success(invalid) }
            assertEquals(SyncResult.Failure, sync())
        }
        assertTrue(calls.isEmpty())
        assertNull(dao.getResource(name))
        assertEquals(now.minusDays(8).millis, preferences.lastUpdateCheck.first()?.millis)
    }

    @Test
    fun failedResponsesCannotReplaceValidContent() = runBlocking {
        files.save(name, labels("Salve"))
        val previous = File(directory, name).readBytes()
        download = { Response.error(404, "".toResponseBody()) }
        assertEquals(SyncResult.Failure, sync())
        download = { Response.success(null) }
        assertEquals(SyncResult.Failure, sync())
        download = { throw JsonSyntaxException("truncated") }
        assertEquals(SyncResult.Failure, sync())
        for (bad in listOf(
            JsonObject(), JsonObject().apply { addProperty("error", "server") },
            labels(""), labels("bad").apply { addProperty("left", 3) },
            labels("bad").apply { addProperty("lensesLeft", "%s") },
            labels("bad").apply { addProperty("lensesUsed", "missing placeholder") }
        )) {
            download = { Response.success(bad) }
            assertEquals(SyncResult.Failure, sync())
        }
        assertArrayEquals(previous, File(directory, name).readBytes())
        assertNull(requireNotNull(dao.getResource(name)).lastSynchronized)
        assertNull(preferences.lastUpdateCheck.first())
    }

    @Test
    fun offlineTimeoutAndCancellationLeaveOldFilePending() = runBlocking {
        files.save(name, labels("Salve"))
        for (failure in listOf(UnknownHostException(), SocketTimeoutException(), IOException("connection reset"))) {
            download = { throw failure }
            assertEquals(SyncResult.Retry, sync())
        }
        download = { throw CancellationException("stopped") }
        try {
            sync()
            fail("Cancellation lost")
        } catch (_: CancellationException) {
            assertEquals("Salve", files.load(name)["hi"])
        }
        assertNull(preferences.lastUpdateCheck.first())
        assertTrue(repository.needsRepair())
        assertEquals(4, calls.size)
    }

    @Test
    fun retryOnlyFetchesMissingVersionAndUsesServerClock() = runBlocking {
        manifest = { Response.success(listOf(italian, english)) }
        download = { url ->
            if (url == "it.json") Response.error(503, "".toResponseBody())
            else Response.success(labels("Hello"))
        }
        assertEquals(SyncResult.Retry, sync())
        assertNull(preferences.lastUpdateCheck.first())
        assertEquals(version.millis, dao.getResource("lang-en.json")?.lastSynchronized?.millis)
        assertNull(dao.getResource(name)?.lastSynchronized)
        download = { Response.success(labels("Salve")) }
        assertEquals(SyncResult.Success, sync())
        assertEquals(SyncResult.Success, sync())
        assertEquals(listOf("it.json", "en.json", "it.json"), calls)
        assertEquals(now.millis, preferences.lastUpdateCheck.first()?.millis)
        assertEquals(version.millis, dao.getResource(name)?.lastSynchronized?.millis)
        assertFalse(repository.needsRepair())
        assertEquals("Salve", files.load(name)["hi"])
        assertEquals("Sinistra", files.load(name)["left"])
    }

    @Test
    fun changedUrlAtTheSameRevisionStaysPendingUntilTheNewFileIsVerified() = runBlocking {
        download = { Response.success(labels("Prima")) }
        assertEquals(SyncResult.Success, sync())
        val lastCheck = now.minusDays(8)
        preferences.recordUpdateCheck(lastCheck)
        manifest = { Response.success(listOf(italian.copy(url = "new.json"))) }
        download = { throw IOException("offline") }
        assertEquals(SyncResult.Retry, sync())
        assertEquals(lastCheck.millis, preferences.lastUpdateCheck.first()?.millis)
        assertTrue(repository.needsRepair())
        assertNull(dao.getResource(name)?.lastSynchronized)
        assertEquals("Prima", files.load(name)["hi"])

        download = { Response.success(labels("Dopo")) }
        repeat(2) { assertEquals(SyncResult.Success, sync()) }
        assertEquals(listOf("it.json", "new.json", "new.json"), calls)
        assertEquals("Dopo", files.load(name)["hi"])
        assertEquals("new.json", dao.getResource(name)?.url)
        assertEquals(version.millis, dao.getResource(name)?.lastSynchronized?.millis)
        assertEquals(now.millis, preferences.lastUpdateCheck.first()?.millis)
        assertFalse(repository.needsRepair())
    }

    @Test
    fun staleManifestCannotConfirmAnUnverifiedUrlAfterAFailedDownload() = runBlocking {
        assertEquals(SyncResult.Success, sync())
        val moved = italian.copy(url = "new.json")
        manifest = { Response.success(listOf(moved)) }
        download = { throw IOException("offline") }
        assertEquals(SyncResult.Retry, sync())
        manifest = { Response.success(listOf(moved.copy(lastUpdated = version.minusDays(1)))) }
        assertEquals(SyncResult.Success, sync())
        assertEquals("Nuovo", files.load(name)["hi"])
        manifest = { Response.success(listOf(moved)) }
        download = { Response.success(labels("Dopo")) }
        assertEquals(SyncResult.Success, sync())
        assertEquals(listOf("it.json", "new.json", "new.json"), calls)
        assertEquals("Dopo", files.load(name)["hi"])
    }

    @Test
    fun staleManifestCannotReplaceVerifiedFilesEvenAfterAnInterruptedUpgrade() = runBlocking {
        assertEquals(SyncResult.Success, sync())
        manifest = { Response.success(listOf(italian.copy(lastUpdated = version.plusDays(1)))) }
        download = { throw IOException("offline") }
        assertEquals(SyncResult.Retry, sync())
        assertTrue(repository.needsRepair())
        manifest = { Response.success(listOf(italian.copy(lastUpdated = version.minusDays(1)))) }
        download = { Response.success(labels("Vecchio")) }
        repeat(2) { assertEquals(SyncResult.Success, sync()) }
        assertEquals(2, calls.size)
        assertEquals("Nuovo", files.load(name)["hi"])
        assertEquals(version.millis, dao.getResource(name)?.lastSynchronized?.millis)
        assertFalse(repository.needsRepair())
    }

    @Test
    fun omittedLanguageRetainsItsRevisionWhenAnOlderManifestReintroducesIt() = runBlocking {
        assertEquals(SyncResult.Success, sync())
        manifest = { Response.success(listOf(english)) }
        assertEquals(SyncResult.Success, sync())
        assertNull(dao.getResource(name))
        manifest = { Response.success(listOf(italian.copy(lastUpdated = version.minusDays(1)))) }
        download = { Response.success(labels("Vecchio")) }
        assertEquals(SyncResult.Success, sync())
        assertEquals(listOf("it.json", "en.json"), calls)
        assertEquals("Nuovo", files.load(name)["hi"])
        assertEquals(version.millis, dao.getResource(name)?.lastSynchronized?.millis)
        assertFalse(repository.needsRepair())
    }

    @Test
    fun verifiedLegacyFileKeepsItsRevisionWhenItsRowIsRetired() = runBlocking {
        files.save(name, labels("Salve"))
        dao.update(italian.map().map())
        assertEquals(1, dao.markInstalled(name, version.millis, "it.json"))
        manifest = { Response.success(listOf(english)) }
        assertEquals(SyncResult.Success, sync())
        assertNull(dao.getResource(name))
        assertEquals(version.millis, files.installedRevision(name, null))
        assertEquals("Salve", files.load(name)["hi"])
    }

    @Test
    fun committedFileSurvivesFailedMetadataWriteAndStaleManifest() = runBlocking {
        val db = database.openHelper.writableDatabase
        db.execSQL(
            """CREATE TRIGGER interrupt BEFORE UPDATE OF sync_date ON resources
               WHEN NEW.sync_date = NEW.last_updated BEGIN SELECT RAISE(ABORT, 'interrupted'); END"""
        )
        assertEquals(SyncResult.Failure, sync())
        assertNull(requireNotNull(dao.getResource(name)).lastSynchronized)
        assertEquals("Nuovo", files.load(name)["hi"])
        db.execSQL("DROP TRIGGER interrupt")
        manifest = { Response.success(listOf(italian.copy(lastUpdated = version.minusDays(1)))) }
        download = { Response.success(labels("Vecchio")) }
        assertEquals(SyncResult.Success, sync())
        assertEquals(listOf("it.json"), calls)
        assertEquals("Nuovo", files.load(name)["hi"])
        assertEquals(version.millis, dao.getResource(name)?.lastSynchronized?.millis)
        assertFalse(repository.needsRepair())
    }

    @Test
    fun obsoletePendingRowsRetireOnlyAfterACompleteSyncAndLeaveCachedFilesReadable() = runBlocking {
        files.save(name, labels("Salve"))
        dao.update(italian.map().map())
        manifest = { Response.success(listOf(english)) }
        download = { throw IOException("offline") }
        assertEquals(SyncResult.Retry, sync())
        assertNotNull(dao.getResource(name))
        download = { Response.success(labels("Hello")) }
        assertEquals(SyncResult.Success, sync())
        assertNull(dao.getResource(name))
        assertEquals("Salve", files.load(name)["hi"])
        assertFalse(repository.needsRepair())
    }

    @Test
    fun legacyLabelsCannotOverrideTheFixedDayIntervals() = runBlocking {
        files.save(name, labels("Salve").apply {
            addProperty("quarterly", "Qudrimestrali")
            addProperty("bimonthly", "Bimensili")
        })
        files.save("lang-en.json", labels("Hello").apply { addProperty("quarterly", "Quarterly") })
        assertEquals("Salve", files.load(name)["hi"])
        assertEquals("Quadrimestrali", files.load(name)["quarterly"])
        assertEquals("Bimestrali", files.load(name)["bimonthly"])
        assertEquals("Four-month", files.load("lang-en.json")["quarterly"])
    }

    @Test
    fun corruptOrMissingCacheFallsBackAndIsRepairedEvenWithCurrentMetadata() = runBlocking {
        assertEquals(SyncResult.Success, sync())
        val target = File(directory, name)
        for (bad in listOf("null", "{", "[]", "{}", null)) {
            if (bad == null) target.delete() else target.writeText(bad)
            assertEquals("Ciao", files.load(name)["hi"])
            assertTrue(repository.needsRepair())
            assertEquals(SyncResult.Success, sync())
            assertEquals("Nuovo", files.load(name)["hi"])
        }
        assertEquals("Hi", files.load("lang-fr.json")["hi"])
        assertEquals(6, calls.size)
    }

    @Test
    fun interruptedWriteKeepsPreviousTranslationAndPendingMetadataIsRetried() = runBlocking {
        files.save(name, labels("Salve"))
        val target = AtomicFile(File(directory, name))
        // Simulate process death before finishWrite or failWrite.
        target.startWrite().use { it.write("{".toByteArray()) }
        assertEquals("Salve", files.load(name)["hi"])
        val pending = italian.map()
        dao.update(pending.map())
        assertTrue(repository.needsRepair())
        assertEquals(SyncResult.Success, sync())
        assertEquals("Nuovo", files.load(name)["hi"])
        assertFalse(repository.needsRepair())
    }

    @Test
    fun storageFailureDoesNotCommitSuccess() = runBlocking {
        val blocked = File(directory, "not-a-directory").apply { writeText("existing") }
        val broken = LanguageFiles(blocked) { context.assets.open("languages/$it") }
        val result = syncResources(
            download = { ResourcesRepository(dao, api, broken).synchronize() },
            recordSuccess = { preferences.recordUpdateCheck(now) }
        )
        assertEquals(SyncResult.Retry, result)
        assertEquals("existing", blocked.readText())
        assertNull(preferences.lastUpdateCheck.first())
        assertNull(requireNotNull(dao.getResource(name)).lastSynchronized)
    }
}

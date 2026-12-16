package sr.app.mylenses.utils.data.curiosities

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val highWater = longPreferencesKey("revision")

internal val Context.curiositiesStore by preferencesDataStore(
    name = "curiosities",
    corruptionHandler = ReplaceFileCorruptionHandler { preferencesOf(highWater to 0L) },
    produceMigrations = { listOf(RetireDictionaries(it)) }
)

// Delete only obsolete cache files, never lens data or other preferences.
internal class RetireDictionaries(context: Context) : DataMigration<Preferences> {
    private val languages = File(context.filesDir, "resources/languages")
    private val timestamp = context.preferencesDataStoreFile("sync")

    override suspend fun shouldMigrate(currentData: Preferences) = languages.exists() || timestamp.exists()
    override suspend fun migrate(currentData: Preferences) = currentData
    override suspend fun cleanUp() {
        val dictionary = Regex("lang-[a-z]{2,3}[.]json([.](new|bak))?")
        languages.listFiles()?.filter { it.isFile && dictionary.matches(it.name) }?.forEach { it.delete() }
        languages.delete() // succeeds only if empty
        timestamp.delete()
    }
}

internal enum class SyncOutcome { Success, Retry, Rejected }

// null on the UI flow means first install. Empty means loading, withdrawn or awaiting cache repair.
internal class CuriositiesRepository(
    private val store: DataStore<Preferences>,
    private val client: CuriositiesClient = ContentHttpClient(),
    private val now: () -> Long = System::currentTimeMillis,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val mutex = Mutex()
    private val body = stringPreferencesKey("bundle")
    private val checked = longPreferencesKey("checked")
    private val failed = longPreferencesKey("failed")

    private fun cached(prefs: Preferences) =
        prefs[body]?.let(::decodePublication)?.takeIf { it.revision == prefs[highWater] }

    val content = store.data.map { prefs ->
        if (prefs[highWater] == null) null else cached(prefs)?.items.orEmpty()
    }.retryWhen { failure, _ ->
        if (failure !is IOException) throw failure
        delay(30_000)
        true
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun due(prefs: Preferences, retry: Boolean): Boolean {
        val time = now()
        if (!retry && prefs[failed]?.let { time - it in 0 until TimeUnit.HOURS.toMillis(1) } == true) return false
        return prefs[checked]?.let { time - it in 0 until TimeUnit.DAYS.toMillis(1) } != true || cached(prefs) == null
    }

    suspend fun isDue() = due(store.data.first(), retry = false)

    suspend fun refresh(retry: Boolean = false): SyncOutcome = mutex.withLock {
        val prefs = store.data.first()
        if (!due(prefs, retry)) return SyncOutcome.Success
        val current = cached(prefs)
        val result = try {
            val reply = client.fetch(current?.etag)
            when {
                reply.status == 304 && current != null && reply.etag == current.etag -> accept(null, null)
                reply.status == 200 -> install(prefs, current, reply)
                reply.status in 500..599 || reply.status == 408 || reply.status == 429 -> SyncOutcome.Retry
                else -> SyncOutcome.Rejected
            }
        } catch (_: IOException) {
            SyncOutcome.Retry
        }
        if (result != SyncOutcome.Success) store.edit { it[failed] = now() }
        result
    }

    private suspend fun install(prefs: Preferences, current: Publication?, reply: Reply): SyncOutcome {
        val raw = reply.body ?: return SyncOutcome.Rejected
        val next = decodePublication(raw) ?: return SyncOutcome.Rejected
        if (next.etag != reply.etag || next.revision < (prefs[highWater] ?: 0L) ||
            (current?.revision == next.revision && current != next)
        ) return SyncOutcome.Rejected
        return accept(raw, next.revision)
    }

    private suspend fun accept(raw: String?, revision: Long?): SyncOutcome {
        // One atomic transaction for the validated snapshot, ETag revision and success time.
        store.edit {
            if (raw != null) {
                it[body] = raw
                it[highWater] = requireNotNull(revision)
            }
            it[checked] = now()
            it.remove(failed)
        }
        return SyncOutcome.Success
    }
}

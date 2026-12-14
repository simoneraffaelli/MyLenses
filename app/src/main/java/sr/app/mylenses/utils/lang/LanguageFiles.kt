package sr.app.mylenses.utils.lang

import android.content.Context
import android.util.AtomicFile
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.Strictness
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import sr.app.mylenses.utils.data.langAssetPath
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

internal class LanguageFiles(
    private val directory: File,
    private val asset: (String) -> InputStream
) {
    constructor(context: Context) : this(File(context.filesDir, "resources/$langAssetPath"), {
        context.assets.open("$langAssetPath$it")
    })

    private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
    private val english by lazy { bundled(langFileName(defaultLanguageLocale.language)) }

    private fun bundled(name: String): Map<String, String> = asset(name).bufferedReader().use {
        requireNotNull(gson.fromJson(it, JsonObject::class.java)).entrySet().associate { entry ->
            entry.key to entry.value.asString
        }
    }

    private fun file(name: String): AtomicFile {
        require(isLanguageFile(name))
        return AtomicFile(File(directory, name))
    }

    private fun valid(json: JsonObject): Boolean {
        if (json.keySet().none { it in english }) return false
        return json.entrySet().all { (key, value) ->
            key.isNotBlank() && value.isJsonPrimitive && value.asJsonPrimitive.isString &&
                value.asString.isNotBlank() && when (key) {
                    "lensesLeft" -> value.asString.count { it == '%' } == 1 && "%d" in value.asString
                    "lensesUsed" -> value.asString.count { it == '|' } == 1
                    "lensesDeadlineRespected" -> value.asString.count { it == '|' } == 2
                    else -> true
                }
        }
    }

    private data class CachedLanguage(val labels: JsonObject, val revision: Long?)

    private fun cached(name: String): CachedLanguage? = try {
        file(name).openRead().bufferedReader().use {
            val json = gson.fromJson(it, JsonObject::class.java) ?: return@use null
            // Legacy files contain only the flat dictionary.
            if (valid(json)) return@use CachedLanguage(json, null)
            val labels = json.get("labels")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@use null
            val revision = json.get("revision")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
                ?.asString?.toLongOrNull() ?: return@use null
            labels.takeIf(::valid)?.let { CachedLanguage(it, revision) }
        }
    } catch (_: IOException) {
        null
    } catch (_: JsonParseException) {
        null
    }

    @Synchronized
    fun load(name: String): Map<String, String> {
        val result = english.toMutableMap()
        if (name != langFileName(defaultLanguageLocale.language)) {
            try {
                result.putAll(bundled(name))
            } catch (_: FileNotFoundException) {
                // A missing locale still has the English defaults.
            }
        }
        cached(name)?.labels?.entrySet()?.forEach { (key, value) ->
            // Older downloads can otherwise bring back the wrong interval or a known typo.
            val text = value.asString
            val obsolete = when (name) {
                "lang-it.json" -> when (key) {
                    "quarterly" -> text == "Qudrimestrali"
                    "bimonthly" -> text == "Bimensili"
                    "notifChannelName" -> text == "Promemora Lenti"
                    "notifChannelDescription" -> "dela scadenza" in text
                    "lensesDeadlineRespected" -> "la date di scadenza" in text
                    else -> false
                }
                "lang-en.json" -> key == "quarterly" && text == "Quarterly"
                else -> false
            }
            if (!obsolete) result[key] = text
        }
        return result
    }

    @Synchronized
    fun isValid(name: String) = cached(name) != null

    suspend fun installedRevision(name: String, legacy: Long?): Long? {
        val existing = synchronized(this) { cached(name) } ?: return null
        existing.revision?.let { return it }
        // Preserve a verified legacy revision before Room removes or replaces its row.
        if (legacy != null) save(name, existing.labels, legacy)
        return legacy
    }

    suspend fun save(name: String, json: JsonObject, revision: Long? = null) {
        require(valid(json)) { "Invalid language resource: $name" }
        val context = currentCoroutineContext()
        val content = if (revision == null) json else JsonObject().apply {
            addProperty("revision", revision)
            add("labels", json)
        }
        val bytes = content.toString().toByteArray()
        synchronized(this) {
            context.ensureActive()
            val target = file(name)
            val output = target.startWrite()
            try {
                output.write(bytes)
                context.ensureActive()
            } catch (failure: Throwable) {
                target.failWrite(output)
                throw failure
            }
            target.finishWrite(output)
            // AtomicFile can log a failed rename without throwing. Confirm the committed bytes.
            if (!target.readFully().contentEquals(bytes)) throw IOException("Could not save $name")
        }
    }
}

private val languageName = Regex("lang-[a-z]{2,3}\\.json")

internal fun isLanguageFile(name: String) = languageName.matches(name)

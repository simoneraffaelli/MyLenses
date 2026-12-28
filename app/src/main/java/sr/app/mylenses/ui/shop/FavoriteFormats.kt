package sr.app.mylenses.ui.shop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import sr.app.mylenses.utils.data.store.PRODUCT_ID
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct
import java.io.IOException

// Internal DataStore schema, independent of the wire contract and separate from beta favorites.
private const val FAVORITE_SCOPE = "v3-$SHOP_MARKET"
internal const val FAVORITES_FILE = "shop-favorites-$FAVORITE_SCOPE.preferences_pb"

// The preferences file is local to this installation. Never persist a quote, URL or stock count.
@Serializable
internal data class FavoriteFormat(
    @SerialName("variant_id") val id: String,
    val name: String,
    val brand: String,
    val format: StoreFormat
) {
    init {
        require(PRODUCT_ID.matches(id) && PRODUCT_ID.matches(format.formatId) && name.isNotBlank())
    }

    val key get() = "$id/${format.formatId}/${format.pack}/${format.boxes}"

    // A redirect belongs to this revision only. Keep the saved ID intact if a merge is later undone.
    fun match(product: StoreProduct): StoreOption? {
        if (product.id != id || product.variantId != id) return null
        val candidates = product.options.filter {
            it.formatId == format.formatId || format.formatId in it.aliases
        }
        val exact = candidates.singleOrNull { it.boxes == format.boxes && it.pack == format.pack } ?: return null
        return exact.takeIf { candidates.all { it.formatId == exact.formatId && it.pack == exact.pack } }
    }

    fun resolve(products: List<StoreProduct>): Comparison? {
        val product = products.singleOrNull { it.id == id } ?: return null
        val option = match(product) ?: return null
        return Comparison(product.id, product.name, option.format)
    }
}

internal data class FavoriteList(
    val entries: List<FavoriteFormat> = emptyList(),
    val linked: FavoriteFormat? = null,
    val failed: Boolean = false
) {
    fun filter(query: String): List<FavoriteFormat> {
        val terms = query.trim().split(Regex("\\s+"))
        return entries.filter { item ->
            val label = item.brand + " " + item.name
            terms.all { label.contains(it, ignoreCase = true) }
        }.sortedByDescending { it == linked }
    }

    fun matching(product: StoreProduct, format: StoreFormat) = entries.filter { it.match(product)?.format == format }

    // Stocks are individual lenses across all products. There is no inferred model or prescription.
    fun lowStock(count: Int?) = linked?.takeIf { count != null && count in 0..2 }
}

internal class FavoritePreferences(private val store: DataStore<Preferences>) {
    private val saved = stringSetPreferencesKey("formats-$FAVORITE_SCOPE")
    private val linked = stringPreferencesKey("linked-$FAVORITE_SCOPE")

    private fun read(prefs: Preferences): FavoriteList {
        val entries = prefs[saved].orEmpty().mapNotNull { raw ->
            try {
                Json.decodeFromString<FavoriteFormat>(raw)
            } catch (_: IllegalArgumentException) {
                null
            }
        }.distinctBy { it.key }.sortedBy { it.name }
        return FavoriteList(entries, entries.firstOrNull { it.key == prefs[linked] })
    }

    val state: Flow<FavoriteList> = store.data.map(::read).distinctUntilChanged().catch {
        if (it !is IOException) throw it
        emit(FavoriteList(failed = true))
    }

    suspend fun save(item: FavoriteFormat, enabled: Boolean) {
        store.edit { prefs ->
            val entries = read(prefs).entries.filterNot { it.key == item.key }
            val updated = if (enabled) entries + item else entries
            prefs[saved] = updated.mapTo(mutableSetOf()) { Json.encodeToString(it) }
            if (!enabled && prefs[linked] == item.key) prefs.remove(linked)
        }
    }

    suspend fun link(item: FavoriteFormat, enabled: Boolean) {
        store.edit { prefs ->
            if (enabled && read(prefs).entries.any { it.key == item.key }) prefs[linked] = item.key
            if (!enabled && prefs[linked] == item.key) prefs.remove(linked)
        }
    }
}

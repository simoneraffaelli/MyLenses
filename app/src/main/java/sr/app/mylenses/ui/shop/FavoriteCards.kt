package sr.app.mylenses.ui.shop

import android.database.sqlite.SQLiteException
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.store.StoreProduct

internal val shopFavorites by lazy {
    FavoritePreferences(PreferenceDataStoreFactory.create {
        MyLensesApp.instance.noBackupFilesDir.resolve(FAVORITES_FILE)
    })
}

internal class FavoriteControls(
    val data: FavoriteList?,
    val stocks: Int?,
    val save: (FavoriteFormat, Boolean) -> Unit,
    val link: (FavoriteFormat, Boolean) -> Unit
)

@Composable
internal fun favoriteControls(): FavoriteControls {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by shopFavorites.state.collectAsStateWithLifecycle(initialValue = null)
    // Only subscribe while the user is in the shop and has explicitly chosen one saved format.
    val count = if (data?.linked != null) {
        val stocks = remember {
            RepositoryManager.lensesRepository.stocks.catch {
                if (it !is IOException && it !is SQLiteException) throw it
            }
        }
        stocks.collectAsStateWithLifecycle(initialValue = null).value
    } else null

    fun write(action: suspend FavoritePreferences.() -> Unit) {
        scope.launch {
            try {
                shopFavorites.action()
            } catch (_: IOException) {
                Toast.makeText(context, R.string.save_error, Toast.LENGTH_SHORT).show()
            }
        }
    }
    return FavoriteControls(data, count,
        save = { item, enabled -> write { save(item, enabled) } },
        link = { item, enabled -> write { link(item, enabled) } }
    )
}

@Composable
internal fun FavoriteAction(selection: Comparison, state: ShopState, controls: FavoriteControls) {
    val data = controls.data ?: return
    if (data.failed || selection.name.isBlank()) return
    val product = state.product(selection.id) ?: return
    if (product.options.none { it.format == selection.format }) return
    val matches = data.matching(product, selection.format)
    // Merged bookmarks must remain individually removable in Favorites.
    if (matches.size > 1) return
    val item = matches.singleOrNull() ?: FavoriteFormat(product.variantId, product.name, product.brand, selection.format)
    val saved = matches.isNotEmpty()
    IconButton(onClick = { controls.save(item, !saved) }) {
        Icon(
            painterResource(if (saved) R.drawable.ic_indaco_saved else R.drawable.ic_indaco_save),
            stringResource(if (saved) R.string.favorite_remove else R.string.favorite_add),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
internal fun FavoriteFormatSheet(product: StoreProduct, controls: FavoriteControls, close: () -> Unit) {
    val data = controls.data ?: return
    ShopSheet(stringResource(R.string.catalog_save), close) {
        SheetHeading(product.name)
        for (option in product.options) {
            val matches = data.matching(product, option.format)
            val item = matches.singleOrNull() ?: FavoriteFormat(product.variantId, product.name, product.brand, option.format)
            val saved = matches.isNotEmpty()
            Row(
                Modifier.fillMaxWidth().toggleable(saved, enabled = matches.size <= 1, role = Role.Checkbox) {
                    controls.save(item, it)
                }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(formatLabel(option.format, product.options), style = MaterialTheme.typography.titleMedium)
                    if (matches.size > 1) Caption(stringResource(R.string.favorite_merged))
                    option.best?.let {
                        Caption(price(requireNotNull(it.totalCents)) + " · " + unitLabel(it))
                        QuoteStatus(it)
                    }
                }
                Icon(
                    painterResource(if (saved) R.drawable.ic_indaco_saved else R.drawable.ic_indaco_save),
                    null, tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.catalog_done)) }
    }
}

@Composable
internal fun SavedList(
    state: ShopState,
    model: ShopViewModel,
    favorites: FavoriteControls,
    header: @Composable () -> Unit
) {
    val list = remember(model) { LazyListState() }
    val entries = favorites.data?.entries.orEmpty()
    val idsByKey = remember(entries) { entries.associate { it.key to it.id } }
    // A composed row may only be prefetched. Resolve the visible IDs, including
    // multiple formats of the same variant just once, without the catalog query.
    val ready = state.context != null && !state.busy && !state.renewing && state.comparison == null
    LaunchedEffect(model, list, idsByKey, ready) {
        snapshotFlow {
            val layout = list.layoutInfo
            layout.visibleItemsInfo.mapNotNull { item ->
                if (item.offset >= layout.viewportEndOffset || item.offset + item.size <= layout.viewportStartOffset) null
                else idsByKey[item.key as? String]
            }.distinct()
        }.collect { model.visibleFavorites(it) }
    }
    Column {
        val limit = state.dismissedLimit
        if (limit != null) ShopNotice(state, model::refresh, limit)
        else state.favoriteFailure?.let { ShopNotice(state, model::retryFavorites, it) }
        LazyColumn(
            state = list,
            modifier = Modifier.testTag("shop-saved"),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "saved-header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    header()
                    if (state.failure != null || state.status != null) ShopNotice(state, model::refresh)
                    SheetHeading(stringResource(R.string.home_your_lenses))
                }
            }
            favoriteItems(favorites, state, "", model::compare)
        }
    }
}

internal fun LazyListScope.favoriteItems(
    controls: FavoriteControls,
    state: ShopState,
    query: String,
    compare: (Comparison) -> Unit
) {
    val data = controls.data
    if (data == null) {
        item { ShopLoading() }
        return
    }
    val entries = data.filter(query)
    val label = when {
        data.failed -> R.string.favorite_failed
        data.entries.isEmpty() -> R.string.favorite_empty
        entries.isEmpty() -> R.string.shop_no_matches
        else -> R.string.favorite_about
    }
    if (entries.isEmpty()) item { Caption(stringResource(label)) }
    items(entries, key = { it.key }) { item ->
        val linked = item == data.linked
        val product = state.product(item.id)
        val option = product?.let(item::match)
        IndacoPanel {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (product != null) {
                        PackIllustration(product, item.format.pack, Modifier.weight(.42f).padding(end = 10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(product?.brand ?: item.brand, style = MaterialTheme.typography.bodyMedium)
                        Text(product?.name ?: item.name, style = MaterialTheme.typography.titleLarge)
                        if (product != null) Caption(classification(product))
                        val packLabel = if (option != null) {
                            formatLabel(option.format, product.options)
                        } else formatLabel(item.format)
                        Text(packLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { controls.save(item, false) }) {
                        Icon(painterResource(R.drawable.ic_indaco_saved), stringResource(R.string.favorite_remove),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (linked && data.lowStock(controls.stocks) != null) {
                    val count = requireNotNull(controls.stocks)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_indaco_stock), null, tint = MaterialTheme.colorScheme.primary)
                        Text(pluralStringResource(R.plurals.favorite_low, count, count))
                    }
                }
                if (product != null && option != null) {
                    option.best?.let { best ->
                        HorizontalDivider()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(price(requireNotNull(best.totalCents)), style = MaterialTheme.typography.titleLarge)
                            if (option.discounted) DropBadge()
                        }
                        Caption(stringResource(R.string.shop_delivered) + " · " + unitLabel(best))
                        QuoteStatus(best)
                        if (option.discounted) option.usualCents?.let { Caption(stringResource(R.string.catalog_usual, price(it))) }
                    }
                    Button(
                        onClick = { compare(product.select(option)) },
                        enabled = !state.busy && !state.waiting,
                        modifier = Modifier.fillMaxWidth().testTag("shop-saved-${item.key}")
                    ) {
                        Text(stringResource(R.string.shop_compare))
                        Icon(painterResource(R.drawable.ic_indaco_next), null)
                    }
                } else {
                    when {
                        product != null -> Caption(stringResource(R.string.catalog_format_withdrawn))
                        item.id in state.missingIds -> Caption(stringResource(R.string.favorite_unavailable))
                        state.favoriteFailure != null || state.failure != null -> Caption(stringResource(R.string.shop_error))
                        state.favoriteLoading || state.busy -> Caption(stringResource(R.string.shop_loading))
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().toggleable(value = linked, role = Role.Switch,
                        onValueChange = { controls.link(item, it) }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.favorite_link), style = MaterialTheme.typography.bodyLarge)
                        if (linked && data.lowStock(controls.stocks) == null) controls.stocks?.let { count ->
                            Text(pluralStringResource(R.plurals.favorite_count, count, count),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Switch(checked = linked, onCheckedChange = null)
                }
            }
        }
    }
    if (entries.isNotEmpty()) item { Caption(stringResource(label)) }
}

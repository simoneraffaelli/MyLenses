package sr.app.mylenses.ui.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.R
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreError

@Composable
internal fun ShopDestination(access: StateFlow<Boolean>, model: @Composable () -> ShopViewModel) {
    val enabled by access.collectAsStateWithLifecycle()
    // Keep creation lazy. Removing ShopRoute disposes its lifecycle effect and cancels all reads.
    if (enabled) ShopRoute(model()) else ShopScreen(message = stringResource(R.string.shop_coming_soon))
}

@Composable
internal fun ShopRoute(model: ShopViewModel) {
    val state by model.uiState.collectAsState()
    LifecycleResumeEffect(model) {
        model.start()
        onPauseOrDispose { model.stop() }
    }
    if (state.failure?.reason == StoreError.ANDROID_UNAVAILABLE) {
        IndacoPage { ShopNotice(state, model::refresh) }
        return
    }

    var query by remember { mutableStateOf("") }
    val favorites = favoriteControls()
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable(stateSaver = SelectionSaver) { mutableStateOf(CatalogSelection()) }
    var group by remember { mutableStateOf<FilterGroup?>(null) }
    var info by rememberSaveable { mutableStateOf(false) }
    var savingId by remember { mutableStateOf<String?>(null) }
    val products = state.products
    val current = remember(filters, products) { filters.restrictTo(products) }
    val groups = remember(products, current, query) {
        filterProducts(products, query).filter(current::matches).groupBy { it.brand }
    }
    key(savedOnly) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ShopHeader(state, model::refresh) { info = true } }
            item { ShopTabs(savedOnly, favorites.data?.lowStock(favorites.stocks) != null) { savedOnly = it } }
            if (state.context == null) {
                item {
                    if (state.failure == null && state.status == null) ShopLoading()
                    else ShopNotice(state, model::refresh)
                }
                if (!savedOnly) return@LazyColumn
            }
            if (savedOnly) {
                item { SheetHeading(stringResource(R.string.home_your_lenses)) }
                favoriteItems(favorites, state, "", model::compare)
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShopSearch(query, Modifier.weight(1f)) { query = it.take(80) }
                            IconButton(
                                onClick = { group = FilterGroup.ALL },
                                modifier = Modifier.size(48.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            ) {
                                Icon(painterResource(R.drawable.ic_indaco_tune), stringResource(R.string.catalog_filters),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        QuickFilters(current, open = { group = it }, reset = { filters = CatalogSelection() })
                    }
                }
                if (groups.isEmpty()) item { NoMatches() }
                for ((brand, models) in groups) {
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(brand, Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                            Caption(models.size.toString())
                        }
                    }
                    items(models, key = { it.id }) { product ->
                        ProductCard(
                            product, current.drops, favorites,
                            onSave = { savingId = product.id }, compare = model::compare
                        )
                    }
                }
            }
            if (state.context != null) item {
                Caption(stringResource(if (BuildConfig.DEBUG) R.string.shop_demo_info else R.string.shop_estimate))
            }
        }
    }
    if (info) ShopInformation { info = false }
    if (state.context != null) {
        group?.let {
            FilterSheet(it, current, products, query, apply = { next -> filters = next; group = null }) { group = null }
        }
        products.find { it.id == savingId }?.let {
            FavoriteFormatSheet(it, favorites) { savingId = null }
        }
    }
    state.comparison?.let { selection ->
        products.find { it.id == selection.id }?.let { product ->
            ProductDetail(product, selection, state, savedOnly, model, favorites)
        }
    }
}

private val SelectionSaver = Saver<CatalogSelection, String>(
    save = { Json.encodeToString(it) },
    restore = { Json.decodeFromString<CatalogSelection>(it) }
)

@Composable
private fun ShopHeader(state: ShopState, refresh: () -> Unit, showInfo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.nav_shop),
                    Modifier.weight(1f, fill = false).semantics { heading() },
                    color = colors.onSurface,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 17.sp, maxFontSize = 32.sp)
                )
                IconButton(onClick = showInfo) {
                    Icon(
                        painterResource(R.drawable.ic_indaco_info), stringResource(R.string.catalog_info_open),
                        Modifier.size(22.dp), tint = colors.primary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_indaco_location), stringResource(R.string.shop_italy),
                    Modifier.size(17.dp), tint = colors.primary)
                Text(
                    stringResource(R.string.catalog_market), Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp)
                )
            }
            if (state.context != null) {
                IconButton(
                    onClick = refresh, enabled = !state.busy,
                    modifier = Modifier.padding(start = 6.dp).size(48.dp).background(colors.surfaceContainer, CircleShape)
                ) {
                    Icon(painterResource(R.drawable.ic_indaco_refresh), stringResource(R.string.shop_refresh),
                        tint = colors.onSurface)
                }
            }
        }
        if (BuildConfig.DEBUG) Caption(stringResource(R.string.shop_demo))
    }
}

@Composable
private fun ShopSearch(query: String, modifier: Modifier, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.shop_search)) },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedBorderColor = Color.Transparent
        ),
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_indaco_search), null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_indaco_close), stringResource(R.string.shop_clear))
                }
            }
        }
    )
}

@Composable
private fun NoMatches() {
    Text(stringResource(R.string.shop_no_matches), color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ShopTabs(savedOnly: Boolean, low: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = CircleShape) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
            for (label in listOf(R.string.shop_catalog, R.string.favorite_tab)) {
                val favoritesTab = label == R.string.favorite_tab
                val selected = favoritesTab == savedOnly
                val tint = if (selected) colors.onPrimary else colors.onSurface
                Row(
                    Modifier.weight(1f).clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceContainer)
                        .selectable(selected, role = Role.Tab) { onSelect(favoritesTab) }
                        .heightIn(min = 46.dp).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (favoritesTab) {
                        Icon(
                            painterResource(if (low) R.drawable.ic_indaco_stock else R.drawable.ic_indaco_save),
                            if (low) stringResource(R.string.favorite_show) else null,
                            Modifier.size(18.dp), tint = tint
                        )
                    }
                    Text(
                        stringResource(label), modifier = Modifier.weight(1f, fill = false),
                        color = tint, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 15.sp),
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
internal fun ShopLoading() {
    Row(
        Modifier.fillMaxWidth().padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.shop_loading), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ShopNotice(state: ShopState, retry: () -> Unit) {
    val label = when (state.status) {
        MarketStatus.EMPTY -> R.string.shop_empty
        MarketStatus.DISABLED -> R.string.shop_disabled
        MarketStatus.UNSUPPORTED -> R.string.shop_unsupported
        else -> when (state.failure?.reason) {
            StoreError.NETWORK -> R.string.shop_network
            StoreError.ATTESTATION_FAILED, StoreError.UNAUTHORIZED -> R.string.shop_auth
            StoreError.ANDROID_UNAVAILABLE -> R.string.shop_paused
            StoreError.RATE_LIMITED, StoreError.ATTESTATION_UNAVAILABLE -> R.string.shop_busy
            StoreError.EXPIRED, StoreError.CATALOG_CHANGED, StoreError.NOT_FOUND -> R.string.shop_changed
            else -> R.string.shop_error
        }
    }
    IndacoPanel {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleLarge)
            val wait = state.failure?.retryAfterSeconds
            if (wait != null) {
                Text(
                    pluralStringResource(R.plurals.shop_wait, wait.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), wait),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Button(onClick = retry, enabled = wait == null) { Text(stringResource(R.string.shop_try)) }
        }
    }
}

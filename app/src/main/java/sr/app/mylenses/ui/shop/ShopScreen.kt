package sr.app.mylenses.ui.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.R
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreResult

@Composable
internal fun ShopDestination(
    access: StateFlow<Boolean>,
    host: LifecycleOwner = LocalLifecycleOwner.current,
    model: @Composable () -> ShopViewModel
) {
    val enabled by access.collectAsStateWithLifecycle()
    // Keep creation lazy. Removing ShopRoute disposes its lifecycle effect and cancels all reads.
    if (enabled) ShopRoute(model(), host) else ShopScreen(message = stringResource(R.string.shop_coming_soon))
}

@Composable
internal fun ShopRoute(
    model: ShopViewModel,
    host: LifecycleOwner = LocalLifecycleOwner.current,
    controls: @Composable () -> FavoriteControls = { favoriteControls() }
) {
    val state by model.uiState.collectAsState()
    // Navigation pauses the scene under the lens editor, but the host and catalog stay visible.
    LifecycleResumeEffect(model, lifecycleOwner = host) {
        model.start()
        onPauseOrDispose { model.stop() }
    }
    if (state.opening) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShopTitle()
            OpeningSkeleton(state.savedOnly)
        }
        return
    }
    if (state.paused) {
        IndacoPage {
            ShopTitle()
            ShopNotice(state, model::refresh)
        }
        return
    }

    val favorites = controls()
    var info by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(FilterGroup.ALL) }
    var savingId by remember(state.context?.revision) { mutableStateOf<String?>(null) }
    val header: @Composable () -> Unit = {
        ShopHeader(state, model::refresh) { info = true }
        ShopTabs(state.savedOnly, favorites.data?.lowStock(favorites.stocks) != null, model::favorites)
    }
    if (state.savedOnly) {
        SavedList(state, model, favorites, header)
    } else {
        CatalogList(state, model, favorites, onSave = { savingId = it }) {
            header()
            CatalogControls(state, model) {
                group = it
                model.editFilters()
            }
        }
    }

    if (info) ShopInformation { info = false }
    if (state.draft != null) FilterSheet(group, state, model)
    if (state.context != null) {
        savingId?.let(state::product)?.let { FavoriteFormatSheet(it, favorites) { savingId = null } }
        state.comparison?.let { selection ->
            state.product(selection.id)?.let { product ->
                ProductDetail(product, selection, state, state.savedOnly, model, favorites)
            }
        }
    }
}

@Composable
private fun CatalogControls(state: ShopState, model: ShopViewModel, open: (FilterGroup) -> Unit) {
    val canFilter = state.context != null && !state.busy && !state.waiting
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Exclude the IME editing buffer as well as the query itself from saved instance state.
            CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                ShopSearch(state, Modifier.weight(1f), model::query, model::submit)
            }
            IconButton(
                onClick = { open(FilterGroup.ALL) },
                enabled = canFilter,
                modifier = Modifier.testTag("shop-filters").size(48.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
            ) {
                Icon(painterResource(R.drawable.ic_indaco_tune), stringResource(R.string.catalog_filters),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (state.invalidQuery) {
            Text(stringResource(R.string.catalog_invalid_query), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        } else Caption(stringResource(R.string.catalog_search_privacy))
        QuickFilters(state.filters, canFilter, open, if (state.waiting) null else model::resetFilters)
        if (state.products.isNotEmpty() && (state.query.isNotBlank() || state.filters.active)) {
            Caption(stringResource(R.string.catalog_results, state.total))
        }
    }
}

@Composable
private fun ShopTitle(modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.nav_shop),
            Modifier.semantics { heading() },
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 17.sp, maxFontSize = 32.sp)
        )
    }
}

@Composable
private fun ShopHeader(state: ShopState, refresh: () -> Unit, showInfo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                ShopTitle(Modifier.weight(1f, fill = false))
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
                    onClick = refresh, enabled = !state.busy && !state.renewing && !state.waiting,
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
private fun ShopSearch(
    state: ShopState,
    modifier: Modifier,
    onChange: (String) -> Unit,
    submit: () -> Unit
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = state.query,
        enabled = !state.waiting,
        isError = state.invalidQuery,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.shop_search)) },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedBorderColor = Color.Transparent
        ),
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.testTag("shop-search"),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            submit()
            focus.clearFocus()
        }),
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_indaco_search), null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingIcon = if (state.query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }, enabled = !state.waiting) {
                    Icon(painterResource(R.drawable.ic_indaco_close), stringResource(R.string.shop_clear))
                }
            }
        }
    )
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
                    Modifier.weight(1f).testTag(if (favoritesTab) "shop-favorites" else "shop-all").clip(CircleShape)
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
internal fun ShopNotice(
    state: ShopState,
    retry: () -> Unit,
    failure: StoreResult.Failure? = state.failure
) {
    val label = when (state.status) {
        MarketStatus.EMPTY -> R.string.shop_empty
        MarketStatus.DISABLED -> R.string.shop_disabled
        MarketStatus.UNSUPPORTED -> R.string.shop_unsupported
        else -> when (failure?.reason) {
            StoreError.NETWORK -> R.string.shop_network
            StoreError.ATTESTATION_FAILED, StoreError.UNAUTHORIZED -> R.string.shop_auth
            StoreError.ANDROID_UNAVAILABLE -> R.string.shop_paused
            StoreError.RATE_LIMITED, StoreError.ATTESTATION_UNAVAILABLE, StoreError.CATALOG_UNAVAILABLE -> R.string.shop_busy
            StoreError.EXPIRED, StoreError.CATALOG_CHANGED, StoreError.NOT_FOUND -> R.string.shop_changed
            else -> R.string.shop_error
        }
    }
    IndacoPanel {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleLarge)
            val wait = failure?.retryAfterSeconds
            if (wait != null) {
                Text(
                    pluralStringResource(R.plurals.shop_wait, wait.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), wait),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Button(onClick = retry, enabled = wait == null, modifier = Modifier.testTag("shop-retry")) {
                Text(stringResource(R.string.shop_try))
            }
        }
    }
}

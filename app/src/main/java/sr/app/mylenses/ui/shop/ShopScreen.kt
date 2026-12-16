package sr.app.mylenses.ui.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreError

@Composable
internal fun ShopRoute(model: ShopViewModel) {
    val state by model.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.start()
        onStopOrDispose { model.stop() }
    }
    if (!state.entered) {
        ShopWelcome(model::enter, model.clicks)
        return
    }

    var query by remember { mutableStateOf("") }
    val favorites = favoriteControls()
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    key(state.tab, savedOnly) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { ShopHeader(state, model::leave, model::refresh) }
            item {
                ShopTabs(state.tab, savedOnly) { tab, favoritesTab ->
                    savedOnly = favoritesTab
                    model.select(tab)
                }
            }
            if (!savedOnly && favorites.data?.lowStock(favorites.stocks) != null) {
                item {
                    LowStockCard(favorites) {
                        query = ""
                        savedOnly = true
                        model.select(ShopTab.CATALOG)
                    }
                }
            }
            if (state.context == null) {
                item { if (state.busy) ShopLoading() else ShopNotice(state, model::refresh) }
                if (!savedOnly) return@LazyColumn
            }
            item { ShopSearch(query) { query = it.take(80) } }
            if (savedOnly) {
                favoriteItems(favorites, state, query, model::compare)
                if (state.context == null) return@LazyColumn
            } else if (state.tab == ShopTab.CATALOG) {
                val matching = filterProducts(state.products, query)
                if (matching.isEmpty()) item { NoMatches() }
                items(matching) { ProductCard(it, model::compare) }
            } else {
                val matching = filterDeals(state.deals, query)
                when {
                    state.deals.isEmpty() -> item {
                        IndacoPanel {
                            Text(stringResource(R.string.shop_no_deals), Modifier.padding(20.dp))
                        }
                    }
                    matching.isEmpty() -> item { NoMatches() }
                }
                items(matching) { DealCard(it, model::compare) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.busy && state.comparison == null) ShopLoading()
                    else if (state.moreDeals != null || state.moreProducts != null) {
                        Button(onClick = model::more, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.shop_more))
                        }
                    }
                    Text(
                        stringResource(if (BuildConfig.DEBUG) R.string.shop_demo_info else R.string.shop_estimate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    state.comparison?.let {
        CompareSheet(it, state.offers, state.busy, model::dismiss, model::sellerUrl, model::sellerOpened) {
            FavoriteAction(it, state, favorites)
        }
    }
}

@Composable
private fun ShopHeader(state: ShopState, changeMarket: () -> Unit, refresh: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.shop_delivery_settings),
                    onClick = changeMarket)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(painterResource(R.drawable.ic_indaco_location), null, Modifier.size(24.dp), tint = colors.primary)
            Column(Modifier.weight(1f, fill = false)) {
                Text(stringResource(R.string.shop_italy), style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface)
                Text(previewLabel(), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_indaco_next), null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        }
        if (state.context != null) {
            IconButton(
                onClick = refresh,
                enabled = !state.busy,
                modifier = Modifier.size(48.dp).background(colors.primaryContainer, CircleShape)
            ) {
                Icon(painterResource(R.drawable.ic_indaco_refresh), stringResource(R.string.shop_refresh),
                    tint = colors.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun ShopSearch(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.shop_search)) },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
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
private fun ShopWelcome(onEnter: () -> Unit, clicks: StoreClicks?) {
    IndacoPage {
        IndacoPanel {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PreviewBadge()
                LensArtwork(Modifier.size(128.dp))
                Text(
                    stringResource(R.string.shop_headline),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(R.string.shop_intro),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onEnter, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.shop_italy), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    stringResource(if (BuildConfig.DEBUG) R.string.shop_demo_info else R.string.shop_info),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (clicks != null) ShopClickSettings(clicks)
    }
}

@Composable
private fun previewLabel() = stringResource(if (BuildConfig.DEBUG) R.string.shop_demo else R.string.shop_preview)

@Composable
private fun PreviewBadge() {
    val colors = MaterialTheme.colorScheme
    Text(
        previewLabel(),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onPrimaryContainer,
        modifier = Modifier.background(colors.primaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun ShopTabs(active: ShopTab, savedOnly: Boolean, onSelect: (ShopTab, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = CircleShape) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
            for (label in listOf(R.string.shop_deals, R.string.shop_catalog, R.string.favorite_tab)) {
                val tab = if (label == R.string.shop_deals) ShopTab.DEALS else ShopTab.CATALOG
                val favoritesTab = label == R.string.favorite_tab
                val selected = active == tab && favoritesTab == savedOnly
                Text(
                    stringResource(label),
                    modifier = Modifier.weight(1f).clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceContainer)
                        .selectable(selected, role = Role.Tab) { onSelect(tab, favoritesTab) }
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 15.sp),
                    maxLines = 2
                )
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

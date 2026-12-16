package sr.app.mylenses.ui.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreError

@Composable
internal fun ShopRoute(model: ShopViewModel) {
    val state by model.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.start()
        onStopOrDispose { model.stop() }
    }
    if (!state.entered) {
        ShopWelcome(model::enter)
        return
    }

    var query by remember { mutableStateOf("") }
    key(state.tab) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewBadge()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = model::leave) { Text(stringResource(R.string.shop_italy)) }
                        if (state.context != null) {
                            IconButton(onClick = model::refresh, enabled = !state.busy) {
                                Icon(painterResource(R.drawable.ic_indaco_refresh), stringResource(R.string.shop_refresh))
                            }
                        }
                    }
                }
            }
            item { ShopTabs(state.tab, model::select) }
            if (state.context == null) {
                item { if (state.busy) ShopLoading() else ShopNotice(state, model::refresh) }
                return@LazyColumn
            }
            if (state.tab == ShopTab.CATALOG) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(80) },
                        label = { Text(stringResource(R.string.shop_search)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = if (query.isBlank()) null else {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(painterResource(R.drawable.ic_indaco_close), stringResource(R.string.shop_clear))
                                }
                            }
                        }
                    )
                }
                val matching = filterProducts(state.products, query)
                if (matching.isEmpty()) item {
                    Text(stringResource(R.string.shop_no_matches), color = MaterialTheme.colorScheme.onSurface)
                }
                items(matching) { ProductCard(it, model::compare) }
            } else {
                if (state.deals.isEmpty()) item {
                    IndacoPanel {
                        Text(stringResource(R.string.shop_no_deals), Modifier.padding(20.dp))
                    }
                }
                items(state.deals) { DealCard(it, model::compare) }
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
    state.comparison?.let { CompareSheet(it, state.offers, state.busy, model::dismiss) }
}

@Composable
private fun ShopWelcome(onEnter: () -> Unit) {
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
    }
}

@Composable
private fun PreviewBadge() {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(if (BuildConfig.DEBUG) R.string.shop_demo else R.string.shop_preview),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onPrimaryContainer,
        modifier = Modifier.background(colors.primaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun ShopTabs(active: ShopTab, onSelect: (ShopTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = CircleShape) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(5.dp)) {
            for (tab in ShopTab.entries) {
                val selected = active == tab
                val label = if (tab == ShopTab.DEALS) R.string.shop_deals else R.string.shop_catalog
                Text(
                    stringResource(label),
                    modifier = Modifier.weight(1f).clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceContainer)
                        .selectable(selected, role = Role.Tab) { onSelect(tab) }
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge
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

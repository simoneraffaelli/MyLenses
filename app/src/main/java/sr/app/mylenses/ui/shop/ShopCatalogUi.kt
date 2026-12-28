package sr.app.mylenses.ui.shop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import sr.app.mylenses.BuildConfig
import sr.app.mylenses.R

// A single item before the products, even when filters, notices or the heading change.
private const val CONTROLS = 1

@Composable
internal fun CatalogList(
    state: ShopState,
    model: ShopViewModel,
    favorites: FavoriteControls,
    onSave: (String) -> Unit,
    header: @Composable () -> Unit
) {
    val products = state.products
    val restore = state.restore
    // First measure the new window at the validated variant. A coroutine scrolling after
    // composition would show the first row in the meantime. Appends keep the same state.
    val list = remember(model, restore?.token) {
        if (restore == null || restore.top || products.isEmpty()) LazyListState()
        else LazyListState(
            CONTROLS + (restore.index - state.offset).coerceIn(products.indices),
            restore.scroll.coerceAtLeast(0)
        )
    }
    ObserveCatalog(list, state, model)
    Column {
        if (state.updated) {
            Text(
                stringResource(R.string.catalog_position_updated),
                Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium
            )
        }
        val limit = state.dismissedLimit
        if (limit != null) ShopNotice(state, model::refresh, limit)
        else state.pageFailure?.let { ShopNotice(state, model::retryPage, it) }
        LazyColumn(
            state = list,
            modifier = Modifier.testTag("shop-catalog"),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "catalog-controls") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    header()
                    when {
                        state.failure != null || state.status != null -> ShopNotice(state, model::refresh)
                        state.invalidQuery -> Unit
                        products.isEmpty() && state.busy -> ResultsSkeleton()
                        products.isEmpty() -> Text(stringResource(R.string.shop_no_matches))
                        state.loadingPageOffset != null && state.loadingPageOffset < state.offset -> PageSkeleton()
                        state.offset > 0 && !state.adding && state.pageFailure == null && limit == null -> {
                            TextButton(onClick = {
                                val first = products.first().id
                                model.visible(first, 0, first, true)
                            }) { Text(stringResource(R.string.catalog_previous)) }
                        }
                    }
                }
            }
            itemsIndexed(products, key = { _, product -> product.id }) { index, product ->
                // Keep a brand heading in the same item as its first variant, also across pages.
                Column(
                    Modifier.testTag("shop-row-${state.offset + index}"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (index == 0 || products[index - 1].brandKey != product.brandKey) {
                        Text(
                            product.brand, Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    ProductCard(product, state.filters.drops, favorites, canCompare = !state.waiting,
                        onSave = { onSave(product.id) }, compare = model::compare)
                }
            }
            if (state.loadingPageOffset != null && state.loadingPageOffset > state.offset) {
                item(key = "loading-next") { PageSkeleton() }
            } else if (state.offset + products.size < state.total && products.isNotEmpty()) {
                // Very tall windows and assistive scrolling must be able to request another
                // page without a gesture. This is an action, never an effect of composition.
                item(key = "next") {
                    TextButton(
                        onClick = {
                            val last = products.last().id
                            val first = list.firstVisibleItemIndex - CONTROLS
                            model.visible(products.getOrNull(first)?.id ?: products.first().id,
                                list.firstVisibleItemScrollOffset, last, true)
                        },
                        enabled = !state.adding && state.pageFailure == null && limit == null,
                        modifier = Modifier.testTag("shop-next")
                    ) { Text(stringResource(R.string.catalog_next)) }
                }
            }
            if (state.context != null) item(key = "catalog-footer") {
                Caption(stringResource(if (BuildConfig.DEBUG) R.string.shop_demo_info else R.string.shop_estimate))
            }
        }
    }
}

private data class VisibleRows(val first: String, val pixels: Int, val last: String, val moving: Boolean)

@Composable
private fun ObserveCatalog(list: LazyListState, state: ShopState, model: ShopViewModel) {
    val keys by rememberUpdatedState(remember(state.products) { state.products.mapTo(hashSetOf()) { it.id } })
    LaunchedEffect(list, model) {
        snapshotFlow {
            val layout = list.layoutInfo
            val rows = layout.visibleItemsInfo.filter {
                it.key is String && keys.contains(it.key as String) &&
                    it.offset < layout.viewportEndOffset && it.offset + it.size > layout.viewportStartOffset
            }
            if (rows.isEmpty()) null else VisibleRows(
                rows.first().key as String, -rows.first().offset, rows.last().key as String, list.isScrollInProgress
            )
        }.collect { rows ->
            if (rows != null) model.visible(rows.first, rows.pixels, rows.last, rows.moving)
        }
    }
}

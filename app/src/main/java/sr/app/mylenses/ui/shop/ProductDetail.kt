package sr.app.mylenses.ui.shop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct

@Composable
internal fun ProductDetail(
    product: StoreProduct,
    selection: Comparison,
    state: ShopState,
    fromSaved: Boolean,
    model: ShopViewModel,
    favorites: FavoriteControls
) {
    val option = product.options.singleOrNull { it.format == selection.format } ?: return
    val asOf = state.context?.asOf ?: return
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val change: (StoreOption) -> Unit = { model.compare(product.select(it)) }
    var comparing by remember(product.id) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = model::dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        IndacoScreen(darkTheme = dark) {
            Column(Modifier.testTag("shop-detail").widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = model::dismiss) {
                        Icon(painterResource(R.drawable.ic_indaco_back), stringResource(R.string.reminder_back))
                        Text(stringResource(if (fromSaved) R.string.favorite_tab else R.string.shop_catalog),
                            Modifier.padding(start = 6.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    FavoriteAction(selection, state, favorites)
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PackIllustration(product, option.pack, Modifier.weight(.46f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Caption(product.brand)
                            Text(product.name, style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface)
                            val description = classification(product)
                            if (description.isNotEmpty()) Caption(description)
                        }
                    }
                    FormatPicker(product.options, option, change)
                    val best = option.best
                    val liveBest = state.offers.firstOrNull {
                        best != null && it.comparable && it.shopId == best.shopId && it.totalCents == best.totalCents &&
                            it.amountCents == best.amountCents && it.verifiedAt == best.verifiedAt &&
                            it.availability == best.availability
                    }
                    PriceSummary(option, liveBest, model, product.options) { comparing = true }
                    if (state.busy) OffersSkeleton()
                    else if (state.offers.isEmpty()) Caption(stringResource(R.string.shop_empty_compare))
                    else key(selection.format) { StoreList(state.offers, model, asOf) }
                    if (state.offers.any { model.sellerUrl(it) != null }) Caption(stringResource(R.string.shop_info))
                }
            }
        }
        if (comparing) {
            FormatComparison(product, option, onSelect = { comparing = false; change(it) }) { comparing = false }
        }
    }
}

@Composable
private fun FormatPicker(options: List<StoreOption>, selected: StoreOption, change: (StoreOption) -> Unit) {
    val packs = options.sortedWith(compareBy<StoreOption> { it.pack }.thenBy { it.formatId }).groupBy { it.formatId }
    val quantities = packs.getValue(selected.formatId).sortedBy { it.boxes }
    IndacoPanel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (packs.size == 1) {
                SheetHeading(packLabel(selected.format, options))
            } else {
                SheetHeading(stringResource(R.string.catalog_pack))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    for ((formatId, variants) in packs) {
                        val active = formatId == selected.formatId
                        val first = variants.minBy { it.boxes }
                        OutlinedCard(
                            onClick = { if (!active) change(first) },
                            modifier = Modifier.weight(1f).semantics { this.selected = active },
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(packLabel(first.format, options), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
            if (quantities.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.catalog_boxes), Modifier.padding(top = 13.dp, end = 6.dp),
                        style = MaterialTheme.typography.titleMedium)
                    quantities.forEach { option ->
                        FilterChip(
                            selected = selected == option, onClick = { change(option) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = { Text(option.boxes.toString()) }, shape = MaterialTheme.shapes.extraLarge
                        )
                    }
                }
            } else Caption(pluralStringResource(R.plurals.shop_boxes, selected.boxes, selected.boxes))
        }
    }
}

@Composable
private fun PriceSummary(
    option: StoreOption,
    liveBest: StoreOffer?,
    model: ShopViewModel,
    options: List<StoreOption>,
    compare: () -> Unit
) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val best = option.best
            if (best == null) Caption(stringResource(R.string.shop_unknown))
            else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.catalog_best) + " · " + formatLabel(option.format, options),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (option.discounted) DropBadge()
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(price(requireNotNull(best.totalCents)), style = MaterialTheme.typography.headlineLarge)
                    Caption(unitLabel(best), Modifier.padding(top = 12.dp))
                }
                Caption(best.merchant + " · " + stringResource(R.string.shop_delivered))
                QuoteStatus(best)
                if (option.discounted) option.usualCents?.let { Caption(stringResource(R.string.catalog_usual, price(it))) }
            }
            Caption(stringResource(R.string.shop_estimate))
            val hasFormats = options.size > 1
            val open = liveBest?.let { sellerAction(it, model) }
            if (open != null || hasFormats) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (open != null) {
                        Button(onClick = open) {
                            Text(stringResource(R.string.catalog_visit))
                            Icon(painterResource(R.drawable.ic_indaco_external), null,
                                Modifier.padding(start = 6.dp).size(16.dp))
                        }
                    }
                    if (hasFormats) {
                        TextButton(onClick = compare, modifier = Modifier.testTag("shop-compare")) {
                            Text(stringResource(R.string.catalog_formats))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreList(offers: List<StoreOffer>, model: ShopViewModel, asOf: String) {
    SheetHeading(stringResource(R.string.catalog_stores))
    IndacoPanel {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            offers.forEachIndexed { index, offer ->
                if (index > 0) HorizontalDivider()
                key(offer.shopId) {
                    Seller(offer, model)
                    OfferHistory(offer, asOf)
                }
            }
        }
    }
}

@Composable
private fun FormatComparison(
    product: StoreProduct,
    current: StoreOption,
    onSelect: (StoreOption) -> Unit,
    close: () -> Unit
) {
    val ranked = remember(product) { product.options.sortedWith(byDeliveredUnit) }
    ShopSheet(stringResource(R.string.catalog_formats), close) {
        SheetHeading(product.name)
        Caption(stringResource(R.string.shop_delivered))
        for (option in ranked) {
            val active = option == current
            Surface(
                shape = MaterialTheme.shapes.large,
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { selected = active }
                        .clickable(role = Role.Button) { onSelect(option) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(formatLabel(option.format, product.options), style = MaterialTheme.typography.titleMedium)
                        val best = option.best
                        if (best == null) Caption(stringResource(R.string.shop_unknown))
                        else {
                            Caption(price(requireNotNull(best.totalCents)) + " · " + unitLabel(best))
                            QuoteStatus(best)
                            if (option == ranked.first() && ranked.getOrNull(1)?.best != null &&
                                compareUnitCost(option, ranked[1]) < 0
                            ) {
                                Text(stringResource(R.string.catalog_cheapest), color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    Icon(painterResource(R.drawable.ic_indaco_next), null)
                }
            }
        }
    }
}

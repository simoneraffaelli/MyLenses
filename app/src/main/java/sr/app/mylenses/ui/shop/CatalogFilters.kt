package sr.app.mylenses.ui.shop

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.utils.data.store.StoreProduct

private val periods = mapOf(
    "daily" to R.string.catalog_daily,
    "biweekly" to R.string.catalog_biweekly,
    "monthly" to R.string.catalog_monthly,
    "other" to R.string.catalog_other
)
private val types = mapOf(
    "spherical" to R.string.catalog_spherical,
    "toric" to R.string.catalog_toric,
    "multifocal" to R.string.catalog_multifocal
)

@Composable
internal fun classification(product: StoreProduct): String {
    val replacement = when (product.replacement) {
        "quarterly" -> R.string.catalog_quarterly
        "annual" -> R.string.catalog_annual
        else -> periods[product.replacement]
    }
    val labels = listOfNotNull(replacement) + product.lensTypes.mapNotNull { types[it] }
    return labels.map { stringResource(it) }.joinToString(" · ")
}

internal enum class FilterGroup(@param:StringRes val label: Int) {
    BRAND(R.string.catalog_brand), PERIOD(R.string.catalog_period),
    TYPE(R.string.catalog_type), ALL(R.string.catalog_filters)
}

private val facets = FilterGroup.entries.filterNot { it == FilterGroup.ALL }

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
)

private fun CatalogSelection.selected(group: FilterGroup) = when (group) {
    FilterGroup.BRAND -> brands
    FilterGroup.PERIOD -> periods
    FilterGroup.TYPE -> types
    FilterGroup.ALL -> emptySet()
}

private fun CatalogSelection.replace(group: FilterGroup, values: Set<String>) = when (group) {
    FilterGroup.BRAND -> copy(brands = values)
    FilterGroup.PERIOD -> copy(periods = values)
    FilterGroup.TYPE -> copy(types = values)
    FilterGroup.ALL -> CatalogSelection()
}

@Composable
internal fun QuickFilters(filters: CatalogSelection, open: (FilterGroup) -> Unit, reset: () -> Unit) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (group in facets) {
                val n = filters.selected(group).size
                FilterChip(
                    selected = n > 0,
                    colors = chipColors(),
                    onClick = { open(group) },
                    shape = MaterialTheme.shapes.extraLarge,
                    label = { Text(stringResource(group.label) + if (n > 0) " ($n)" else "") },
                    trailingIcon = { Icon(painterResource(R.drawable.ic_indaco_down), null, Modifier.size(16.dp)) }
                )
            }
        }
        if (filters.active) {
            val ids = filters.periods.mapNotNull { periods[it] } + filters.types.mapNotNull { types[it] } +
                listOfNotNull(R.string.catalog_drops.takeIf { filters.drops })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption((filters.brands + ids.map { stringResource(it) }).joinToString(" · "), Modifier.weight(1f))
                TextButton(onClick = reset) { Text(stringResource(R.string.catalog_reset)) }
            }
        }
    }
}

@Composable
internal fun FilterSheet(
    group: FilterGroup,
    initial: CatalogSelection,
    products: List<StoreProduct>,
    query: String,
    apply: (CatalogSelection) -> Unit,
    close: () -> Unit
) {
    var draft by remember(group, initial) { mutableStateOf(initial) }
    val count = remember(products, query, draft) { filterProducts(products, query).count(draft::matches) }
    ShopSheet(stringResource(group.label), close) {
        for (facet in facets) {
            if (group != FilterGroup.ALL && facet != group) continue
            if (group == FilterGroup.ALL) SheetHeading(stringResource(facet.label))
            val choices = when (facet) {
                FilterGroup.BRAND -> products.map { it.brand }.distinct().sorted().associateWith { it }
                FilterGroup.PERIOD -> periods.filterKeys { k -> products.any { it.periodFilter == k } }
                    .mapValues { stringResource(it.value) }
                FilterGroup.TYPE -> types.filterKeys { k -> products.any { k in it.lensTypes } }
                    .mapValues { stringResource(it.value) }
                FilterGroup.ALL -> emptyMap()
            }
            if (choices.isEmpty()) Caption(stringResource(R.string.shop_no_matches))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { (key, label) ->
                    val selected = draft.selected(facet)
                    val picked = key in selected
                    FilterChip(
                        selected = picked,
                        colors = chipColors(),
                        onClick = { draft = draft.replace(facet, if (picked) selected - key else selected + key) },
                        label = { Text(label) }, shape = MaterialTheme.shapes.extraLarge
                    )
                }
            }
            if (facet == FilterGroup.TYPE && choices.size > 1) Caption(stringResource(R.string.catalog_combine))
        }
        if (group == FilterGroup.ALL) {
            Row(
                Modifier.fillMaxWidth().toggleable(draft.drops, role = Role.Switch) { draft = draft.copy(drops = it) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.catalog_drops), Modifier.weight(1f))
                Switch(checked = draft.drops, onCheckedChange = null)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { draft = draft.replace(group, emptySet()) }) {
                Text(stringResource(R.string.catalog_reset))
            }
            Button(onClick = { apply(draft) }, enabled = count > 0, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.catalog_apply, count))
            }
        }
    }
}

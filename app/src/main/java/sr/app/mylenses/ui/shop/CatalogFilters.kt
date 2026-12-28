package sr.app.mylenses.ui.shop

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreSearch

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

private fun CatalogSelection.replace(
    group: FilterGroup,
    values: Set<String>,
    labels: Map<String, String> = emptyMap()
) = when (group) {
    FilterGroup.BRAND -> copy(brands = values, brandLabels = labels.filterKeys { it in values })
    FilterGroup.PERIOD -> copy(periods = values)
    FilterGroup.TYPE -> copy(types = values)
    FilterGroup.ALL -> CatalogSelection()
}

@Composable
internal fun QuickFilters(
    filters: CatalogSelection,
    enabled: Boolean,
    open: (FilterGroup) -> Unit,
    reset: (() -> Unit)?
) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (group in facets) {
                val n = filters.selected(group).size
                FilterChip(
                    selected = n > 0,
                    enabled = enabled,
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
                val brands = filters.brands.map { filters.brandLabels[it] ?: stringResource(R.string.catalog_brand) }
                Caption((brands + ids.map { stringResource(it) }).joinToString(" · "), Modifier.weight(1f))
                TextButton(onClick = { reset?.invoke() }, enabled = reset != null) { Text(stringResource(R.string.catalog_reset)) }
            }
        }
    }
}

// The sheet is bottom aligned. A count arriving during a tap must not move the chips.
// Measure both localized labels at the available width, composing only the visible text.
@Composable
private fun CountSlot(first: String, second: String, style: TextStyle, content: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    Box(
        Modifier.layout { measurable, constraints ->
            fun height(text: String) = measurer.measure(text, style, constraints = constraints).size.height
            val child = measurable.measure(constraints.copy(minHeight = maxOf(height(first), height(second))))
            layout(child.width, child.height) { child.place(0, 0) }
        },
        contentAlignment = Alignment.CenterStart
    ) { content() }
}

@Composable
internal fun FilterSheet(group: FilterGroup, state: ShopState, model: ShopViewModel) {
    val draft = state.draft ?: return
    val options = state.facets
    val count = state.draftTotal
    ShopSheet(stringResource(group.label), model::cancelFilters) {
        for (facet in facets) {
            if (group != FilterGroup.ALL && facet != group) continue
            if (group == FilterGroup.ALL) SheetHeading(stringResource(facet.label))
            FilterChoices(facet, draft, options, !state.waiting, model::preview)
        }
        if (group == FilterGroup.ALL) {
            val enabled = !state.waiting && (draft.drops || options?.hasDrops == true)
            Row(
                Modifier.fillMaxWidth().toggleable(draft.drops, enabled = enabled, role = Role.Switch) {
                    model.preview(draft.copy(drops = it))
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.catalog_drops), Modifier.weight(1f))
                Switch(checked = draft.drops, onCheckedChange = null, enabled = enabled)
            }
        }
        if (state.filterFailure != null) {
            ShopNotice(state, { model.preview(draft) }, state.filterFailure)
        } else {
            val pending = stringResource(R.string.catalog_counting)
            val empty = stringResource(R.string.shop_no_matches)
            CountSlot(pending, empty, MaterialTheme.typography.bodyMedium) {
                when (count) {
                    null -> Caption(pending)
                    0 -> Caption(empty)
                    else -> Unit
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = model::cancelFilters) { Text(stringResource(R.string.editor_cancel)) }
            TextButton(onClick = { model.preview(draft.replace(group, emptySet())) }, enabled = !state.waiting) {
                Text(stringResource(R.string.catalog_reset))
            }
        }
        Button(
            onClick = model::applyFilters, enabled = count != null,
            modifier = Modifier.fillMaxWidth().testTag("shop-apply")
        ) {
            val done = stringResource(R.string.catalog_done)
            val results = stringResource(R.string.catalog_apply, maxOf(state.total, options?.total ?: 0))
            CountSlot(done, results, LocalTextStyle.current) {
                Text(if (count != null) stringResource(R.string.catalog_apply, count) else done)
            }
        }
    }
}

@Composable
private fun FilterChoices(
    facet: FilterGroup,
    draft: CatalogSelection,
    options: StoreFilters?,
    enabled: Boolean,
    preview: (CatalogSelection) -> Unit
) {
    val selected = draft.selected(facet)
    val choices = when (facet) {
        FilterGroup.BRAND -> {
            val fallback = stringResource(R.string.catalog_brand)
            val labels = options?.brandOptions.orEmpty().associate { it.key to it.label }
            // Keep missing selections removable. Same-name brands still have independent keys.
            val combined = labels + selected.filterNot(labels::containsKey).associateWith {
                draft.brandLabels[it] ?: fallback
            }
            val duplicates = combined.keys.groupBy { combined.getValue(it) }
            combined.mapValues { (id, label) ->
                val group = duplicates.getValue(label)
                if (group.size == 1) label else "$label · ${group.indexOf(id) + 1}/${group.size}"
            }
        }
        FilterGroup.PERIOD -> periods.filterKeys { it in selected || it in options?.frequencies.orEmpty() }
            .mapValues { stringResource(it.value) }
        FilterGroup.TYPE -> types.filterKeys { it in selected || it in options?.types.orEmpty() }
            .mapValues { stringResource(it.value) }
        FilterGroup.ALL -> emptyMap()
    }
    val atLimit = facet == FilterGroup.BRAND && selected.size >= StoreSearch.MAX_BRANDS
    if (atLimit) Caption(stringResource(R.string.catalog_brand_limit, StoreSearch.MAX_BRANDS))
    if (options != null && choices.isEmpty()) Caption(stringResource(R.string.shop_no_matches))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (key, label) ->
            val picked = key in selected
            FilterChip(
                selected = picked,
                enabled = enabled && (picked || !atLimit),
                colors = chipColors(),
                onClick = {
                    val updated = if (picked) selected - key else selected + key
                    preview(draft.replace(facet, updated, choices))
                },
                label = { Text(label) }, shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.testTag("shop-filter-${facet.name}-$key")
            )
        }
    }
    if (facet == FilterGroup.TYPE && choices.size > 1) Caption(stringResource(R.string.catalog_combine))
}

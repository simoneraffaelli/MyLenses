package sr.app.mylenses.ui.shop

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.StoreDeal
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreProduct
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency

@Composable
internal fun DealCard(deal: StoreDeal, compare: (Comparison) -> Unit) {
    val offer = deal.offer
    val format = StoreFormat(offer.pack, offer.boxes)
    val action = stringResource(R.string.shop_compare)
    IndacoPanel {
        Column(
            Modifier.clickable(role = Role.Button, onClickLabel = action) {
                compare(Comparison(deal.productId, deal.name, format))
            }.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProductHeading(deal.brand, deal.name)
            Caption(formatLabel(format) + "  ·  " + offer.merchant)
            Price(offer)
            Caption(pluralStringResource(R.plurals.shop_gap, deal.operators, price(deal.gapCents), deal.operators))
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(observed(offer), Modifier.weight(1f))
                Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f, fill = false))
                Chevron()
            }
        }
    }
}

@Composable
internal fun ProductCard(product: StoreProduct, compare: (Comparison) -> Unit) {
    IndacoPanel {
        Column {
            Column(Modifier.padding(18.dp)) { ProductHeading(product.brand, product.name) }
            for (option in product.options) {
                val format = StoreFormat(option.pack, option.boxes)
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().clickable(
                        role = Role.Button, onClickLabel = stringResource(R.string.shop_compare)
                    ) { compare(Comparison(product.id, product.name, format)) }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(formatLabel(format), style = MaterialTheme.typography.bodyLarge)
                        val best = option.best
                        if (best == null) Caption(stringResource(R.string.shop_unknown))
                        else {
                            Price(best)
                            Caption(best.merchant + "  ·  " + observed(best))
                        }
                    }
                    Chevron()
                }
            }
        }
    }
}

@Composable
private fun Chevron() {
    Icon(painterResource(R.drawable.ic_indaco_next), null, Modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ProductHeading(brand: String, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Caption(brand)
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        LensArtwork(Modifier.size(52.dp))
    }
}

@Composable
private fun Price(offer: StoreOffer, showLabel: Boolean = true) {
    val total = offer.totalCents
    if (total == null) {
        Caption(stringResource(R.string.shop_delivery_unknown, price(offer.amountCents)))
        return
    }
    if (showLabel) Caption(stringResource(R.string.shop_delivered))
    Text(price(total), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
    offer.deliveredUnitEur?.let { Caption(stringResource(R.string.shop_unit, currency(it, 4))) }
}

@Composable
private fun Caption(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompareSheet(
    selection: Comparison,
    offers: List<StoreOffer>,
    busy: Boolean,
    dismiss: () -> Unit,
    sellerUrl: (StoreOffer) -> String?,
    sellerOpened: (StoreOffer) -> Unit,
    favoriteAction: @Composable () -> Unit
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(selection.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        Caption(formatLabel(selection.format))
                    }
                    favoriteAction()
                    IconButton(onClick = dismiss) {
                        Icon(painterResource(R.drawable.ic_indaco_close), stringResource(R.string.sheet_close))
                    }
                }
            }
            when {
                busy -> item { ShopLoading() }
                offers.isEmpty() -> item { Caption(stringResource(R.string.shop_empty_compare)) }
                else -> {
                    item { Caption(stringResource(R.string.shop_estimate)) }
                    if (offers.any { sellerUrl(it) != null }) {
                        item { Caption(stringResource(R.string.shop_info)) }
                    }
                    items(offers) { offer ->
                        HorizontalDivider()
                        Seller(offer, sellerUrl, sellerOpened)
                        OfferHistory(offer)
                    }
                }
            }
        }
    }
}

@Composable
private fun Seller(offer: StoreOffer, sellerUrl: (StoreOffer) -> String?, sellerOpened: (StoreOffer) -> Unit) {
    val context = LocalContext.current
    val linked = sellerUrl(offer) != null
    val action = if (!linked) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = stringResource(R.string.shop_open_seller, offer.merchant)
    ) {
        // Check the current comparison and expiry again at the actual tap.
        val url = sellerUrl(offer) ?: return@clickable
        if (context.openSellerPage(url)) sellerOpened(offer)
        else Toast.makeText(context, R.string.shop_link_error, Toast.LENGTH_SHORT).show()
    }
    Column(Modifier.fillMaxWidth().then(action).padding(top = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(offer.merchant, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (linked) {
                Icon(painterResource(R.drawable.ic_indaco_external), null, Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        Price(offer, showLabel = false)
        val shipping = offer.shippingCents
        if (shipping != null) {
            Caption(if (shipping == 0L) stringResource(R.string.shop_delivery_free)
                else stringResource(R.string.shop_delivery_paid, price(offer.amountCents), price(shipping)))
        }
        if (offer.availability == Availability.UNCONFIRMED) Caption(stringResource(R.string.shop_stock_unknown))
        Caption(observed(offer))
    }
}

@Composable
internal fun formatLabel(format: StoreFormat) = stringResource(
    R.string.shop_format,
    pluralStringResource(R.plurals.shop_boxes, format.boxes, format.boxes),
    pluralStringResource(R.plurals.shop_lenses, format.pack, format.pack)
)

@Composable
private fun observed(offer: StoreOffer): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = if (offer.observedAt.length == 10) {
        LocalDate.parse(offer.observedAt).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    } else {
        val local = OffsetDateTime.parse(offer.observedAt).atZoneSameInstant(ZoneId.systemDefault())
        local.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale))
    }
    return stringResource(R.string.shop_observed, date)
}

@Composable
internal fun price(cents: Long) = currency(BigDecimal.valueOf(cents, 2), 2)

@Composable
private fun currency(value: BigDecimal, scale: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale, scale) {
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("EUR")
            minimumFractionDigits = scale
            maximumFractionDigits = scale
        }
    }
    return format.format(value)
}

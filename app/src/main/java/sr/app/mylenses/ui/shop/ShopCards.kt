package sr.app.mylenses.ui.shop

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.Freshness
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreOption
import sr.app.mylenses.utils.data.store.StoreProduct
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency

@Composable
internal fun ProductCard(
    product: StoreProduct,
    dropsOnly: Boolean,
    favorites: FavoriteControls,
    canCompare: Boolean,
    onSave: () -> Unit,
    compare: (Comparison) -> Unit
) {
    val option = remember(product, dropsOnly) { product.startingOption(dropsOnly) }
    val controls = favorites.data
    IndacoPanel {
        Row(
            Modifier.fillMaxWidth().testTag("shop-product-${product.id}").clickable(
                enabled = canCompare, role = Role.Button, onClickLabel = stringResource(R.string.shop_compare)
            ) {
                compare(product.select(option))
            }.padding(start = 14.dp, top = 14.dp, end = 4.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PackIllustration(product, option.pack, Modifier.weight(.42f).align(Alignment.CenterVertically))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                val details = classification(product)
                if (details.isNotEmpty()) Caption(details)
                val packs = product.options.map { it.pack }.distinct().sorted()
                Caption(packs.joinToString(" · ") { it.toString() } + " " +
                    pluralStringResource(R.plurals.stocks_unit, packs.last()))
                FlowRow(
                    Modifier.padding(top = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val total = option.best?.totalCents
                    if (total == null) Caption(stringResource(R.string.shop_unknown))
                    else {
                        Text(
                            if (dropsOnly) price(total) else stringResource(R.string.catalog_from, price(total)),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (option.discounted) DropBadge()
                    }
                }
                option.best?.let { QuoteStatus(it) }
                if (dropsOnly || option.best?.availability == Availability.PRESUMED) {
                    Caption(formatLabel(option.format, product.options))
                }
            }
            if (controls != null && !controls.failed) {
                val saved = controls.entries.any { it.resolve(listOf(product)) != null }
                IconButton(onClick = onSave) {
                    Icon(
                        painterResource(if (saved) R.drawable.ic_indaco_saved else R.drawable.ic_indaco_save),
                        stringResource(R.string.catalog_save) + " · " + product.name,
                        tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun DropBadge() {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    Surface(
        color = if (dark) Color(0xFF1A473F) else Color(0xFFDEF6EA),
        contentColor = if (dark) Color(0xFF9FEBC9) else Color(0xFF09684D),
        shape = CircleShape
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_indaco_drop), null, Modifier.size(15.dp))
            Text(stringResource(R.string.catalog_drop), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun Caption(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun sellerAction(offer: StoreOffer, model: ShopViewModel): (() -> Unit)? {
    val context = LocalContext.current
    if (model.sellerUrl(offer) == null) return null
    return {
        model.openSeller(offer) { url ->
            val opened = context.openSellerPage(url)
            if (!opened) Toast.makeText(context, R.string.shop_link_error, Toast.LENGTH_SHORT).show()
            opened
        }
    }
}

@Composable
internal fun Seller(offer: StoreOffer, model: ShopViewModel) {
    val open = sellerAction(offer, model)
    val action = if (open == null) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = stringResource(R.string.shop_open_seller, offer.merchant), onClick = open
    )
    Column(Modifier.fillMaxWidth().then(action).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(offer.merchant, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            offer.totalCents?.let { Text(price(it), style = MaterialTheme.typography.titleMedium) }
            if (open != null) {
                Icon(painterResource(R.drawable.ic_indaco_external), null, Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        val shipping = offer.shippingCents
        if (shipping == null) Caption(stringResource(R.string.shop_delivery_unknown, price(offer.amountCents)))
        else Caption(if (shipping == 0L) price(offer.amountCents) + " · " + stringResource(R.string.shop_delivery_free)
            else stringResource(R.string.shop_delivery_paid, price(offer.amountCents), price(shipping)))
        QuoteStatus(offer)
    }
}

@Composable
internal fun unitLabel(offer: StoreOffer): String =
    stringResource(R.string.shop_unit, currency(requireNotNull(offer.deliveredUnitEur), 2))

@Composable
internal fun formatLabel(format: StoreFormat, options: List<StoreOption> = emptyList()) = stringResource(
    R.string.shop_format,
    pluralStringResource(R.plurals.shop_boxes, format.boxes, format.boxes),
    packLabel(format, options)
)

@Composable
internal fun packLabel(format: StoreFormat, options: List<StoreOption>): String =
    pluralStringResource(R.plurals.shop_lenses, format.pack, format.pack) + format.packSuffix(options)

// Identical lens counts can refer to different formats. Keep numbers stable across quantity and rank changes.
internal fun StoreFormat.packSuffix(options: List<StoreOption>): String {
    val ids = options.filter { it.pack == pack }.map { it.formatId }.distinct().sorted()
    if (ids.size < 2 || formatId !in ids) return ""
    return " · ${ids.indexOf(formatId) + 1}/${ids.size}"
}

@Composable
internal fun QuoteStatus(offer: StoreOffer) {
    if (offer.availability == Availability.PRESUMED) {
        Text(stringResource(R.string.shop_availability_presumed), style = MaterialTheme.typography.labelLarge)
    }
    val locale = LocalConfiguration.current.locales[0]
    val local = OffsetDateTime.parse(offer.verifiedAt).atZoneSameInstant(ZoneId.systemDefault())
    val date = local.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale))
    val current = offer.freshness == Freshness.GREEN
    val status = stringResource(if (current) R.string.shop_price_current else R.string.shop_price_recheck)
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier = Modifier.padding(top = 6.dp).size(9.dp),
            shape = CircleShape,
            color = if (current) {
                if (dark) Color(0xFF9FEBC9) else Color(0xFF09684D)
            } else {
                if (dark) Color(0xFFFFDC86) else Color(0xFF936000)
            }
        ) {}
        Caption(status + " · " + stringResource(R.string.shop_observed, date))
    }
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

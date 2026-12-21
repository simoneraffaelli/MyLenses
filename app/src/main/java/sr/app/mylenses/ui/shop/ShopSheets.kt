package sr.app.mylenses.ui.shop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShopSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        IndacoSheet(title, closeEnabled = true, onClose = close, content = content)
    }
}

@Composable
internal fun ShopInformation(close: () -> Unit) {
    ShopSheet(stringResource(R.string.catalog_info_title), close) {
        SheetHeading(stringResource(R.string.catalog_independent))
        Text(stringResource(R.string.catalog_disclosure), style = MaterialTheme.typography.bodyLarge)
        SheetHeading(stringResource(R.string.catalog_best_meaning))
        Text(stringResource(R.string.catalog_scope), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.shop_comparison_rules), style = MaterialTheme.typography.bodyLarge)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_indaco_shop), null, Modifier.size(20.dp))
                Text(stringResource(R.string.catalog_verify), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.catalog_ok)) }
    }
}

@Composable
internal fun SheetHeading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface)
}

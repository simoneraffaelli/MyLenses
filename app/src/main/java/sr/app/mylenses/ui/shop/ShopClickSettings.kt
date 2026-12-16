package sr.app.mylenses.ui.shop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.StoreClicks

@Composable
internal fun ShopClickSettings(clicks: StoreClicks) {
    val choice by clicks.choice.collectAsStateWithLifecycle()
    val editable = !choice.busy && !choice.failed
    IndacoPanel {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(choice.enabled, enabled = editable, role = Role.Switch, onValueChange = clicks::setEnabled),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.shop_click_choice), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = choice.enabled, enabled = editable, onCheckedChange = null)
            }
            Text(
                stringResource(R.string.shop_click_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (choice.failed) {
                Text(stringResource(R.string.shop_click_error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { clicks.setEnabled(false) }) {
                    Text(stringResource(R.string.shop_click_disable))
                }
            }
        }
    }
}

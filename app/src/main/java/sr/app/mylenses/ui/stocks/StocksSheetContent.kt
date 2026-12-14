package sr.app.mylenses.ui.stocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoSheet

@Composable
internal fun StocksSheetContent(
    state: StocksUiState,
    onEdit: (String) -> Unit,
    onStep: (Int) -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val count = state.value
    val error = when {
        state.failed -> stringResource(R.string.save_error)
        state.draft != null && count == null -> stringResource(R.string.stocks_invalid)
        else -> null
    }
    IndacoSheet(
        title = stringResource(R.string.stocks_title),
        closeEnabled = !state.saving && !state.saved,
        onClose = onClose,
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.stocks_prompt),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge
        )
        StockStepper(state, error, onEdit, onStep)
        if (error != null) {
            Text(
                text = error,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = onSave,
                enabled = state.editable && count != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(stringResource(R.string.stocks_save), textAlign = TextAlign.Center)
            }
            TextButton(
                onClick = onReset,
                enabled = state.editable,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.stocks_reset), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StockStepper(
    state: StocksUiState,
    message: String?,
    onEdit: (String) -> Unit,
    onStep: (Int) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val text = state.draft ?: state.stocks?.let { String.format(locale, "%d", it) }.orEmpty()
    val count = state.value
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.background, shape = MaterialTheme.shapes.extraLarge) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onStep(-1) },
                enabled = state.editable && count != null && count > 0,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(painterResource(R.drawable.ic_indaco_minus), stringResource(R.string.stocks_decrease))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                StockInput(text, state.editable, message, onEdit)
                Text(
                    text = pluralStringResource(R.plurals.stocks_unit, count ?: 0),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            IconButton(
                onClick = { onStep(1) },
                enabled = state.editable && count != null && count < Int.MAX_VALUE,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(painterResource(R.drawable.ic_indaco_plus), stringResource(R.string.stocks_increase))
            }
        }
    }
}

@Composable
private fun StockInput(text: String, enabled: Boolean, message: String?, onEdit: (String) -> Unit) {
    val label = stringResource(R.string.stocks_available)
    val size = when (text.length) {
        in 0..3 -> 46.sp
        in 4..6 -> 32.sp
        else -> 18.sp
    }
    // Keep only an IME buffer here. SavedStateHandle restores the actual draft.
    val field = remember { TextFieldState(initialText = text) }
    val edit by rememberUpdatedState(onEdit)
    LaunchedEffect(text) {
        if (field.text.toString() != text) field.setTextAndPlaceCursorAtEnd(text)
        // Loading stock and reflecting +/- must not be reported as user edits.
        snapshotFlow { field.text.toString() }.drop(1).collect { edit(it) }
    }
    BasicTextField(
        state = field,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) field.edit { selectAll() } }
            .semantics {
                contentDescription = label
                if (message != null) error(message)
            },
        textStyle = MaterialTheme.typography.headlineLarge.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = size,
            lineHeight = size * 1.15f,
            textAlign = TextAlign.Center,
            fontFeatureSettings = "tnum"
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        lineLimits = TextFieldLineLimits.SingleLine,
        decorator = { input ->
            Box(Modifier.fillMaxWidth().heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
                input()
            }
        }
    )
}

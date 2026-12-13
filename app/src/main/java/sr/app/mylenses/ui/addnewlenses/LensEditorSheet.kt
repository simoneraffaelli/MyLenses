package sr.app.mylenses.ui.addnewlenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.joda.time.LocalDate
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoSheet
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens

internal data class EditorLabels(
    val left: String,
    val right: String,
    val openingDay: String,
    val durations: List<String>
)

@Composable
internal fun LensEditorSheet(
    state: LensEditorUiState,
    editing: Boolean,
    initialEye: Type,
    today: LocalDate,
    labels: EditorLabels,
    onDay: (Type, LocalDate) -> Unit,
    onDuration: (Type, Duration) -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onCancelRemoval: () -> Unit,
    onConfirmRemoval: () -> Unit,
    onClose: () -> Unit
) {
    var eye by rememberSaveable { mutableStateOf(if (initialEye == Type.Right) Type.Right else Type.Left) }
    val form = rememberSaveableStateHolder()
    val removeFocus = remember { FocusRequester() }
    var restoreFocus by rememberSaveable { mutableStateOf(false) }
    if (state.confirmingRemoval) {
        RemovalPrompt(state, onCancelRemoval, onConfirmRemoval)
        return
    }

    // Preserve the vertical scroll position and day strip while the prompt replaces the form.
    form.SaveableStateProvider("form") {
        IndacoSheet(
            title = stringResource(if (editing) R.string.editor_edit else R.string.editor_add),
            closeEnabled = !state.saving && !state.saved,
            onClose = onClose
        ) {
            if (state.stale) {
                EditorError(stringResource(R.string.pair_changed))
                return@IndacoSheet
            }
            if (state.left == null || state.right == null) {
                if (state.failed) {
                    EditorError(stringResource(R.string.save_error))
                    Button(onClick = onSave) { Text(stringResource(R.string.editor_retry)) }
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                return@IndacoSheet
            }
            val draft = if (eye == Type.Left) state.left else state.right
            val first = LocalDate(minOf(today.year, state.left.start.year, state.right.start.year) - 1, 1, 1)
            EyeSelector(state.left, state.right, labels, eye, !state.busy) { eye = it }
            OpeningDayPicker(
                title = labels.openingDay,
                selected = draft.start.toLocalDate(),
                today = today,
                first = first,
                enabled = !state.busy,
                onDay = { onDay(eye, it) }
            )
            DurationPicker(draft.duration, labels.durations, !state.busy) { onDuration(eye, it) }
            Expiry(eye, draft, today)
            if (state.failed) EditorError(stringResource(R.string.save_error))
            if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(
                onClick = onSave,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(stringResource(if (editing) R.string.editor_save_changes else R.string.editor_save_new))
            }
            if (editing) {
                TextButton(
                    onClick = {
                        restoreFocus = true
                        onRemove()
                    },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(removeFocus),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                    Text(
                        stringResource(R.string.editor_remove),
                        modifier = Modifier.padding(start = 8.dp),
                        textAlign = TextAlign.Center
                    )
                }
                LaunchedEffect(Unit) {
                    if (restoreFocus) {
                        removeFocus.requestFocus()
                        restoreFocus = false
                    }
                }
            }
        }
    }
}

@Composable
private fun EyeSelector(
    left: LensDraft,
    right: LensDraft,
    labels: EditorLabels,
    current: Type,
    enabled: Boolean,
    onSelect: (Type) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    Surface(color = colors.background, shape = MaterialTheme.shapes.extraLarge) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (eye in listOf(Type.Left, Type.Right)) {
                val draft = if (eye == Type.Left) left else right
                val selected = eye == current
                Surface(
                    selected = selected,
                    enabled = enabled,
                    onClick = { onSelect(eye) },
                    color = if (selected) colors.primaryContainer else Color.Transparent,
                    contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f).semantics { role = Role.Tab }
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (eye == Type.Left) labels.left else labels.right, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(
                                R.string.editor_summary,
                                draft.start.toString("d MMM", locale),
                                draft.duration.days
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationPicker(current: Duration, names: List<String>, enabled: Boolean, onSelect: (Duration) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val title = stringResource(R.string.editor_type)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Box {
            Surface(
                onClick = { expanded = true },
                enabled = enabled,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics {
                    role = Role.DropdownList
                    contentDescription = title
                }
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        durationLabel(current, names),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Icon(
                        painterResource(R.drawable.ic_indaco_back),
                        contentDescription = null,
                        modifier = Modifier.rotate(-90f)
                    )
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (duration in Duration.entries) {
                    if (duration == Duration.undefined) continue
                    DropdownMenuItem(
                        text = { Text(durationLabel(duration, names)) },
                        onClick = {
                            expanded = false
                            onSelect(duration)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun durationLabel(duration: Duration, names: List<String>) =
    pluralStringResource(R.plurals.editor_duration, duration.days, names[duration.ordinal], duration.days)

@Composable
private fun Expiry(eye: Type, draft: LensDraft, today: LocalDate) {
    val expiry = Lens(eye, draft.duration, draft.start).expirationDate.toLocalDate()
    val title = when {
        expiry < today -> R.string.editor_expired
        expiry == today -> R.string.editor_expires_today
        else -> R.string.editor_expiry
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(title), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(expiry.toString("d MMMM yyyy", LocalConfiguration.current.locales[0]))
    }
}

@Composable
private fun RemovalPrompt(state: LensEditorUiState, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IndacoSheet(stringResource(R.string.editor_remove_title), closeEnabled = !state.busy, onClose = onCancel) {
        Text(stringResource(R.string.editor_remove_message), style = MaterialTheme.typography.bodyLarge)
        if (state.failed) EditorError(stringResource(R.string.save_error))
        if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(
            onClick = onConfirm,
            enabled = !state.busy,
            colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            Text(stringResource(R.string.editor_remove), textAlign = TextAlign.Center)
        }
        TextButton(onClick = onCancel, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.editor_cancel))
        }
    }
}

@Composable
private fun EditorError(message: String) {
    Text(
        message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium
    )
}

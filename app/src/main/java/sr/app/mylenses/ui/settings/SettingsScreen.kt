package sr.app.mylenses.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.ui.shop.ShopClickSettings
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPageHeader
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.MotionPreferences

@Composable
internal fun SettingsScreen(
    theme: AppTheme?,
    time: String?,
    saving: Boolean,
    readFailed: Boolean,
    notificationsEnabled: Boolean,
    motion: MotionPreferences,
    hasTilt: Boolean,
    systemMotion: Boolean,
    onAnimations: (Boolean) -> Unit,
    onTilt: (Boolean) -> Unit,
    autoRotate: Boolean,
    onRotate: (Boolean) -> Unit,
    onTheme: (AppTheme) -> Unit,
    onTime: () -> Unit,
    onNotifications: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    shopClicks: StoreClicks? = null
) {
    IndacoPage(modifier) {
        IndacoPageHeader(stringResource(R.string.settings_title), onBack)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            IndacoPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SettingsHeading(stringResource(R.string.settings_theme))
                    ThemeSelector(theme, onTheme)
                }
            }
            IndacoPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SettingsHeading(stringResource(R.string.reminder_settings))
                    ReminderTime(time, saving, readFailed, onTime)
                    if (!notificationsEnabled) {
                        TextButton(onClick = onNotifications, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.reminder_disabled),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.reminder_description),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.reminder_silence_info),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            IndacoPanel {
                Column(Modifier.padding(vertical = 6.dp)) {
                    val enabled = motion.animations && systemMotion
                    PreferenceSwitch(
                        stringResource(R.string.settings_animations), enabled, systemMotion,
                        onAnimations
                    )
                    PreferenceSwitch(
                        stringResource(R.string.settings_tilt), enabled && hasTilt && motion.tilt,
                        enabled && hasTilt, onTilt
                    )
                    val reason = when {
                        !systemMotion -> R.string.settings_motion_reduced
                        !motion.animations -> R.string.settings_tilt_needs_motion
                        !hasTilt -> R.string.settings_no_tilt
                        else -> null
                    }
                    if (reason != null) {
                        Text(
                            stringResource(reason),
                            Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PreferenceSwitch(
                        stringResource(R.string.settings_rotate), autoRotate, true, onRotate
                    )
                }
            }
            if (shopClicks != null) ShopClickSettings(shopClicks)
        }
    }
}

@Composable
private fun PreferenceSwitch(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun SettingsHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge
    )
}

@Composable
private fun ThemeSelector(theme: AppTheme?, onTheme: (AppTheme) -> Unit) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (option in AppTheme.entries) {
            val label = when (option) {
                AppTheme.SYSTEM -> R.string.theme_system
                AppTheme.LIGHT -> R.string.theme_light
                AppTheme.DARK -> R.string.theme_dark
            }
            val selected = option == theme
            Surface(
                selected = selected,
                onClick = { onTheme(option) },
                enabled = theme != null,
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                shape = CircleShape,
                color = if (selected) colors.primaryContainer else Color.Transparent,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                border = BorderStroke(
                    1.dp,
                    if (selected) colors.primary else colors.onSurface.copy(alpha = 0.22f)
                )
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ReminderTime(time: String?, saving: Boolean, readFailed: Boolean, onTime: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onTime,
        enabled = !saving && (time != null || readFailed),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.large
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.reminder_time),
                modifier = Modifier.align(Alignment.CenterVertically),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = if (readFailed) stringResource(R.string.reminder_retry_read) else time.orEmpty(),
                modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                textAlign = TextAlign.End,
                style = if (readFailed) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge
            )
        }
    }
}

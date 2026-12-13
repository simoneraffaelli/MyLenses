package sr.app.mylenses.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.indacoEntrance
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.lang.StringsManager

@Composable
internal fun IndacoTabs(
    active: Tab?,
    onSelect: (Tab) -> Unit,
    onAdd: () -> Unit,
    stats: String = StringsManager.get("stats"),
    shop: String = StringsManager.get("store"),
    content: @Composable () -> Unit
) {
    IndacoScreen {
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) { content() }
            if (active == null) return@Column
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                val colors = MaterialTheme.colorScheme
                val fab = (maxWidth * 0.175f).coerceIn(52.dp, 64.dp)
                val compact = (maxWidth * 0.175f).coerceIn(48.dp, 78.dp)
                val stacked = LocalDensity.current.fontScale > 1.25f || maxWidth < 286.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        color = colors.surfaceContainer,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Row(
                            Modifier.padding(5.dp).selectableGroup(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (tab in Tab.entries) {
                                val selected = active == tab
                                TabButton(
                                    tab = tab,
                                    label = when (tab) {
                                        Tab.Home -> stringResource(R.string.nav_home)
                                        Tab.Stats -> stats
                                        Tab.Shop -> shop
                                    },
                                    selected = selected,
                                    stacked = stacked,
                                    onClick = { onSelect(tab) },
                                    modifier = if (selected) Modifier.weight(1f) else Modifier.width(compact)
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = onAdd,
                        modifier = Modifier.size(fab),
                        shape = CircleShape,
                        color = colors.primary,
                        contentColor = colors.onPrimary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_indaco_plus),
                                stringResource(R.string.editor_add),
                                Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabButton(
    tab: Tab,
    label: String,
    selected: Boolean,
    stacked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.onSurface else colors.onSurfaceVariant
    Box(
        modifier.then(if (selected) Modifier.indacoEntrance(tab) else Modifier)
            .heightIn(min = 54.dp).clip(CircleShape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val description = Modifier.clearAndSetSemantics { contentDescription = label }
        if (selected && stacked) {
            Column(description.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(tab.icon), null, Modifier.size(22.dp), tint)
                Text(label, color = tint, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        } else {
            Row(
                description,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(painterResource(tab.icon), null, Modifier.size(23.dp), tint)
                if (selected) Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

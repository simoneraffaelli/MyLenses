package sr.app.mylenses.ui.home

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.abs
import kotlin.random.Random
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.curiosities.Curiosity

@Composable
internal fun CuriosityCard(
    title: String,
    facts: List<Curiosity>,
    autoRotate: Boolean,
    modifier: Modifier = Modifier
) {
    if (facts.isEmpty()) return
    val catalogue = remember(facts) { facts.associateBy { it.id } }
    var seed by rememberSaveable { mutableLongStateOf(Random.nextLong()) }
    var previous by rememberSaveable { mutableStateOf<String?>(null) }
    var current by rememberSaveable { mutableStateOf<String?>(null) }
    // Keep the remaining order across translations and additions, prune withdrawn IDs immediately.
    var cycle by remember(seed) { mutableStateOf(curiosityOrder(catalogue.keys.toList(), seed, previous)) }
    val order = remember(catalogue, cycle) {
        cycle.filter { it in catalogue }.ifEmpty { curiosityOrder(catalogue.keys.toList(), seed, previous) }
    }
    val index = order.indexOf(current).coerceAtLeast(0)
    val fact = catalogue.getValue(order[index])
    SideEffect {
        if (cycle != order) cycle = order
        if (current != fact.id) current = fact.id
    }
    val advance by rememberUpdatedState<() -> Unit>({
        if (index == order.lastIndex) {
            previous = fact.id
            seed = Random.nextLong()
            current = null
        } else {
            current = order[index + 1]
        }
    })

    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var dragging by remember { mutableStateOf(false) }
    val canChange = catalogue.size > 1
    if (autoRotate && canChange && !pressed && !dragging && LocalWindowInfo.current.isWindowFocused) {
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        if (lifecycle == Lifecycle.State.RESUMED && !touchExplorationEnabled()) {
            LaunchedEffect(fact.id) { afterReadingInterval { advance() } }
        }
    }

    val gestures = if (!canChange) Modifier else Modifier
        .pointerInput(fact.id) {
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = {
                    distance = 0f
                    dragging = true
                },
                onHorizontalDrag = { _, delta -> distance += delta },
                onDragCancel = { dragging = false },
                onDragEnd = {
                    dragging = false
                    if (abs(distance) >= 24.dp.toPx()) advance()
                }
            )
        }
        .clickable(
            interactionSource = interactions,
            indication = null,
            role = Role.Button,
            onClickLabel = stringResource(R.string.home_another),
            onClick = advance
        )
    IndacoPanel(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth().then(gestures).padding(16.dp)) {
            val compact = maxWidth < 265.dp || LocalDensity.current.fontScale > 1.25f
            val label = MaterialTheme.colorScheme.onSurfaceVariant
            val ink = if (isSystemInDarkTheme()) Color(0xFFB7BFFF) else Color(0xFF3E4AB0)
            val shape = remember(fact.id) { factShape(fact.id) }
            Column(
                Modifier.heightIn(min = if (compact) 72.dp else 108.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (compact) Box(Modifier.size(44.dp).lineArt(shape, ink))
                    Text(
                        text = title,
                        modifier = Modifier.padding(start = if (compact) 0.dp else 82.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = label
                    )
                }
                Text(
                    text = fact.text,
                    modifier = Modifier.padding(start = if (compact) 0.dp else 82.dp),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            if (!compact) Box(Modifier.align(Alignment.CenterStart).size(72.dp).lineArt(shape, ink))
        }
    }
}

@Composable
private fun touchExplorationEnabled(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    var enabled by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}

private fun Modifier.lineArt(shape: FactShape, ink: Color) = drawWithCache {
    val side = size.minDimension
    val stroke = Stroke(width = side * 0.005f)
    val paths = List(shape.lines) { line ->
        val t = line.toFloat() / (shape.lines - 1)
        val center = Offset(size.width / 2, size.height / 2 + side * shape.offset * (t - 0.5f))
        val rx = side * shape.width * (1f - shape.taper * t * t)
        val ry = side * shape.height * (1f + 0.25f * t)
        Path().apply { addOval(Rect(center.x - rx, center.y - ry, center.x + rx, center.y + ry)) }
    }
    onDrawBehind {
        paths.forEachIndexed { index, path ->
            val t = index.toFloat() / (shape.lines - 1)
            rotate(shape.rotation + shape.twist * t) {
                drawPath(path, ink, alpha = shape.opacity - 0.35f * t, style = stroke)
            }
        }
    }
}

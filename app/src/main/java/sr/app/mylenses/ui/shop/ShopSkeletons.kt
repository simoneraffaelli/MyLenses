package sr.app.mylenses.ui.shop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.theme.IndacoPanel

// Delay only the placeholder. A fast response can replace this composable immediately.
@Composable
private fun Skeleton(tag: String, content: @Composable SkeletonScope.() -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        visible = true
    }
    if (!visible) return

    val label = stringResource(R.string.shop_loading)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val phase = if (LocalMotion.current.enabled) {
        rememberInfiniteTransition(label = "Shop").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
            label = "Shimmer"
        )
    } else null
    // Share one clock across all shapes and read it only during drawing.
    val fill = Modifier.drawWithCache {
        val band = size.width * .8f
        val brush = if (phase != null && band > 0f) Brush.horizontalGradient(
            listOf(ink.copy(alpha = 0f), ink.copy(alpha = .08f), ink.copy(alpha = 0f)),
            endX = band
        ) else null
        onDrawBehind {
            drawRect(ink, alpha = .12f)
            if (brush != null && phase != null) {
                translate(left = (size.width + band) * phase.value - band) {
                    drawRect(brush, size = Size(band, size.height))
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().testTag(tag).clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }.clipToBounds().wrapContentHeight(Alignment.Top, unbounded = true),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) { SkeletonScope(fill).content() }
}

private class SkeletonScope(private val fill: Modifier) {
    @Composable
    fun Block(modifier: Modifier, shape: Shape = CircleShape) {
        Spacer(modifier.clip(shape).then(fill))
    }
}

@Composable
internal fun OpeningSkeleton(savedOnly: Boolean) {
    Skeleton("shop-opening") {
        Block(Modifier.fillMaxWidth().height(56.dp))
        if (!savedOnly) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Block(Modifier.weight(1f).height(56.dp), MaterialTheme.shapes.extraLarge)
                Block(Modifier.size(48.dp))
            }
            Block(Modifier.fillMaxWidth(.7f).height(12.dp))
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { Block(Modifier.weight(1f).height(32.dp)) }
            }
        }
        ProductRows()
    }
}

@Composable
internal fun ResultsSkeleton() {
    Skeleton("shop-results-loading") { ProductRows() }
}

@Composable
private fun SkeletonScope.ProductRows() {
    Block(Modifier.padding(vertical = 5.dp).fillMaxWidth(.36f).height(18.dp))
    repeat(3) { ProductPlaceholder() }
}

@Composable
internal fun PageSkeleton() {
    Skeleton("shop-page-loading") { ProductPlaceholder() }
}

@Composable
private fun SkeletonScope.ProductPlaceholder() {
    IndacoPanel {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Block(Modifier.weight(.42f).align(Alignment.CenterVertically).aspectRatio(1.48f),
                MaterialTheme.shapes.small)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Block(Modifier.fillMaxWidth(.92f).height(20.dp))
                Block(Modifier.fillMaxWidth(.68f).height(12.dp))
                Block(Modifier.fillMaxWidth(.52f).height(12.dp))
                Block(Modifier.padding(top = 6.dp).fillMaxWidth(.46f).height(20.dp))
                Block(Modifier.fillMaxWidth(.82f).height(12.dp))
            }
            Block(Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun OffersSkeleton() {
    Skeleton("shop-offers-loading") {
        Block(Modifier.fillMaxWidth(.4f).height(20.dp))
        IndacoPanel {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                repeat(2) { index ->
                    if (index > 0) HorizontalDivider()
                    Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Block(Modifier.fillMaxWidth(.45f).height(18.dp))
                            Block(Modifier.fillMaxWidth(.4f).height(18.dp))
                        }
                        Block(Modifier.fillMaxWidth(.64f).height(12.dp))
                        Block(Modifier.fillMaxWidth(.78f).height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FavoritePriceSkeleton() {
    Skeleton("shop-favorite-price-loading") {
        Block(Modifier.fillMaxWidth(.36f).height(20.dp))
        Block(Modifier.fillMaxWidth(.64f).height(12.dp))
    }
}

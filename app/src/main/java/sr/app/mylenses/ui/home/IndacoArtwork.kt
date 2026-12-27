package sr.app.mylenses.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import sr.app.mylenses.ui.motion.Artwork
import sr.app.mylenses.ui.motion.HomeMotion
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionFrame
import sr.app.mylenses.ui.motion.motionTarget
import sr.app.mylenses.ui.motion.motionTouch
import sr.app.mylenses.ui.motion.waveHeight
import kotlin.math.cos
import kotlin.math.sin

// All six gradients rotate together. Composite them once per theme instead of
// shading each overlapping pixel again on every frame.
private fun orbGlow(dark: Boolean): ImageBitmap {
    val image = ImageBitmap(384, 384)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(384f, 384f)) {
        fun mist(x: Float, y: Float, radius: Float, color: Color, alpha: Float) {
            val center = Offset(x, y)
            val brush = Brush.radialGradient(
                0f to color.copy(alpha = alpha),
                0.52f to color.copy(alpha = alpha * 0.74f),
                0.78f to color.copy(alpha = alpha * 0.27f),
                1f to color.copy(alpha = 0f),
                center = center, radius = radius
            )
            drawCircle(brush, radius, center, alpha = if (dark) 0.83f else 0.91f)
        }
        mist(192f, 192f, 185f, Color(0xFF6375FD), 0.55f)
        mist(192f, 192f, 137f, Color(0xFF3338B4), 1f)
        mist(205f, 195f, 114f, Color(0xFF302BA6), 1f)
        mist(219f, 146f, 101f, Color(0xFF597BFF), 0.94f)
        mist(123f, 181f, 96f, Color(0xFF9967FF), 0.83f)
        mist(175f, 256f, 97f, Color(0xFF617AFF), 0.78f)
    }
    image.prepareToDraw()
    return image
}

@Composable
internal fun IndacoOrb(motion: HomeMotion, dark: Boolean, modifier: Modifier = Modifier) {
    val seta = remember(motion) { SetaRenderer() }
    val glow = remember(dark) { orbGlow(dark) }
    Box(modifier.motionTarget(motion, Artwork.Orb).motionTouch(motion, orb = true).drawWithCache {
        val unit = size.minDimension / 384f
        if (unit <= 0f) return@drawWithCache onDrawBehind {}
        onDrawBehind {
            val frame = motion.orbFrame
            val time = frame.seconds
            val offsetX = size.width * (frame.roll * 0.021f + sin(time * 0.54).toFloat() * 0.005f)
            val offsetY = size.height * (frame.pitch * 0.0195f + (cos(time * 0.56).toFloat() - 1f) * 0.007f)
            val zoom = 1f + 0.017f * sin(time * 0.61).toFloat() + 0.052f * frame.lift
            val mistAngle = 0.33 * sin(time * 0.26 + 0.46) + frame.roll * 0.35
            val spin = 0.057 * time + 0.07 * sin(0.28 * time) + frame.roll * 0.15
            translate(center.x + offsetX, center.y + offsetY) {
                scale(unit * zoom, unit * zoom, Offset.Zero) {
                    rotate(Math.toDegrees(mistAngle).toFloat(), Offset.Zero) {
                        drawImage(glow, topLeft = Offset(-192f, -192f))
                    }
                    rotate(Math.toDegrees(spin).toFloat(), Offset.Zero) {
                        drawIntoCanvas { seta.draw(it.nativeCanvas, frame) }
                    }
                }
            }
        }
    })
}

// A pair may arrive from Room before its editor closes. Start both eyes together
// once Home is in front, and keep the progress when an unrelated sheet closes.
@Composable
internal fun rememberPairFill(pairId: Long, ready: Boolean): State<Float> {
    val enabled = LocalMotion.current.enabled
    val fill = remember(pairId) { Animatable(if (ready && !enabled) 1f else 0f) }
    LaunchedEffect(fill, ready, enabled) {
        if (!ready || fill.value == 1f) return@LaunchedEffect
        if (enabled) fill.animateTo(1f, tween(650)) else fill.snapTo(1f)
    }
    return fill.asState()
}

@Composable
internal fun LiquidLevel(
    motion: HomeMotion, fraction: Float, fill: State<Float>, right: Boolean, dark: Boolean, modifier: Modifier = Modifier
) {
    val track = if (dark) Color(0xFF3C425F) else Color(0xFFE1E4F2)
    val part = if (right) Artwork.Right else Artwork.Left
    val target = if (fraction > 0f && fraction < 1f) modifier.motionTarget(motion, part) else modifier
    Box(target.clip(CircleShape).background(track).drawWithCache {
        if (fraction <= 0f || size.isEmpty()) return@drawWithCache onDrawBehind {}
        val y = size.height * (1f - fraction)
        val front = Brush.linearGradient(
            0f to if (dark) Color(0xFFD5DCFF) else Color(0xFF6572DD),
            0.44f to if (dark) Color(0xFFA5AFFF) else Color(0xFF5364E0),
            1f to if (dark) Color(0xFF8B91FF) else Color(0xFF3C46B7),
            start = Offset(0f, y), end = Offset(size.width * 0.66f, size.height)
        )
        val back = if (dark) Color(0xFF6D7BC2) else Color(0xFFA6AFF9)
        val edge = if (dark) Color(0xFFE5E9FF) else Color(0xFF8090ED)
        val far = Path()
        val near = Path()
        val rim = Stroke(width = size.width / 72f)
        fun wave(path: Path, layer: Int, level: Float, frame: MotionFrame) {
            path.rewind()
            for (step in 0..36) {
                val u = step / 36f
                val height = size.height * waveHeight(level, u, right, layer, frame)
                if (step == 0) path.moveTo(0f, height) else path.lineTo(size.width * u, height)
            }
            path.lineTo(size.width, size.height)
            path.lineTo(0f, size.height)
            path.close()
        }
        onDrawBehind {
            val level = fraction * fill.value
            if (level <= 0f) return@onDrawBehind
            if (level == 1f) {
                drawRect(front)
            } else {
                val frame = motion.frame
                wave(far, 1, level, frame)
                wave(near, 0, level, frame)
                drawPath(far, back)
                drawPath(near, front)
                drawPath(near, edge, style = rim)
            }
        }
    })
}

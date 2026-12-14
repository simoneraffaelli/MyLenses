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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import sr.app.mylenses.ui.motion.Artwork
import sr.app.mylenses.ui.motion.HomeMotion
import sr.app.mylenses.ui.motion.LocalMotion
import sr.app.mylenses.ui.motion.MotionFrame
import sr.app.mylenses.ui.motion.RibbonMesh
import sr.app.mylenses.ui.motion.ribbonPose
import sr.app.mylenses.ui.motion.motionTarget
import sr.app.mylenses.ui.motion.motionTouch
import sr.app.mylenses.ui.motion.waveHeight
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private data class Fabric(
    val tilt: Double, val turn: Double, val seed: Double,
    val base: Color, val tint: Color, val shine: Color
)

private val fabrics = listOf(
    Fabric(0.4, 0.74, 2.1, Color(0xFF6466FF), Color(0xFFB0C5FF), Color(0xFFE5FEFF)),
    Fabric(2.35, 0.96, 4.2, Color(0xFF6743EE), Color(0xFFCDA3FF), Color(0xFFFFF3FF)),
    Fabric(-0.94, 1.44, 0.2, Color(0xFF3654F5), Color(0xFF7FDFFF), Color(0xFFEAFFFF)),
    Fabric(1.32, 1.82, 5.6, Color(0xFF6653E8), Color(0xFFAB97FF), Color(0xFFFCEFFF))
)

private data class Mist(val center: Offset, val radius: Float, val brush: Brush)

// Project the four translucent fabrics once. A fixed resolution bounds the shared cache
// to 4 × 320 × 320 × 4 bytes, independent of screen size and number of Home visits.
private const val TextureEdge = 320
private const val TextureScale = TextureEdge / 304f
private val ribbonTextures by lazy { fabrics.map { renderRibbon(it) } }

@Composable
internal fun IndacoOrb(motion: HomeMotion, dark: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.motionTarget(motion, Artwork.Orb).motionTouch(motion, orb = true).drawWithCache {
        val scale = size.minDimension / 384f
        if (scale <= 0f) return@drawWithCache onDrawBehind {}
        fun mist(x: Int, y: Int, radius: Int, color: Color, alpha: Float): Mist {
            val center = Offset(x * scale, y * scale)
            val brush = Brush.radialGradient(
                0f to color.copy(alpha = alpha),
                0.52f to color.copy(alpha = alpha * 0.74f),
                0.78f to color.copy(alpha = alpha * 0.27f),
                1f to color.copy(alpha = 0f),
                center = center, radius = radius * scale
            )
            return Mist(center, radius * scale, brush)
        }
        val glow = listOf(
            mist(192, 192, 185, Color(0xFF6375FD), 0.55f),
            mist(192, 192, 137, Color(0xFF3338B4), 1f),
            mist(205, 195, 114, Color(0xFF302BA6), 1f),
            mist(219, 146, 101, Color(0xFF597BFF), 0.94f),
            mist(123, 181, 96, Color(0xFF9967FF), 0.83f),
            mist(175, 256, 97, Color(0xFF617AFF), 0.78f)
        )
        val ribbons = ribbonTextures
        val unit = scale / TextureScale
        val origin = Offset(-TextureEdge / 2f, -TextureEdge / 2f)
        onDrawBehind {
            val frame = motion.frame
            val time = frame.seconds
            val offsetX = size.width * (frame.roll * 0.021f + sin(time) * 0.0076f)
            val offsetY = size.height * (frame.pitch * 0.0195f + (cos(time * 0.86f) - 1f) * 0.0112f)
            val zoom = 1f + 0.028f * sin(time * 0.8f) + 0.06f * frame.pulse
            translate(offsetX, offsetY) {
                scale(zoom) {
                    rotate((0.33f * sin(time * 0.455f + 0.46f) + frame.roll * 0.55f) * 57.29578f) {
                        for (mist in glow) {
                            drawCircle(mist.brush, mist.radius, mist.center, alpha = if (dark) 0.83f else 0.91f)
                        }
                    }
                    translate(center.x, center.y) {
                        for (i in fabrics.indices) {
                            val fabric = fabrics[i]
                            val pose = ribbonPose(fabric.tilt, fabric.turn, fabric.seed, frame)
                            rotate(pose.degrees, Offset.Zero) {
                                scale(unit * pose.width, unit * pose.height, Offset.Zero) {
                                    drawImage(ribbons[i], topLeft = origin)
                                }
                            }
                        }
                    }
                }
            }
        }
    })
}

private fun renderRibbon(fabric: Fabric): ImageBitmap = with(fabric) {
    val scale = TextureScale
    val mesh = RibbonMesh(turn, seed, scale)
    val image = ImageBitmap(TextureEdge, TextureEdge)
    val size = Size(TextureEdge.toFloat(), TextureEdge.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), size) {
        val end = Offset(115f * scale, 0f)
        val fill = Brush.linearGradient(
            0f to tint.copy(alpha = 0.4f), 0.31f to base, 0.78f to tint, 1f to shine.copy(alpha = 0.73f),
            start = -end, end = end
        )
        val edge = Brush.linearGradient(
            0f to shine.copy(alpha = 0f), 0.44f to tint, 0.7f to shine, 1f to shine.copy(alpha = 0.2f),
            start = -end, end = end
        )
        val path = Path()
        val halo = Stroke(7f * scale)
        translate(center.x, center.y) {
            for (index in mesh.paths.indices) {
                val last = RibbonMesh.LINES - 1
                val k = index.toDouble() / last
                val width = when (index) {
                    0 -> 1.3f
                    last -> 2.45f
                    else -> 6.3f
                }
                val opacity = when (index) {
                    0 -> 0.34f
                    last -> 0.9f
                    else -> (0.048 + 0.17 * k * k + 0.12 * k.pow(10)).toFloat()
                }
                val brush = if (index == 0 || index == last) edge else fill
                val points = mesh.paths[index]
                path.rewind()
                path.moveTo(points[0], points[1])
                for (p in 2 until points.size step 2) path.lineTo(points[p], points[p + 1])
                path.close()
                if (index == last) drawPath(path, brush, alpha = 0.24f, style = halo)
                drawPath(path, brush, alpha = opacity, style = Stroke(width * scale, join = StrokeJoin.Round))
            }
        }
    }
    image.prepareToDraw()
    image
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

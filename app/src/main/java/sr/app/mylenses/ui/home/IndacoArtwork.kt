package sr.app.mylenses.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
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
private data class ThreadLine(val path: Path, val brush: Brush, val stroke: Stroke, val alpha: Float)

// The four projected ribbons at rest in Indaco Seta II's 384-unit coordinate system.
// Build paths and gradients only for the current drawing size. No frame clock or sensors.
@Composable
internal fun IndacoOrb(dark: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.drawWithCache {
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
        val lines = fabrics.flatMap { it.project(scale) }
        val halo = Stroke(7f * scale)
        onDrawBehind {
            rotate(8.4f) {
                for (mist in glow) {
                    drawCircle(mist.brush, mist.radius, mist.center, alpha = if (dark) 0.83f else 0.91f)
                }
            }
            translate(center.x, center.y) {
                for (line in lines) {
                    if (line.alpha > 0.8f) drawPath(line.path, line.brush, alpha = 0.24f, style = halo)
                    drawPath(line.path, line.brush, alpha = line.alpha, style = line.stroke)
                }
            }
        }
    })
}

private fun Fabric.project(scale: Float): List<ThreadLine> {
    val time = 0.46
    val phase = seed + time
    val roll = tilt + time * 0.34 + 0.32 * sin(phase)
    val pitch = turn + 0.29 * cos(phase * 0.82)
    val cr = cos(roll)
    val sr = sin(roll)
    val cp = cos(pitch)
    val sp = sin(pitch)
    val end = Offset(cr.toFloat(), sr.toFloat()) * (115f * scale)
    val fill = Brush.linearGradient(
        0f to tint.copy(alpha = 0.4f), 0.31f to base, 0.78f to tint, 1f to shine.copy(alpha = 0.73f),
        start = -end, end = end
    )
    val edge = Brush.linearGradient(
        0f to shine.copy(alpha = 0f), 0.44f to tint, 0.7f to shine, 1f to shine.copy(alpha = 0.2f),
        start = -end, end = end
    )
    return List(19) { index ->
        val k = index / 18.0
        val w = k * 2 - 1
        val path = Path()
        for (sample in 0 until 76) {
            val a = sample * 2 * PI / 76
            val wave = 0.44 * sin(2 * a + phase) + 0.17 * cos(3 * a - time + seed)
            val bend = wave + 0.15 * sin(phase * 0.83) + w * (0.32 + 0.23 * sin(a + time * 0.61 + seed))
            val r = 105 + 6 * cos(3 * a + phase * 0.73 + seed) + 6 * sin(2 * a - phase) + w * 6
            val x = r * cos(a) * cos(bend)
            val y = r * sin(a) * cos(bend)
            val z = r * sin(bend)
            val py = y * cp - z * sp
            val perspective = (1.04 + 0.0012 * (y * sp + z * cp)) * scale
            val px = ((x * cr - py * sr) * perspective).toFloat()
            val screenY = ((x * sr + py * cr) * perspective).toFloat()
            if (sample == 0) path.moveTo(px, screenY) else path.lineTo(px, screenY)
        }
        path.close()
        val width = when (index) {
            0 -> 1.3f
            18 -> 2.45f
            else -> 6.3f
        }
        val opacity = when (index) {
            0 -> 0.34f
            18 -> 0.9f
            else -> (0.048 + 0.17 * k * k + 0.12 * k.pow(10)).toFloat()
        }
        ThreadLine(path, if (index == 0 || index == 18) edge else fill, Stroke(width * scale, join = StrokeJoin.Round), opacity)
    }
}

@Composable
internal fun LiquidLevel(fraction: Float, right: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val track = if (dark) Color(0xFF3C425F) else Color(0xFFE1E4F2)
    Box(modifier.clip(CircleShape).background(track).drawWithCache {
        if (fraction <= 0f || size.isEmpty()) return@drawWithCache onDrawBehind {}
        val y = size.height * (1f - fraction)
        val amplitude = minOf(y, size.height - y, size.height * 0.23f)
        val front = Brush.linearGradient(
            0f to if (dark) Color(0xFFD5DCFF) else Color(0xFF6572DD),
            0.44f to if (dark) Color(0xFFA5AFFF) else Color(0xFF5364E0),
            1f to if (dark) Color(0xFF8B91FF) else Color(0xFF3C46B7),
            start = Offset(0f, y), end = Offset(size.width * 0.66f, size.height)
        )
        val back = if (dark) Color(0xFF6D7BC2) else Color(0xFFA6AFF9)
        val edge = if (dark) Color(0xFFE5E9FF) else Color(0xFF8090ED)
        fun wave(layer: Int) = Path().apply {
            for (step in 0..36) {
                val u = step / 36f
                val ripple = 5 * sin(u * 2 * PI + (if (right) 1 else 0) + layer * 2)
                val height = y + amplitude * ((ripple - layer * 9 - 6 * (2 * u - 1).pow(8)) / 82).toFloat()
                if (step == 0) moveTo(0f, height) else lineTo(size.width * u, height)
            }
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        val far = wave(1)
        val near = wave(0)
        val rim = Stroke(width = size.width / 72f)
        onDrawBehind {
            if (fraction == 1f) drawRect(front) else {
                drawPath(far, back)
                drawPath(near, front)
                drawPath(near, edge, style = rim)
            }
        }
    })
}

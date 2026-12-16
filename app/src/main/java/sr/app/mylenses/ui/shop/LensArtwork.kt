package sr.app.mylenses.ui.shop

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

@Composable
internal fun LensArtwork(modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    val sky = Color(0xFF72D7F2)
    Canvas(modifier) {
        val d = size.minDimension
        drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.22f), Color.Transparent), radius = d / 2))
        rotate(-21f) {
            val edge = Path().apply {
                moveTo(d * .05f, d * .42f)
                cubicTo(d * .14f, d * .99f, d * .86f, d * .99f, d * .95f, d * .42f)
                cubicTo(d * .95f, d * .14f, d * .05f, d * .14f, d * .05f, d * .42f)
            }
            drawPath(edge, Brush.linearGradient(
                listOf(sky.copy(alpha = .35f), ink.copy(alpha = .45f), ink, sky),
                start = Offset(d * .1f, d * .25f), end = Offset(d * .9f, d * .8f)
            ))
            val oval = Size(d * .90f, d * .42f)
            val top = Offset(d * .05f, d * .21f)
            drawOval(Brush.verticalGradient(
                listOf(ink, sky.copy(alpha = .85f), Color.White.copy(alpha = .62f)),
                startY = d * .2f, endY = d * .66f
            ), top, oval)
            drawOval(Color.White.copy(alpha = .82f), top, oval, style = Stroke(d * .013f))
            drawArc(Color.White.copy(alpha = .65f), 97f, 53f, false,
                Offset(.15f * d, .27f * d), Size(.70f * d, .47f * d), style = Stroke(.015f * d))
        }
    }
}

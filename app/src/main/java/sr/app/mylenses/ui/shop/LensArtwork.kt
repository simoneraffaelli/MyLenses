package sr.app.mylenses.ui.shop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sr.app.mylenses.utils.data.store.StoreProduct

// Original schematic illustrations. No remote images, third-party tracking or product-specific assets.
private val palettes = listOf(
    Color(0xFF582438) to Color(0xFFAC5437),
    Color(0xFF114487) to Color(0xFF258CC8),
    Color(0xFF00676D) to Color(0xFF28B5AA),
    Color(0xFF453A97) to Color(0xFF8874DF)
)

@Composable
internal fun PackIllustration(product: StoreProduct, pack: Int, modifier: Modifier = Modifier) {
    val line = product.line?.takeIf { it.isNotBlank() } ?: product.name
    val (base, end) = palettes[Math.floorMod(line.hashCode(), palettes.size)]
    Box(modifier.aspectRatio(1.48f).rotate(-7f).clearAndSetSemantics { }) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val x = .91f * w
            val y = .115f * h
            drawPath(Path().apply {
                moveTo(0f, y)
                lineTo(w - x, 0f)
                lineTo(w, 0f)
                lineTo(x, y)
                close()
            }, Brush.horizontalGradient(listOf(Color.White, end.copy(alpha = .8f))))
            drawPath(Path().apply {
                moveTo(x, y)
                lineTo(w, 0f)
                lineTo(w, h - y)
                lineTo(x, h)
                close()
            }, Brush.verticalGradient(listOf(base, Color(0xFF182039))))
            drawRect(Brush.linearGradient(listOf(base, end)), Offset(0f, y), Size(x, h - y))
            clipRect(0f, y, x, h) {
                repeat(9) { i ->
                    drawCircle(
                        Color.White.copy(alpha = .55f - i * .045f), h * (.31f + i * .054f),
                        Offset(x * 1.04f, h * 1.02f), style = Stroke(w * .009f)
                    )
                }
            }
        }
        Text(
            line, Modifier.align(Alignment.CenterStart).padding(start = 5.dp).fillMaxWidth(.77f),
            color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp),
            lineHeight = 12.sp, overflow = TextOverflow.Ellipsis
        )
        Text(
            pack.toString(), Modifier.align(Alignment.BottomEnd).padding(end = 11.dp, bottom = 2.dp),
            color = Color.White, fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

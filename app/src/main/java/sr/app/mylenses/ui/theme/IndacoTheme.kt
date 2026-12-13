package sr.app.mylenses.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import sr.app.mylenses.R

private val LightColors = lightColorScheme(
    primary = Color(0xFF5364E0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE1FF),
    onPrimaryContainer = Color(0xFF272C48),
    background = Color(0xFFF1F2FA),
    onBackground = Color(0xFF272C48),
    surface = Color(0xFFFAFBFF),
    onSurface = Color(0xFF272C48),
    onSurfaceVariant = Color(0xFF414868),
    surfaceContainer = Color(0xCBFDFDFF),
    outlineVariant = Color(0xCCFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8B91FF),
    onPrimary = Color(0xFF131731),
    primaryContainer = Color(0xFF3B4371),
    onPrimaryContainer = Color(0xFFF4F4FF),
    background = Color(0xFF191C2C),
    onBackground = Color(0xFFF4F4FF),
    surface = Color(0xFF272C40),
    onSurface = Color(0xFFF4F4FF),
    onSurfaceVariant = Color(0xFFC7CDE6),
    surfaceContainer = Color(0xF0292E46),
    outlineVariant = Color(0x26FFFFFF)
)

private val HeadingWeight = FontWeight(350)
private val DmSans = FontFamily(
    Font(
        R.font.dm_sans,
        weight = HeadingWeight,
        variationSettings = FontVariation.Settings(FontVariation.weight(350), FontVariation.opticalSizing(32.sp))
    ),
    Font(
        R.font.dm_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400), FontVariation.opticalSizing(20.sp))
    )
)

private val IndacoTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = DmSans,
        fontWeight = HeadingWeight,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.048).em
    ),
    titleLarge = TextStyle(
        fontFamily = DmSans,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.03).em
    ),
    bodyLarge = TextStyle(
        fontFamily = DmSans,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = DmSans,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = DmSans,
        fontSize = 15.sp,
        lineHeight = 21.sp
    )
)

private val IndacoShapes = Shapes(extraLarge = RoundedCornerShape(28.dp))

@Composable
internal fun IndacoTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = IndacoTypography,
        shapes = IndacoShapes,
        content = content
    )
}

@Composable
internal fun IndacoScreen(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    IndacoTheme(darkTheme) {
        Box(
            modifier = modifier.fillMaxSize().indacoBackground(darkTheme).safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            content()
        }
    }
}

// Keep the gradient fixed to the window while the content scrolls inside the safe area.
private fun Modifier.indacoBackground(dark: Boolean) = drawWithCache {
    if (size.isEmpty()) return@drawWithCache onDrawBehind {}
    val direction = Offset(0.342f, 0.94f) // 160° in the Indaco Seta II prototype
    val extent = direction * ((size.width * direction.x + size.height * direction.y) / 2f)
    val paper = Brush.linearGradient(
        0f to if (dark) Color(0xFF1B1E31) else Color(0xFFF8F9FF),
        (if (dark) 0.60f else 0.62f) to if (dark) Color(0xFF141627) else Color(0xFFE8ECF9),
        1f to if (dark) Color(0xFF1B1E31) else Color(0xFFEFF2FA),
        start = size.center - extent,
        end = size.center + extent
    )
    val glowCenter = Offset(size.width * 1.05f, size.height * 0.16f)
    val radius = size.width * 0.9f
    val tint = if (dark) Color(0x80414980) else Color(0xA6C9D0F2)
    val glow = Brush.radialGradient(listOf(tint, tint.copy(alpha = 0f)), glowCenter, radius)
    onDrawBehind {
        drawRect(paper)
        scale(1f, size.height * 0.32f / radius, glowCenter) {
            drawCircle(glow, radius, glowCenter)
        }
    }
}

package sr.app.mylenses.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import sr.app.mylenses.ui.motion.SetaFrame
import sr.app.mylenses.ui.motion.SetaMesh
import kotlin.math.pow
import kotlin.random.Random

// The brightness across a ribbon is fixed. Bake that cross-section once and
// interpolate its opacity along the curve using the mesh's vertex colours.
private class Silk(hue: Int, light: Int, white: Int) {
    val veil = texture(128, 4) { canvas, paint ->
        paint.color = light
        paint.alpha = 41
        canvas.drawPaint(paint)
        paint.strokeWidth = 3f
        paint.alpha = 100
        for (i in 1..7) {
            val x = (i / 7f).pow(1.28f) * 126f
            canvas.drawLine(x, 0f, x, 4f, paint)
        }
    }

    val edge = texture(144, 4) { canvas, paint ->
        paint.shader = LinearGradient(
            72f, 0f, 72f + 6 * SetaMesh.HALF_WIDTH, 0f,
            intArrayOf(white, white, light, hue, hue and 0x45ffffff, hue and 0x15ffffff, hue and 0x00ffffff),
            floatArrayOf(0f, 0.063f, 0.095f, 0.16f, 0.21f, 0.48f, 1f),
            Shader.TileMode.MIRROR
        )
        canvas.drawPaint(paint)
    }

    val tip = texture(96, 96) { canvas, paint ->
        paint.shader = RadialGradient(
            48f, 48f, 48f,
            intArrayOf(white, white, light, hue and 0x8cffffff.toInt(), hue and 0x24ffffff, hue and 0x00ffffff),
            floatArrayOf(0f, 0.07f, 0.10f, 0.21f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPaint(paint)
    }

    private inline fun texture(width: Int, height: Int, draw: (Canvas, Paint) -> Unit): Bitmap {
        val bitmap = createBitmap(width, height)
        draw(Canvas(bitmap), Paint(Paint.ANTI_ALIAS_FLAG))
        bitmap.prepareToDraw()
        return bitmap
    }
}

private val silks by lazy {
    arrayOf(
        Silk(0xff2aa6ff.toInt(), 0xff55ecff.toInt(), 0xfff6ffff.toInt()),
        Silk(0xff9750ff.toInt(), 0xffedabff.toInt(), 0xfffff9ff.toInt()),
        Silk(0xff374bff.toInt(), 0xff95c7ff.toInt(), 0xfff9feff.toInt()),
        Silk(0xff5241ff.toInt(), 0xffbbabff.toInt(), 0xfffbfcff.toInt()),
        Silk(0xff3d8cff.toInt(), 0xffa3e6ff.toInt(), 0xfff4faff.toInt())
    )
}

internal class SetaRenderer(seed: Int = Random.nextInt(65535)) {
    private val mesh = SetaMesh(seed)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val bounds = RectF()
    private var lastFrame: SetaFrame? = null

    fun draw(canvas: Canvas, frame: SetaFrame) {
        if (lastFrame !== frame) {
            mesh.update(frame)
            lastFrame = frame
        }
        val textures = silks
        for (trail in mesh.trails) {
            val silk = textures[trail.id / 2]
            canvas.drawBitmapMesh(silk.veil, 1, SetaMesh.STEPS, trail.veil, 0, trail.colors, 0, paint)
        }
        // Additive light is independent of drawing order, including at crossings.
        for (trail in mesh.trails) {
            val silk = textures[trail.id / 2]
            glow.alpha = 255
            canvas.drawBitmapMesh(silk.edge, 1, SetaMesh.STEPS, trail.light, 0, trail.colors, 0, glow)
            val x = trail.veil[0]
            val y = trail.veil[1]
            val r = trail.tipRadius
            bounds.set(x - r, y - r, x + r, y + r)
            glow.alpha = (Color.alpha(trail.colors[0]) * 1.2f).toInt().coerceAtMost(255)
            canvas.drawBitmap(silk.tip, null, bounds, glow)
        }
    }
}

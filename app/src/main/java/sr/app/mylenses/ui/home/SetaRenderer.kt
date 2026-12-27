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

// The mesh supplies both tint and opacity. A single set of masks serves all
// pairs as their colours drift, without new bitmaps, filters or extra draws.
private object Silk {
    val veil = texture(128, 4) { canvas, paint ->
        paint.color = Color.WHITE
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
            intArrayOf(
                Color.WHITE, Color.WHITE, 0xffe6ecff.toInt(), 0xff869eff.toInt(),
                0x45869eff, 0x15869eff, 0x00869eff
            ),
            floatArrayOf(0f, 0.063f, 0.095f, 0.16f, 0.21f, 0.48f, 1f),
            Shader.TileMode.MIRROR
        )
        canvas.drawPaint(paint)
    }

    val tip = texture(96, 96) { canvas, paint ->
        paint.shader = RadialGradient(
            48f, 48f, 48f,
            intArrayOf(Color.WHITE, Color.WHITE, 0xffc6daff.toInt(), 0x8c6375fd.toInt(), 0x246375fd, 0x006375fd),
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

internal class SetaRenderer(seed: Int = Random.nextInt(65535)) {
    private val mesh = SetaMesh(seed)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        // Screen preserves colour where several threads overlap instead of clipping to white.
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val bounds = RectF()
    private var lastFrame: SetaFrame? = null

    fun draw(canvas: Canvas, frame: SetaFrame) {
        if (lastFrame !== frame) {
            mesh.update(frame)
            lastFrame = frame
        }
        for (trail in mesh.trails) {
            canvas.drawBitmapMesh(Silk.veil, 1, SetaMesh.STEPS, trail.veil, 0, trail.colors, 0, paint)
        }
        for (trail in mesh.trails) {
            glow.alpha = 255
            canvas.drawBitmapMesh(Silk.edge, 1, SetaMesh.STEPS, trail.light, 0, trail.colors, 0, glow)
            val x = trail.veil[0]
            val y = trail.veil[1]
            val r = trail.tipRadius
            bounds.set(x - r, y - r, x + r, y + r)
            glow.alpha = (Color.alpha(trail.colors[0]) * 1.26f).toInt().coerceAtMost(255)
            canvas.drawBitmap(Silk.tip, null, bounds, glow)
        }
    }
}

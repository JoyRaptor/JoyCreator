package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import cc.joycreator.joybrush.android.JbColors

/**
 * The trial heading style "Words on a brush underline" (UI-JBRAND Look sheet): a short tapered stroke in the JoyBrush
 * gradient under a heading's words. ART-1's `jb_underline` ("Tapered flick") is a mask filled with the gradient; without
 * it a drawn tapered stroke stands in.
 */
class BrushUnderline(private val context: Context) : Drawable() {

    private val p = JbColors.palette(context)
    private val d = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = minOf(b.width().toFloat(), 96f * d)
        val y = b.bottom - 2.5f * d
        paint.shader = LinearGradient(b.left.toFloat(), 0f, b.left + w, 0f, p.roomStart, p.roomEnd, Shader.TileMode.CLAMP)
        JbArt.drawable(context, JbArt.UNDERLINE)?.let { art ->
            box.set(b.left.toFloat(), b.bottom - ART_H_DP * d, b.left + w, b.bottom.toFloat())
            JbArt.through(canvas, art, box) { canvas.drawRect(box, paint) }
            return
        }
        path.reset()
        path.moveTo(b.left.toFloat(), y)
        path.quadTo(b.left + w * 0.5f, y - 2.4f * d, b.left + w, y - 0.6f * d)
        path.quadTo(b.left + w * 0.5f, y + 0.8f * d, b.left.toFloat(), y + 0.6f * d)
        path.close()
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** The art's height at its 96 dp width (96 x 6). */
        const val ART_H_DP = 6f
    }
}

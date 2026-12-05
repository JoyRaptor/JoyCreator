package cc.joycreator.joybrush.android.chrome

import androidx.core.graphics.ColorUtils
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The tool strip's size and colour marks (UI-JBRAND §K "Size button" and "Colour button"), drawn into a strip button.
 * ART-1's `ic_jb_wedge` and `ic_jb_palette` are used once they are in the app; until then these drawn shapes stand in.
 */
object StripMarks {

    /** The size as the strip shows it: the brush's size in px, "1k" style past 999. */
    fun sizeWords(px: Float): String {
        val n = px.roundToInt().coerceAtLeast(1)
        return if (n < 1000) n.toString() else "${(n / 100) / 10.0}k".replace(".0k", "k")
    }

    /** How full the wedge is for [px]: 1 px is nearly empty, 256 px and up full, on a log scale (as the old size dot). */
    fun wedgeFill(px: Float): Float = (ln(px.coerceIn(1f, 256f).toDouble()) / ln(256.0)).toFloat().coerceIn(0.06f, 1f)

    /** A number by default; the wedge (a Look setting) fills up as the size grows. */
    fun size(c: Canvas, kit: ChromeKit, paint: Paint, cx: Float, cy: Float, px: Float, wedge: Boolean, ink: Int = kit.p.drawerInk) {
        if (!wedge) {
            val words = sizeWords(px)
            paint.style = Paint.Style.FILL
            paint.color = ink
            paint.typeface = JbType.mono(kit.context)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = kit.dp(if (words.length <= 2) 14f else if (words.length == 3) 12f else 10.5f)
            c.drawText(words, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            return
        }
        val w = kit.dp(22f)
        val h = kit.dp(14f)
        val left = cx - w / 2f
        val bottom = cy + h / 2f
        val wedgePath = Path().apply { moveTo(left, bottom); lineTo(left + w, bottom); lineTo(left + w, bottom - h); close() }
        JbArt.drawable(kit.context, JbArt.WEDGE)?.let { art ->
            art.setTint(ColorUtils.setAlphaComponent(ink, 77))
            art.setBounds(left.toInt(), (bottom - h).toInt(), (left + w).toInt(), bottom.toInt())
            art.draw(c)
        } ?: run {
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(ink, 56)
            c.drawPath(wedgePath, paint)
        }
        val save = c.save()
        c.clipRect(left, bottom - h, left + w * wedgeFill(px), bottom)
        paint.style = Paint.Style.FILL
        paint.color = ink
        c.drawPath(wedgePath, paint)
        c.restoreToCount(save)
    }

    /** The colour button: a palette shape that takes the colour, with a paper-coloured outline and a thumb hole. */
    fun palette(c: Canvas, kit: ChromeKit, paint: Paint, cx: Float, cy: Float, colour: Int, ink: Int = kit.p.drawerInk) {
        val r = kit.dp(12f)
        val art = JbArt.drawable(kit.context, JbArt.PALETTE)
        if (art != null) {
            // The outline is the same shape a little larger in the paper colour, under the colour.
            val o = kit.dp(1.5f)
            art.setTint(ink)
            art.setBounds((cx - r - o).toInt(), (cy - r - o).toInt(), (cx + r + o).toInt(), (cy + r + o).toInt())
            art.draw(c)
            art.setTint(colour)
            art.setBounds((cx - r).toInt(), (cy - r).toInt(), (cx + r).toInt(), (cy + r).toInt())
            art.draw(c)
            return
        }
        val shape = Path().apply {
            // A rounded palette: an oval with a bite out of its lower right, and a thumb hole.
            addOval(RectF(cx - r, cy - r * 0.86f, cx + r, cy + r * 0.86f), Path.Direction.CW)
            val bite = Path().apply { addCircle(cx + r * 0.78f, cy + r * 0.62f, r * 0.42f, Path.Direction.CW) }
            val hole = Path().apply { addCircle(cx + r * 0.28f, cy + r * 0.28f, r * 0.17f, Path.Direction.CW) }
            op(bite, Path.Op.DIFFERENCE)
            op(hole, Path.Op.DIFFERENCE)
        }
        paint.style = Paint.Style.FILL
        paint.color = colour
        c.drawPath(shape, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.dp(1.5f)
        paint.color = ink
        c.drawPath(shape, paint)
    }
}

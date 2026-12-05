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
 * ART-1's `ic_jb_wedge_up` and `ic_jb_palette` are used; drawn shapes stand in if they are missing.
 */
object StripMarks {

    /** The size as the strip shows it: the brush's size in px, "1k" style past 999. */
    fun sizeWords(px: Float): String {
        val n = px.roundToInt().coerceAtLeast(1)
        return if (n < 1000) n.toString() else "${(n / 100) / 10.0}k".replace(".0k", "k")
    }

    /** How full the wedge is for [px]: 1 px is nearly empty, 256 px and up full, on a log scale (as the old size dot). */
    fun wedgeFill(px: Float): Float = (ln(px.coerceIn(1f, 256f).toDouble()) / ln(256.0)).toFloat().coerceIn(0.06f, 1f)

    /**
     * A number by default. With the Look's "Wedge" (the owner's pick, 12-05: the upright wedge "besides a number") the
     * upright wedge fills from the bottom as the size grows, the number beside it.
     */
    fun size(c: Canvas, kit: ChromeKit, paint: Paint, cx: Float, cy: Float, px: Float, wedge: Boolean, ink: Int = kit.p.drawerInk) {
        val words = sizeWords(px)
        paint.style = Paint.Style.FILL
        paint.color = ink
        paint.typeface = JbType.mono(kit.context)
        if (!wedge) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = kit.dp(if (words.length <= 2) 14f else if (words.length == 3) 12f else 10.5f)
            c.drawText(words, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            return
        }
        val box = wedgeBox(kit, paint, cx, cy, words)
        val art = JbArt.drawable(kit.context, JbArt.WEDGE)
        val shape = if (art == null) Path().apply {
            // The stand-in: the same upright wedge, wide at the top, narrow at the foot (16 x 22 as drawn).
            val w = box.width()
            moveTo(box.left + w * 6f / 16f, box.bottom); lineTo(box.left + w * 10f / 16f, box.bottom)
            lineTo(box.right, box.top); lineTo(box.left, box.top); close()
        } else null
        fun wedgeIn(colour: Int) {
            if (art != null) {
                art.setTint(colour)
                art.setBounds(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom))
                art.draw(c)
            } else {
                paint.color = colour
                c.drawPath(shape!!, paint)
            }
        }
        wedgeIn(ColorUtils.setAlphaComponent(ink, WEDGE_FAINT))
        val save = c.save()
        c.clipRect(box.left, box.bottom - box.height() * wedgeFill(px), box.right, box.bottom)
        wedgeIn(ink)
        c.restoreToCount(save)
        paint.color = ink
        paint.textAlign = Paint.Align.LEFT
        c.drawText(words, box.right + kit.dp(WEDGE_GAP_DP), cy - (paint.descent() + paint.ascent()) / 2f, paint)
    }

    /**
     * Where the upright wedge sits for [words] (16 x 22, [WEDGE_H_DP] tall), the wedge and the number beside it centred
     * on the button together. Sets [paint]'s typeface and text size for the number.
     */
    fun wedgeBox(kit: ChromeKit, paint: Paint, cx: Float, cy: Float, words: String): RectF {
        paint.typeface = JbType.mono(kit.context)
        paint.textSize = kit.dp(if (words.length <= 2) 12f else if (words.length == 3) 10.5f else 9f)
        val h = kit.dp(WEDGE_H_DP)
        val w = h * 16f / 22f
        val left = cx - (w + kit.dp(WEDGE_GAP_DP) + paint.measureText(words)) / 2f
        return RectF(left, cy - h / 2f, left + w, cy + h / 2f)
    }

    private const val OUTLINE_STEPS = 12
    const val WEDGE_H_DP = 17f
    const val WEDGE_GAP_DP = 2.5f
    /** The empty wedge: about 30 % of the ink. */
    const val WEDGE_FAINT = 77

    /** The colour button: a palette shape that takes the colour, with a paper-coloured outline and a thumb hole. */
    fun palette(c: Canvas, kit: ChromeKit, paint: Paint, cx: Float, cy: Float, colour: Int, ink: Int = kit.p.drawerInk) {
        val r = kit.dp(12f)
        val art = JbArt.drawable(kit.context, JbArt.PALETTE)
        if (art != null) {
            // The outline: a 1.5 dp ring round the shape itself (the art drawn in the paper colour shifted 1.5 dp round the
            // compass, under the colour). ART-1's `ic_jb_palette_line` waits: the owner set the hole question aside (12-05).
            val o = kit.dp(1.5f)
            art.setTint(ink)
            for (i in 0 until OUTLINE_STEPS) {
                val a = Math.PI * 2 * i / OUTLINE_STEPS
                val dx = (o * Math.cos(a)).toFloat()
                val dy = (o * Math.sin(a)).toFloat()
                art.setBounds(Math.round(cx - r + dx), Math.round(cy - r + dy), Math.round(cx + r + dx), Math.round(cy + r + dy))
                art.draw(c)
            }
            art.setTint(colour)
            art.setBounds(Math.round(cx - r), Math.round(cy - r), Math.round(cx + r), Math.round(cy + r))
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

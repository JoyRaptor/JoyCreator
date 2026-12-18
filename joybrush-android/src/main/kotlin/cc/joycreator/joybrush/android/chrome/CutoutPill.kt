package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.view.View
import cc.joycreator.joybrush.android.select.SelectAccent

/**
 * A choice pill (house rule: ON = solid cyan with the word punched out; off = a faint grey pill). Used by the paint
 * bucket's settings (GOTO-a) and the Text pop-up (GOTO-d). [face] draws the word in a font of its own (a font chip).
 */
@SuppressLint("ViewConstructor")
class CutoutPill(private val kit: ChromeKit, private val word: String, on: Boolean, private val face: Typeface? = null) : View(kit.context) {
    var chosen: Boolean = on
        set(value) { field = value; isSelected = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

    init { isSelected = on }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = kit.dp(20f)
        paint.shader = null
        if (chosen) {
            val layer = canvas.saveLayer(null, null)
            paint.shader = SelectAccent.shader(kit, w, h)
            canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
            paint.shader = null
            canvas.saveLayer(null, cut)
            drawWord(canvas, android.graphics.Color.BLACK)
            canvas.restoreToCount(layer)
        } else {
            paint.color = kit.ink(0.1f)
            canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
            drawWord(canvas, kit.p.drawerInk)
        }
    }

    private fun drawWord(canvas: Canvas, colour: Int) {
        paint.color = colour
        paint.textSize = kit.dp(if (face != null) 14f else 12f)
        paint.typeface = face
        paint.textAlign = Paint.Align.CENTER
        val fm = paint.fontMetrics
        canvas.drawText(word, width / 2f, height / 2f - (fm.ascent + fm.descent) / 2f, paint)
    }
}

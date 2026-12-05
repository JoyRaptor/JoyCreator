package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import cc.joycreator.joybrush.android.JbColors

/**
 * "Chosen" in JoyBrush (UI-JBRAND §K "Chosen" and "Chosen colour"), drawn behind the chosen chip, row, disc or group
 * button. By the Look sheet's "Chosen style": ART-1's **brush swash** (a long one for rows and chips, a round dab for
 * discs) used as a mask, or the **gradient pill** (the pop-up kit's chosen; also what shows while the swash art is
 * pending). Filled with the JoyBrush gradient, indigo to blue, or with the person's colour when "Your brush colour
 * everywhere" is on and that colour is not too grey to read as switched on ([ContrastGuard.tooGreyToFill]).
 *
 * [variant] picks one of the swash's variants, so a column of chosen things does not repeat one mark.
 */
class ChosenMark(
    private val context: Context,
    private val round: Boolean,
    private val variant: Int = 0,
    private val brushColour: () -> Int? = { null },
) : Drawable() {

    private val look = JbLook.of(context)
    private val p = JbColors.palette(context)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mask = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    private val r = RectF()

    /** The fill's two ends as chosen now: the gradient, or the guarded brush colour twice. */
    fun ends(): IntArray {
        val mine = brushColour()
        if (look.colourEverywhere && mine != null && !ContrastGuard.tooGreyToFill(mine)) return intArrayOf(mine, mine)
        return intArrayOf(p.roomStart, p.roomEnd)
    }

    /** The ink for words or an icon on this mark: white or black by the guard, against the fill's middle. */
    fun ink(): Int = ContrastGuard.inkOn(ends().let { if (it[0] == it[1]) it[0] else blend(it[0], it[1]) })

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        r.set(b)
        val e = ends()
        fill.shader = LinearGradient(r.left, 0f, r.right, 0f, e[0], e[1], Shader.TileMode.CLAMP)
        val art = if (look.swash) JbArt.drawable(context, if (round) JbArt.dab(variant) else JbArt.swash(variant)) else null
        if (art == null) {
            val rad = if (round) minOf(r.width(), r.height()) / 2f else r.height() / 2f
            if (round) canvas.drawCircle(r.centerX(), r.centerY(), rad, fill) else canvas.drawRoundRect(r, rad, rad, fill)
            return
        }
        val layer = canvas.saveLayer(r, null)
        art.bounds = b
        art.draw(canvas)
        fill.xfermode = mask
        canvas.drawRect(r, fill)
        fill.xfermode = null
        canvas.restoreToCount(layer)
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { fill.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /**
         * The swash's tail is its right-hand end and tapers over its last fifth (all four variants), so words on it must
         * end by this fraction of its width.
         */
        const val BODY = 0.8f

        /**
         * The room after a chip's content so the words end where the swash's body does: [before] is the room before the
         * content, [content] its width; never less than [min].
         */
        fun roomAfter(before: Float, content: Float, min: Float): Float = maxOf(min, (before + content) * (1f / BODY - 1f))

        private fun blend(a: Int, b: Int): Int {
            fun c(s: Int) = (((a shr s) and 0xFF) + ((b shr s) and 0xFF)) / 2
            return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
    }
}

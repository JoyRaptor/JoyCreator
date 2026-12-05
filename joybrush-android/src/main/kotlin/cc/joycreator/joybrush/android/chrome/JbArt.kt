package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat

/**
 * Where JoyBrush's new artwork plugs in (UI-JBRAND, art from ART-1). Every piece is asked for by the exact resource
 * name ART-1 delivers, looked up by name at run time: until the vector drawable is in `res/drawable`, a clean
 * placeholder stands in; once it is dropped in, it is used with no code change. The names and their placeholders are
 * listed on the UI-JBRAND card.
 *
 * Icons are tinted by the caller ([Drawable.setTint]); masks (swash, dab) are filled by the caller's gradient.
 */
object JbArt {

    /**
     * Brush-category icons, `ic_jb_cat_<id>`: one per shelf kind the app really has (`BrushShelf.Kind`, lower case),
     * plus the shelf's Import and New rows.
     */
    val CATEGORIES = cc.joycreator.joybrush.core.chrome.BrushShelf.Kind.values().filter { it != cc.joycreator.joybrush.core.chrome.BrushShelf.Kind.ALL }
        .map { it.name.lowercase() } + listOf("import", "new")

    fun category(kind: cc.joycreator.joybrush.core.chrome.BrushShelf.Kind) = category(kind.name.lowercase())

    /** Menu-group icons for Joybot's tiles, `ic_jb_group_<id>`. */
    val GROUPS = listOf("brush", "pen", "tilt", "paint", "files", "layers", "screen", "look")

    const val PALETTE = "ic_jb_palette"
    /** The colour button's paper outline, outer edge only, drawn over the colour in the same bounds. */
    const val PALETTE_LINE = "ic_jb_palette_line"
    /** The strip's Select tool: the rope lasso with a knot (owner's pick C, 12-05). */
    const val TOOL_SELECT = "ic_jb_tool_select"
    /** The water gauge's drop: the silhouette the water is drawn through, and the outline + graduations over it. */
    const val DROP_FILL = "ic_jb_drop_fill"
    const val DROP_LINE = "ic_jb_drop_line"
    /** The upright size wedge (16 x 22): faint whole, full ink from the bottom up to the size. */
    const val WEDGE = "ic_jb_wedge_up"
    const val UNDERLINE = "jb_underline"
    const val SWASH_VARIANTS = 4

    fun category(id: String) = "ic_jb_cat_$id"
    fun group(id: String) = "ic_jb_group_$id"
    fun swash(i: Int) = "jb_swash_${1 + Math.floorMod(i, SWASH_VARIANTS)}"
    fun dab(i: Int) = "jb_dab_${1 + Math.floorMod(i, SWASH_VARIANTS)}"

    /** True once ART-1's drawable named [name] is in the app. */
    fun has(c: Context, name: String): Boolean = id(c, name) != 0

    private fun id(c: Context, name: String): Int = c.resources.getIdentifier(name, "drawable", c.packageName)

    /** ART-1's drawable named [name], or null while it is pending. */
    fun drawable(c: Context, name: String): Drawable? {
        val id = id(c, name)
        if (id == 0) return null
        return try { ContextCompat.getDrawable(c, id)?.mutate() } catch (e: RuntimeException) { null }
    }

    private val keepInside by lazy { Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) } }

    /**
     * Draws [inside] only where the mask [art] is, keeping the mask's soft edges: the water through the drop, the
     * gradient through the underline. [art] is stretched to [box].
     */
    fun through(canvas: Canvas, art: Drawable, box: RectF, inside: () -> Unit) {
        val layer = canvas.saveLayer(box, null)
        inside()
        canvas.saveLayer(box, keepInside)
        art.setBounds(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom))
        art.draw(canvas)
        canvas.restoreToCount(layer)
    }

    /** An icon by name, or a lettered placeholder ([Glyph]) while the art is pending. */
    fun icon(c: Context, name: String, placeholder: String): Drawable = drawable(c, name) ?: Glyph(c, placeholder)

    /**
     * The placeholder for a pending icon: one or two letters in the house mono, centred, in the tint the caller sets.
     * Plain on purpose, so nobody mistakes it for the finished art.
     */
    class Glyph(c: Context, private val text: String) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(JbType.mono(c), Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            color = -1
        }
        private val size = Math.round(24f * c.resources.displayMetrics.density)

        override fun draw(canvas: Canvas) {
            val b = bounds
            paint.textSize = b.height() * if (text.length > 1) 0.46f else 0.62f
            val y = b.exactCenterY() - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(text, b.exactCenterX(), y, paint)
        }

        override fun setTint(tintColor: Int) { paint.color = tintColor; invalidateSelf() }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth(): Int = size
        override fun getIntrinsicHeight(): Int = size
    }
}

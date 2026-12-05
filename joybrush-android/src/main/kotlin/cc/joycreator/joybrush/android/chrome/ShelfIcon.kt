package cc.joycreator.joybrush.android.chrome

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * A brush-shelf row's icon (UI-JBRAND §K "Brush shelf"): the category's icon (ART-1's `ic_jb_cat_<kind>`, lettered
 * until it arrives) in a disc. Only the icon inverts when its shelf is chosen: the disc wears the chosen mark and the
 * icon its ink; the name beside it never inverts. Unchosen icons are grey on no fill.
 */
class ShelfIcon(private val kit: ChromeKit, artName: String, placeholder: String, private val variant: Int) : Drawable() {

    private val icon = JbArt.icon(kit.context, artName, placeholder)
    private val size = kit.dpi(DISC_DP)
    var chosen = false
        set(value) { field = value; mark = if (value) ChosenMark(kit.context, round = true, variant = variant) else null; invalidateSelf() }
    private var mark: ChosenMark? = null

    override fun draw(canvas: Canvas) {
        val b = bounds
        mark?.let { it.bounds = b; it.draw(canvas) }
        icon.setTint(mark?.ink() ?: kit.p.drawerDim)
        val k = kit.dpi(ICON_DP) / 2
        icon.setBounds(b.centerX() - k, b.centerY() - k, b.centerX() + k, b.centerY() + k)
        icon.draw(canvas)
    }

    override fun getIntrinsicWidth(): Int = size
    override fun getIntrinsicHeight(): Int = size
    override fun setAlpha(alpha: Int) { icon.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { icon.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** As drawn (ART-1): a 24 dp icon in a 36 dp disc. */
        const val DISC_DP = 36f
        const val ICON_DP = 24f
    }
}

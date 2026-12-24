package cc.joycreator.joybrush.android.chrome

import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.SampleCoverage

/** PRV-a: in a brush's settings, the pictures it is made of (its tip, its second tip), as it prints them. To look at, never a button. */
internal object BrushPicturesLine {
    const val TAG = "brush-pictures"

    /** Null for a brush made of no picture. [png] gives a picture's file by its path; asked off the main thread. */
    fun of(kit: ChromeKit, p: BrushPreset, png: (String) -> ByteArray?): View? {
        val tips = p.tip.sampled; val second = p.tip.dual?.image
        if (tips == null && second == null) return null
        val context = kit.context
        val side = kit.dpi(40f); val gap = kit.dpi(4f)
        val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(kit.dpi(6f), gap, kit.dpi(6f), gap) }
        val wanted = ArrayList<Pair<TipPictureView, () -> Bitmap?>>()
        val ink = kit.p.drawerInk
        fun group(name: String, paths: List<String>, coverage: SampleCoverage, invert: Boolean) {
            line.addView(TextView(context).apply {
                text = name; textSize = 11.5f; setTextColor(kit.p.drawerDim); setPadding(0, 0, gap * 2, 0)
            })
            for ((i, path) in paths.withIndex()) {
                val view = TipPictureView(context, (kit.p.sunk and 0xFFFFFF) or (0x8C shl 24), whole = true)
                kit.label(view, if (paths.size == 1) name else context.getString(R.string.jb_brush_picture_of, name, i + 1, paths.size))
                line.addView(view, LinearLayout.LayoutParams(side, side).apply { marginEnd = if (i == paths.lastIndex) gap * 4 else gap })
                wanted += view to { png(path)?.let { TipPictures.print(it, side, ink, coverage, invert) } }
            }
        }
        tips?.let { group(context.getString(R.string.jb_brush_tip), it.images, it.coverage, it.invert) }
        second?.let { group(context.getString(R.string.jb_brush_second_tip), listOf(it.image), it.coverage, it.invert) }
        kotlin.concurrent.thread(name = "brush pictures", isDaemon = true) {
            for ((view, make) in wanted) {
                val made = try { make() } catch (_: Exception) { null } ?: continue
                view.post { view.picture = made }
            }
        }
        return HorizontalScrollView(context).apply { tag = TAG; isHorizontalScrollBarEnabled = false; addView(line) }
    }
}

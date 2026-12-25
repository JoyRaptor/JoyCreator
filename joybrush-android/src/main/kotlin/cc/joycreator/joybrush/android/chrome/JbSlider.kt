package cc.joycreator.joybrush.android.chrome

import android.content.res.ColorStateList
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.SeekBar
import androidx.core.graphics.ColorUtils

/**
 * A JoyBrush slider (UI-JBRAND §K "Chosen colour"): the filled part of the track wears the chosen fill, the JoyBrush
 * gradient (indigo to blue) or, with "Your brush colour everywhere" on, the guarded brush colour; the rest of the track
 * is a faint line of drawer ink, and the thumb takes the fill's far end. Never the platform's accent, never the old cyan.
 */
object JbSlider {

    /** The track's thickness, dp. */
    const val TRACK_DP = 4f

    fun style(seek: SeekBar, kit: ChromeKit, brushColour: () -> Int? = { null }) {
        val ends = ChosenMark(kit.context, round = false, brushColour = brushColour).ends()
        val h = kit.dpi(TRACK_DP)
        val r = h / 2f
        val track = GradientDrawable().apply {
            cornerRadius = r
            setColor(ColorUtils.setAlphaComponent(kit.p.drawerInk, 64))
            setSize(1, h)
        }
        val fill = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, ends).apply {
            cornerRadius = r
            setSize(1, h)
        }
        // LEFT, not START: right to left the slider turns its whole track over, and START turned the fill back again
        val layers = LayerDrawable(arrayOf(track, ClipDrawable(fill, Gravity.LEFT, ClipDrawable.HORIZONTAL))).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                setLayerGravity(0, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
                setLayerGravity(1, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
                setLayerHeight(0, h)
                setLayerHeight(1, h)
            }
        }
        val progress = seek.progress
        seek.progressTintList = null
        seek.progressBackgroundTintList = null
        seek.progressDrawable = layers
        seek.thumbTintList = ColorStateList.valueOf(ends[1])
        // Setting a new drawable resets the level the clip shows: put the value back on it.
        seek.progress = 0
        seek.progress = progress
    }
}

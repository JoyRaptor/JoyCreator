package cc.joycreator.joybrush.android.select

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.core.select.ColourAdjust

/**
 * K17 + GOTO-b: Select's Adjust colour pop-up. Colour (hue, saturation, brightness: as before), Light (contrast, then
 * levels: shadows, midtones, highlights) and Warmth (temperature, tint). Each slider is one adjustment: it previews live
 * while it moves, writes ONE undo step when let go, then springs back to the middle so the next move starts from what is
 * there now (the old sliders' behaviour, kept). A cancelled touch, or closing the pop-up mid-drag, shows the paint as it
 * was. Every slider carries a hover label saying what it does.
 */
@SuppressLint("ViewConstructor")
class AdjustPanel(
    private val kit: ChromeKit,
    /** False once the selection this panel was opened for has gone or changed: nothing is sent then. */
    private val current: () -> Boolean,
    private val preview: (ColourAdjust) -> Unit,
    private val commit: (ColourAdjust) -> Unit,
    /** Put the paint back as it was (no history). */
    private val restore: () -> Unit,
    /** DAY-10: paint is selected, so it can be blurred and sharpened too. */
    paint: Boolean = false,
) : LinearLayout(kit.context) {

    private class Slider(val name: String, val label: String, val max: Int, val start: Int, val apply: (ColourAdjust, Int) -> ColourAdjust)

    private val controls = ArrayList<Pair<SeekBar, Int>>()
    private var previewing = false

    init {
        orientation = VERTICAL
        section("Colour", listOf(
            Slider("Hue", "Hue: turn every colour round the colour wheel", 360, 180) { a, p -> a.copy(hueDegrees = (p - 180).toFloat()) },
            Slider("Saturation", "Saturation: richer colours to the right, greyer to the left", 200, 100) { a, p -> a.copy(saturation = p / 100f) },
            Slider("Brightness", "Brightness: lighter to the right, darker to the left", 200, 100) { a, p -> a.copy(brightness = p / 100f) },
        ))
        section("Light", listOf(
            Slider("Contrast", "Contrast: lights lighter and darks darker to the right, flatter to the left", 200, 100) { a, p -> a.copy(contrast = p / 100f) },
            Slider("Shadows", "Shadows (levels black point): to the right, more of the dark becomes black", 100, 0) { a, p -> a.copy(black = p / 200f) },
            Slider("Midtones", "Midtones (levels): lift the middle tones to the right, sink them to the left", 200, 100) { a, p -> a.copy(gamma = midtones(p)) },
            Slider("Highlights", "Highlights (levels white point): to the left, more of the light becomes white", 100, 100) { a, p -> a.copy(white = 0.5f + p / 200f) },
        ))
        section("Warmth", listOf(
            Slider("Temperature", "Temperature: warmer (more orange) to the right, cooler (more blue) to the left", 200, 100) { a, p -> a.copy(temperature = (p - 100) / 100f) },
            Slider("Tint", "Tint: greener to the right, more magenta to the left", 200, 100) { a, p -> a.copy(tint = (p - 100) / 100f) },
        ))
        if (paint) section("Focus (shows when you let go)", listOf(
            Slider("Blur", "Blur: softer the further right; shows when you let go", 100, 0) { a, p -> a.copy(blur = reach(p)) },
            Slider("Sharpen", "Sharpen: crisper the further right; shows when you let go", 100, 0) { a, p -> a.copy(sharpen = p / 50f) },
            Slider("Soft edge", "Soft edge: the edge fades inward, further the further right; shows when you let go", 100, 0) { a, p -> a.copy(softEdge = reach(p)) },
        ))
    }

    /** Fine steps at the left, up to the longest at the right. */
    private fun reach(p: Int): Int = if (p == 0) 0 else 1 + Math.round(p * p / 10_000f * (cc.joycreator.joybrush.core.select.PaintFocus.MOST - 1))

    /** Midtones: the middle of the slider is 1; the ends are gamma 1/3 and 3. */
    private fun midtones(p: Int): Float = Math.pow(3.0, (p - 100) / 100.0).toFloat()

    /** Closing the pop-up mid-drag: show the paint as it was; nothing is written. */
    fun cancelPreview() {
        if (previewing && current()) restore()
        previewing = false
        controls.forEach { (seek, neutral) -> seek.progress = neutral }
    }

    private fun section(title: String, sliders: List<Slider>) {
        addView(TextView(context).apply {
            text = title
            textSize = 12f
            setTextColor(kit.ink(0.6f))
            setPadding(0, kit.dpi(8f), 0, kit.dpi(2f))
        })
        for (s in sliders) slider(s)
    }

    private fun slider(s: Slider) {
        val label = TextView(context).apply { text = s.name; textSize = 12f; setTextColor(kit.p.drawerInk) }
        val seek = SeekBar(context).apply { max = s.max; progress = s.start }
        controls += seek to s.start
        var value = ColourAdjust.NEUTRAL
        seek.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_CANCEL) cancelPreview()
            false // the SeekBar still sees the terminal event; its stop callback must find no live preview.
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar, p: Int, fromUser: Boolean) {
                if (!fromUser || !current()) return
                previewing = true
                value = s.apply(ColourAdjust.NEUTRAL, p)
                preview(value)
            }
            override fun onStartTrackingTouch(b: SeekBar) {
                cancelPreview()
                previewing = current()
            }
            override fun onStopTrackingTouch(b: SeekBar) {
                if (previewing && current()) {
                    previewing = false
                    commit(value)
                    controls.forEach { (c, neutral) -> c.progress = neutral }
                } else cancelPreview()
            }
        })
        kit.label(seek, s.label)
        kit.label(label, s.label)
        addView(label); addView(seek)
    }
}

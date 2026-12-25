package cc.joycreator.joybrush.android.select

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit

/** D2 / K18: Select settings and line actions, with selected words cut out of the locked cyan gradient. */
@SuppressLint("ViewConstructor")
@Suppress("UNUSED_PARAMETER") // Preserve existing host call compatibility while retiring the global controls (K25).
class SelectSettingsView(
    private val kit: ChromeKit,
    fingerSelects: Boolean,
    paintMakesLines: Boolean,
    private val onFingerSelects: (Boolean) -> Unit,
    private val onPaintMakesLines: (Boolean) -> Unit,
    pickLocked: Boolean = false,
    dimRest: Boolean = true,
    canPasteLines: Boolean = false,
    private val onSelectAllLines: () -> Unit = {},
    private val onPasteLines: () -> Unit = {},
    /** EVD-c: every bit of paint on this layer as one paint selection (null = the row is not offered). */
    private val onSelectAllPaint: (() -> Unit)? = null,
    private val onPickLocked: (Boolean) -> Unit = {},
    private val onDimRest: (Boolean) -> Unit = {},
    showLockedOption: Boolean = false,
    perBrushLinesOverrideShelf: Boolean = false,
    /**
     * JBX-02: the "Dim the rest" row stays hidden until the canvas can really dim (SEL-C3's compositor hook;
     * CanvasSelectionHost.dimRest is empty today). A switch that changes nothing is worse than none. The saved
     * choice ([SelectPreferences.dimRest]) is kept, so turning this on later brings the person's choice back.
     */
    showDimRest: Boolean = false,
    /** G9: copied paint can be pasted onto this layer. */
    canPastePaint: Boolean = false,
    private val onPastePaint: () -> Unit = {},
    /** Concepts parity (12-05): a Select drag draws a box instead of a lasso. */
    boxSelect: Boolean = false,
    private val onBoxSelect: (Boolean) -> Unit = {},
    /** DAY-1: what a picture does, kept here with the way it was before 12-25; null = not offered. */
    pictures: SelectPreferences? = null,
    private val onPictures: () -> Unit = {},
) : LinearLayout(kit.context) {
    init {
        orientation = VERTICAL
        heading("One finger, after using the pen")
        choices("Pans", "Selects", fingerSelects, onFingerSelects)
        heading("A drag selects with")
        choices("Lasso", "Box", boxSelect, onBoxSelect, label = "Select with a box")
        action("Select all lines", "Select every editable line on this layer", onSelectAllLines)
        onSelectAllPaint?.let { action("Select all paint", "Select all the paint on this layer, pictures included, to move, bend or recolour it", it) }
        if (canPasteLines) action("Paste", "Paste the copied editable lines onto this layer", onPasteLines)
        if (canPastePaint) action("Paste paint", "Paste the copied paint onto this layer", onPastePaint)
        pictures?.let { p ->
            toggle("A tap selects by colour", p.tapPicksColour) { p.tapPicksColour = it; onPictures() }
            toggle("A tap picks up a picture", p.tapPicksPictures) { p.tapPicksPictures = it; onPictures() }
            toggle("Colour, distort and bend on a picture's row", p.pictureRow) { p.pictureRow = it; onPictures() }
            toggle("A picture's copy gets its own layer", p.copyOnNewLayer) { p.copyOnNewLayer = it; onPictures() }
        }
        if (showLockedOption || pickLocked) toggle("Pick locked lines too", pickLocked, onPickLocked)
        if (showDimRest) toggle("Dim the rest while selecting", dimRest, onDimRest)
    }

    private fun action(words: String, label: String, run: () -> Unit) {
        addView(TextView(context).apply {
            text = words
            textSize = 13f
            setTextColor(kit.p.drawerInk)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(kit.dpi(8f), 0, kit.dpi(8f), 0)
            minHeight = kit.dpi(40f)
            kit.label(this, label)
            setOnClickListener { run() }
        })
    }

    private fun toggle(words: String, on: Boolean, changed: (Boolean) -> Unit) {
        heading(words)
        choices("Off", "On", on, changed, words)
    }

    private fun heading(words: String) {
        addView(TextView(context).apply {
            text = words
            textSize = 12f
            setTextColor(kit.p.drawerInk)
            setPadding(kit.dpi(6f), kit.dpi(10f), kit.dpi(6f), kit.dpi(6f))
        })
    }

    private fun choices(first: String, second: String, selectedSecond: Boolean, changed: (Boolean) -> Unit, label: String? = null) {
        val group = LinearLayout(context).apply { orientation = HORIZONTAL }
        val left = Choice(first, !selectedSecond)
        val right = Choice(second, selectedSecond)
        if (label != null) { kit.label(left, "$label: off"); kit.label(right, "$label: on") }
        left.setOnClickListener { left.chosen = true; right.chosen = false; changed(false) }
        right.setOnClickListener { left.chosen = false; right.chosen = true; changed(true) }
        group.addView(left, LayoutParams(0, kit.dpi(40f), 1f))
        group.addView(right, LayoutParams(0, kit.dpi(40f), 1f).apply { marginStart = kit.dpi(4f) })
        addView(group)
    }

    private inner class Choice(private val word: String, on: Boolean) : View(context) {
        var chosen: Boolean = on
            set(value) { field = value; isSelected = value; invalidate() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val cut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

        init {
            isSelected = on
            kit.label(this, word)
        }

        override fun onDraw(canvas: Canvas) {
            paint.style = Paint.Style.FILL
            paint.shader = null
            if (chosen) {
                val layer = canvas.saveLayer(null, null)
                paint.alpha = 255
                paint.shader = SelectAccent.shader(kit, width.toFloat(), height.toFloat())
                canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), kit.dp(20f), kit.dp(20f), paint)
                paint.shader = null
                canvas.saveLayer(null, cut)
                drawWord(canvas, android.graphics.Color.BLACK)
                canvas.restoreToCount(layer)
            } else {
                paint.color = kit.ink(0.1f)
                canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), kit.dp(20f), kit.dp(20f), paint)
                drawWord(canvas, kit.p.drawerInk)
            }
        }

        private fun drawWord(canvas: Canvas, colour: Int) {
            paint.color = colour
            paint.textSize = kit.dp(12f)
            paint.textAlign = Paint.Align.CENTER
            val fm = paint.fontMetrics
            canvas.drawText(word, width / 2f, height / 2f - (fm.ascent + fm.descent) / 2f, paint)
        }
    }
}

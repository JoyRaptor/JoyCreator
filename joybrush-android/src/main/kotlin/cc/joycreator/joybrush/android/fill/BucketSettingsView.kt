package cc.joycreator.joybrush.android.fill

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.CutoutPill

/**
 * GOTO-a: the paint bucket's settings, opened by holding the bucket (house rule: holding a tool opens its settings).
 * Fill with Solid (the old bucket) / Linear / Radial; the gradient's colours (the brush colour first, then up to three
 * more: tap one to change it, hold it to take it away, + to add); and what a tap fills: the shape, or the whole layer.
 * Chosen pills are solid cyan with the word cut out. Every control carries a hover label.
 */
@SuppressLint("ViewConstructor")
class BucketSettingsView(
    private val kit: ChromeKit,
    private val settings: BucketSettings,
    private val brush: Int,
    private val changed: (BucketSettings) -> Unit,
    /** Change colour [index] of [extras][BucketSettings.extras] (the pop-up closes for the colour wheel). */
    private val pickColour: (index: Int, current: Int) -> Unit,
    /** Add a colour after the last (the pop-up closes for the colour wheel). */
    private val addColour: (last: Int) -> Unit,
) : LinearLayout(kit.context) {
    init {
        orientation = VERTICAL
        heading("Fill with")
        choices(listOf("Solid", "Linear", "Radial"), settings.kind.ordinal, listOf(
            "Fill with one colour: tap inside a closed shape",
            "Fill with a straight gradient: drag across where it should run, or tap for top to bottom",
            "Fill with a round gradient: drag from the centre outwards, or tap for centre to edge",
        )) { changed(settings.copy(kind = BucketSettings.Kind.entries[it])) }
        if (settings.gradient) {
            heading("Colours")
            swatches()
            hint("Colour 1 is your brush colour. Where your drag starts gets colour 1; where you lift gets the last.")
        }
        heading("A tap or drag fills")
        choices(listOf("The shape", "Whole layer"), settings.area.ordinal, listOf(
            "Fill the closed shape you tap (or start the drag in)",
            "Fill the whole page of this layer",
        )) { changed(settings.copy(area = BucketSettings.Area.entries[it])) }
        hint("With a paint selection up, the selection is what fills.")
    }

    private fun swatches() {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val size = kit.dpi(40f)
        fun add(v: View) = row.addView(v, LayoutParams(size, size).apply { marginEnd = kit.dpi(6f) })
        add(Swatch(brush, "Colour 1 is the brush colour — change it with the colour button on the strip"))
        settings.extras.forEachIndexed { i, c ->
            add(Swatch(c, "Colour ${i + 2} — tap to change it" + if (settings.extras.size > 1) ", hold to take it away" else "").apply {
                setOnClickListener { pickColour(i, c) }
                if (settings.extras.size > 1) setOnLongClickListener { changed(settings.withoutExtra(i)); true }
            })
        }
        if (settings.extras.size + 1 < BucketSettings.MAX_COLOURS) {
            add(Swatch(null, "Add a colour to the end of the gradient").apply { setOnClickListener { addColour(settings.extras.last()) } })
        }
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = kit.dpi(6f); topMargin = kit.dpi(2f)
        })
    }

    private fun heading(words: String) = addView(TextView(context).apply {
        text = words
        textSize = 12f
        setTextColor(kit.p.drawerInk)
        setPadding(kit.dpi(6f), kit.dpi(10f), kit.dpi(6f), kit.dpi(6f))
    })

    private fun hint(words: String) = addView(TextView(context).apply {
        text = words
        textSize = 11f
        setTextColor(kit.ink(0.6f))
        setPadding(kit.dpi(6f), kit.dpi(6f), kit.dpi(6f), 0)
    })

    private fun choices(words: List<String>, chosen: Int, labels: List<String>, picked: (Int) -> Unit) {
        val group = LinearLayout(context).apply { orientation = HORIZONTAL }
        val pills = words.mapIndexed { i, w -> CutoutPill(kit, w, i == chosen).also { kit.label(it, labels[i]) } }
        pills.forEachIndexed { i, p ->
            p.setOnClickListener {
                if (p.chosen) return@setOnClickListener
                pills.forEach { it.chosen = it === p }
                picked(i)
            }
            group.addView(p, LayoutParams(0, kit.dpi(40f), 1f).apply { if (i > 0) marginStart = kit.dpi(4f) })
        }
        addView(group)
    }

    /** A colour dot, or a "+" ring when [colour] is null. */
    private inner class Swatch(private val colour: Int?, label: String) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init { kit.label(this, label) }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - kit.dp(3f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(1.5f)
            paint.color = kit.ink(0.5f)
            c.drawCircle(cx, cy, r, paint)
            if (colour == null) {
                val a = r * 0.45f
                c.drawLine(cx - a, cy, cx + a, cy, paint)
                c.drawLine(cx, cy - a, cx, cy + a, paint)
            } else {
                paint.style = Paint.Style.FILL
                paint.color = colour or 0xFF000000.toInt()
                c.drawCircle(cx, cy, r - kit.dp(2f), paint)
            }
        }
    }
}

package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cc.joycreator.joybrush.android.library.SuppliesPalettes

/**
 * W1-P036 / CLR-a: the colour sets under the colour wheel, one row each: a small grey heading (the set's name, and the
 * pack it came from) over a line of round chips. Tapping a chip takes that colour. The person's own sets end in a "+"
 * that adds the colour in hand, and a held chip is taken out; the heading opens the set's own choices; "+ New colour
 * set" stands under them all. More than [VISIBLE] sets scroll.
 */
object PaletteRows {
    private const val CHIP_DP = 24
    private const val VISIBLE = 3
    const val NEW_SET = "+ New colour set"

    interface Actions {
        fun pick(colour: Int)
        fun add(set: SuppliesPalettes.Palette)
        fun remove(set: SuppliesPalettes.Palette, index: Int)
        fun choices(set: SuppliesPalettes.Palette)
        fun newSet()
    }

    fun build(context: Context, kit: ChromeKit, palettes: List<SuppliesPalettes.Palette>, widthPx: Int,
              actions: Actions): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d + 0.5f).toInt()
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (p in palettes) {
            val own = p.from == null
            column.addView(TextView(context).apply {
                val title = if (own) p.name else "${p.name} · ${p.from}"
                text = "$title  ⋯"
                textSize = 11f
                setTextColor(kit.ink(0.6f))
                setSingleLine()
                minHeight = dp(28)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(4), dp(2), dp(2))
                kit.label(this, if (own) "$title: rename or delete this set" else "$title: copy this set to your own")
                setOnClickListener { actions.choices(p) }
            })
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            fun chip(view: View) = row.addView(view, LinearLayout.LayoutParams(dp(CHIP_DP), dp(CHIP_DP)).apply { marginEnd = dp(4) })
            p.colours.forEachIndexed { i, c ->
                chip(View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(c); setStroke(dp(1), kit.ink(0.25f))
                    }
                    val hex = "#%06X".format(c and 0xFFFFFF)
                    contentDescription = "Use this colour from ${p.name} ($hex)" + if (own) ". Hold to take it out" else ""
                    // A tooltip would take the hold an own chip needs, so only a pack's chip carries one.
                    if (!own) kit.label(this, "Use this colour from ${p.name} ($hex)")
                    else setOnLongClickListener { actions.remove(p, i); true }
                    setOnClickListener { actions.pick(c) }
                })
            }
            if (own) chip(TextView(context).apply {
                text = "+"
                textSize = 16f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(kit.ink(0.8f))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(1), kit.ink(0.4f)) }
                kit.label(this, "Add the colour in hand to ${p.name}")
                setOnClickListener { actions.add(p) }
            })
            column.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }, LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val fresh = TextView(context).apply {
            text = NEW_SET
            textSize = 13f
            setTextColor(kit.ink(0.8f))
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(36)
            setPadding(dp(2), 0, dp(2), 0)
            kit.label(this, "Make a colour set, starting with the colour in hand")
            setOnClickListener { actions.newSet() }
        }
        val sets: View = if (palettes.size <= VISIBLE) column else ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(column)
            layoutParams = LinearLayout.LayoutParams(widthPx, dp(VISIBLE * (CHIP_DP + 34)))
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(sets)
            addView(fresh, LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }
}

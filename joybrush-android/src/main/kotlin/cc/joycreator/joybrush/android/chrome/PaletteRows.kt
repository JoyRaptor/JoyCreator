package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cc.joycreator.joybrush.android.library.SuppliesPalettes

/**
 * W1-P036: the colour sets under the colour wheel, one row each: a small grey heading (the palette's name, and the
 * pack it came from) over a line of round chips; tapping a chip takes that colour. More than [VISIBLE] sets scroll.
 */
object PaletteRows {
    private const val CHIP_DP = 24
    private const val VISIBLE = 3

    fun build(context: Context, kit: ChromeKit, palettes: List<SuppliesPalettes.Palette>, widthPx: Int,
              pick: (Int) -> Unit): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d + 0.5f).toInt()
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (p in palettes) {
            column.addView(TextView(context).apply {
                text = if (p.from == null) p.name else "${p.name} · ${p.from}"
                textSize = 11f
                setTextColor(kit.ink(0.6f))
                setSingleLine()
                setPadding(dp(2), dp(6), dp(2), dp(2))
            })
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in p.colours) {
                row.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(c); setStroke(dp(1), kit.ink(0.25f))
                    }
                    kit.label(this, "Use this colour from ${p.name} (#%06X)".format(c and 0xFFFFFF))
                    setOnClickListener { pick(c) }
                }, LinearLayout.LayoutParams(dp(CHIP_DP), dp(CHIP_DP)).apply { marginEnd = dp(4) })
            }
            column.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }, LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (palettes.size <= VISIBLE) return column
        return ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(column)
            layoutParams = LinearLayout.LayoutParams(widthPx, dp(VISIBLE * (CHIP_DP + 26)))
        }
    }
}

package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group

/**
 * The group tiles at the top of Joybot's panel in JoyBrush (UI-JBRAND §K "Menu groups"): a small descriptive icon in a
 * 36 dp disc with a word under it, four to a row. The chosen tile inverts: its disc wears the chosen mark (the round
 * dab, or the gradient disc) and its icon takes the mark's ink; the others are grey icons with no fill.
 */
@SuppressLint("ViewConstructor")
class MenuTilesView(private val kit: ChromeKit, chosen: Group, locked: Boolean = false, private val onPick: (Group) -> Unit) : LinearLayout(kit.context) {

    private val tiles = LinkedHashMap<Group, Pair<FrameLayout, ImageView>>()
    var chosen: Group = chosen
        private set

    init {
        orientation = VERTICAL
        for (row in JbMenuGroups.tileRows(locked = locked)) {
            val line = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (g in row) line.addView(tile(g), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            repeat(4 - row.size) { line.addView(android.widget.Space(context), LayoutParams(0, 0, 1f)) }   // the last row keeps its columns
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        paint()
    }

    private fun tile(g: Group): LinearLayout {
        val disc = FrameLayout(context)
        val icon = ImageView(context).apply { setImageDrawable(JbArt.icon(context, g.art, g.glyph)) }
        disc.addView(icon, FrameLayout.LayoutParams(kit.dpi(ICON_DP), kit.dpi(ICON_DP), Gravity.CENTER))
        tiles[g] = disc to icon
        return LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, kit.dpi(4f), 0, kit.dpi(4f))
            minimumHeight = kit.dpi(ChromeKit.TOUCH_DP)
            addView(disc, LayoutParams(kit.dpi(DISC_DP), kit.dpi(DISC_DP)))
            addView(TextView(context).apply {
                text = g.title
                // Bigger text up to 1.6 times: past that "physics" broke in two and "pen" fell off the third line.
                val scale = resources.configuration.fontScale
                textSize = 10.5f * minOf(scale, 1.6f) / scale
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(kit.p.drawerDim)
                kit.words(this)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = kit.dpi(2f) })
            isClickable = true
            isFocusable = true
            kit.label(this, "${g.title}: ${g.about}")
            setOnClickListener { pick(g) }
        }
    }

    fun pick(g: Group) {
        chosen = g
        paint()
        onPick(g)
    }

    private fun paint() {
        var nth = 0
        for ((g, pair) in tiles) {
            val (disc, icon) = pair
            val on = g == chosen
            val mark = if (on) ChosenMark(context, round = true, variant = nth) else null
            nth++
            disc.background = mark
            icon.drawable.mutate().setTint(mark?.ink() ?: kit.p.drawerDim)
            disc.isSelected = on
            (disc.parent as? android.view.View)?.isSelected = on
            icon.invalidate()
        }
    }

    companion object {
        const val DISC_DP = 36f
        const val ICON_DP = 22f
    }
}

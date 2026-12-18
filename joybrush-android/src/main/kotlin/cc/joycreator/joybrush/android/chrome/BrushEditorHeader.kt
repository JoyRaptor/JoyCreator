package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.core.chrome.BrushKnobGroups.Group
import com.fadcam.ui.faditor.Studio

/**
 * BRUSH-UI section K.1 (owner's pick, 11-14): the brush editor's top bar is Studio's tabs drawer header. The brush's name
 * on the left, a scrolling row of round group buttons (an icon; the open one fills cyan and shows its name), then Done
 * and ✕ (cancel) at the far right. Sizes and colours are Studio's own (`ObjectDrawer` header: 12sp bold title capped at
 * 120dp, 32dp pills inset 4dp with 7dp corners, the drawer control fill, the "on" fill at 70% of the accent, ✕ 13sp in
 * the dim ink on a 40dp target). ObjectDrawer lives in the app module, which JoyBrush cannot reach, so the look is
 * rebuilt here from the shared Studio tokens rather than drawn anew.
 */
@SuppressLint("ViewConstructor")
class BrushEditorHeader(
    private val kit: ChromeKit,
    title: String,
    private val groups: List<Group>,
    private val onGroup: (Group) -> Unit,
    onDone: () -> Unit,
) : LinearLayout(kit.context) {
    private val pills = LinkedHashMap<Group, LinearLayout>()
    /** The section shown now. Pressure is part of Shape now (§L 7: shape and pressure are one section), so it lights Shape. */
    var active: Group? = null
        set(value) {
            val shown = if (value == Group.PRESSURE && Group.SHAPE in groups) Group.SHAPE else value
            if (field != shown) { field = shown; paint() }
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = kit.dpi(38f)
        // ICON-a (12-18): the brush-settings art (crossed brush and wrench) before the name, in the header's dim ink.
        addView(ImageView(context).apply {
            tag = SETTINGS_ART_TAG
            setImageResource(com.fadcam.studiokit.R.drawable.ic_brush_settings)
            setColorFilter(Studio.DRAWER_DIM)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(kit.dpi(16f), kit.dpi(16f)).apply { leftMargin = kit.dpi(6f) })
        addView(TextView(context).apply {
            text = title
            textSize = 12f
            // UI-JBRAND: a plain title in the house display face (Archivo), no title tab.
            typeface = JbType.display(context)
            setTextColor(Studio.DRAWER_INK)
            setSingleLine(true); ellipsize = TextUtils.TruncateAt.END
            maxWidth = kit.dpi(120f)
            setPadding(kit.dpi(6f), 0, 0, 0)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(kit.dpi(8f), 0, kit.dpi(4f), 0)
        }
        // §L 7 (owner, 11-27): no separate Pressure link; its settings sit with Shape.
        for (g in groups.filter { it != Group.PRESSURE || Group.SHAPE !in groups }) {
            val pill = LinearLayout(context).apply {
                orientation = HORIZONTAL; gravity = Gravity.CENTER
                minimumWidth = kit.dpi(32f)
                addView(ImageView(context).apply { setImageDrawable(iconOf(g).drawable(Studio.DRAWER_DIM)) },
                    LayoutParams(kit.dpi(14f), kit.dpi(14f)))
                addView(TextView(context).apply {
                    text = g.label; textSize = 11f; setSingleLine(true)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                kit.label(this, "Go to ${g.label} settings")
                setOnClickListener { active = g; onGroup(g) }
            }
            row.addView(pill, LayoutParams(LayoutParams.WRAP_CONTENT, kit.dpi(32f)).apply { if (pills.isNotEmpty()) leftMargin = kit.dpi(3f) })
            pills[g] = pill
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(kit.dpi(14f))
            addView(row)
        }, LayoutParams(0, kit.dpi(32f), 1f))
        // §L 8 (owner, 11-27): one close button, never Done and ✕ both. UI-JBRAND X/Cancel/Done rule (owner, 12-04): a
        // live panel closes with a ✓, never an ✕, because nothing is thrown away (Undo still takes changes back).
        addView(textButton("✓", "Done. Your changes are already on the brush; Undo takes them back", 15f) { onDone() }.apply {
            setTextColor(kit.p.roomEnd)
        })
        active = groups.firstOrNull()
        paint()
    }

    private fun paint() {
        var nth = 0
        for ((g, pill) in pills) {
            val on = g == active
            // UI-JBRAND "Chosen": the swash (or the gradient pill) behind the open group, its ink by the contrast guard.
            val mark = if (on) ChosenMark(context, round = false, variant = nth) else null
            nth++
            val ink = mark?.ink() ?: Studio.DRAWER_DIM
            val icon = pill.getChildAt(0) as ImageView
            val label = pill.getChildAt(1) as TextView
            icon.setImageDrawable(iconOf(g).drawable(ink))
            label.visibility = if (on) VISIBLE else GONE
            label.setTextColor(ink)
            label.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            (label.layoutParams as LayoutParams).leftMargin = if (on) kit.dpi(5f) else 0
            val side = kit.dpi(if (on) 11f else 9f)
            // The swash's tail is its right-hand end: the words end where its body does, not out on the taper.
            val after = if (on && kit.look.swash) {
                val content = kit.dp(14f) + kit.dp(5f) + label.paint.measureText(label.text.toString())
                Math.round(ChosenMark.roomAfter(side.toFloat(), content, side.toFloat()))
            } else side
            pill.background = InsetDrawable(mark ?: GradientDrawable().apply {
                setColor(Studio.alpha(Studio.DRAWER_INK, 0x1A))
                cornerRadius = kit.dp(7f)
            }, 0, kit.dpi(4f), 0, kit.dpi(4f))
            // After the background: setting a background replaces the padding with the drawable's own (the inset's
            // 0 / 4 dp), which is how the pills lost their side room before (emulator, 12-05).
            pill.setPadding(side, 0, after, 0)
            pill.isSelected = on
        }
    }

    private fun textButton(word: String, label: String, sp: Float = 12f, action: () -> Unit) = TextView(context).apply {
        text = word; textSize = sp; gravity = Gravity.CENTER
        setTextColor(Studio.DRAWER_DIM)
        minWidth = kit.dpi(40f); minHeight = kit.dpi(38f)
        setPadding(kit.dpi(6f), 0, kit.dpi(6f), 0)
        kit.label(this, label)
        setOnClickListener { action() }
    }

    companion object {
        fun iconOf(g: Group): JbIcon = when (g) {
            Group.SHAPE -> JbIcon.GROUP_SHAPE
            Group.INK -> JbIcon.GROUP_INK
            Group.PRESSURE -> JbIcon.GROUP_PRESSURE
            Group.SCATTER -> JbIcon.GROUP_SCATTER
            Group.COLOUR -> JbIcon.GROUP_COLOUR
            Group.WATER -> JbIcon.GROUP_WATER
            Group.ENDS -> JbIcon.GROUP_ENDS
            Group.PAPER -> JbIcon.GROUP_PAPER
            Group.FEEL -> JbIcon.GROUP_FEEL
        }
    }
}

/** ICON-a: the header's brush-settings picture (a tag so tests can find it). */
internal const val SETTINGS_ART_TAG = "brush-settings-art"

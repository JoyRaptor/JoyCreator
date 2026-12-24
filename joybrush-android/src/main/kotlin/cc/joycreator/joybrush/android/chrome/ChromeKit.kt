package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import cc.joycreator.joybrush.android.JbColors
import cc.joycreator.joybrush.android.Palette
import com.fadcam.ui.faditor.tools.DrawerFill

/**
 * The look every piece of Joy Brush's chrome shares (JB-2.01, visual language §1–2): the see-through fill the Studio's
 * drawers use (one slider for the whole app), drawer ink, the cyan ring that means "this one", and one label that is the
 * hover label, the TalkBack name and the long-press tooltip at once. No colour is written here: they all come from
 * `jb_tokens.xml` through [JbColors].
 */
class ChromeKit(val context: Context) {

    val p: Palette = JbColors.palette(context)
    private val density = context.resources.displayMetrics.density

    fun dp(v: Float): Float = v * density
    fun dpi(v: Float): Int = Math.round(v * density)

    /** The drawer ink at a strength: a control's idle fill (10%), a ring (12%), a pressed wash (20%). */
    fun ink(alpha: Float): Int = ColorUtils.setAlphaComponent(p.drawerInk, Math.round(alpha * 255))

    /** The Look sheet's settings (UI-JBRAND), read live. */
    val look: JbLook = JbLook.of(context)

    /**
     * A panel (UI-JBRAND §K "Panels"): the shared see-through drawer fill, following the Studio's see-through slider
     * live, with the pop-up kit's graffiti over it and a soft shadow outside it ([GlassPanel]). No edge line.
     */
    fun surface(view: View, radius: FloatArray) {
        view.background = GlassPanel(context, radius, look)
        DrawerFill.follow(view)
    }

    fun surface(view: View, radiusDp: Float) = surface(view, FloatArray(8) { dp(radiusDp) })

    /**
     * The fill of the small, always-there controls — the strip and the top bar's chips. Near-solid panel, as the approved
     * mockup drew it: at the drawer's 50% these read as flat grey over white paper and look switched off. They cover a
     * sliver, not the picture, so the owner's see-through rule (for drawers and panels) is not what applies here.
     */
    fun chrome(): Int = ColorUtils.setAlphaComponent(p.panel, CHROME_ALPHA)

    /**
     * The tool strip's and the layer column's backing (UI-JBRAND §K "Tool strip + layer column"), by the Look sheet's
     * "Strip + layers backing": **Very dark** (default; the panel glass at its darkest see-through, so the drawing still
     * shows faintly), **Glass** (a panel), **Invisible** (no backing; the strip's icons wear a shadow so they read on
     * any drawing) or **Pure black**. No hairline (owner, 12-04: no keyline anywhere). It follows the setting live.
     */
    fun chromeSurface(view: View, radius: FloatArray) {
        fun apply() {
            when (look.stripBacking) {
                "glass" -> surface(view, radius)
                "invisible" -> view.background = null
                "black" -> view.background = GradientDrawable().apply { cornerRadii = radius; setColor(p.ground) }
                else -> view.background = GradientDrawable().apply { cornerRadii = radius; setColor(stripDark()) }
            }
            view.invalidate()
        }
        apply()
        // Held on the view: shared preferences keep listeners weakly.
        view.setTag(cc.joycreator.joybrush.android.R.id.jb_tag_look, look.listen { if (it == JbLook.Setting.STRIP_BACKING) view.post { apply() } })
    }

    /** True when the strip and column have no backing (Look: Invisible): their icons draw with a shadow instead. */
    val stripInvisible: Boolean get() = look.stripBacking == "invisible"

    /** "Very dark": the drawer surface at the see-through slider's most solid end (20 % see-through). */
    fun stripDark(): Int = ColorUtils.setAlphaComponent(p.surface, Math.round(255 * (100 - DrawerFill.SEE_THROUGH_MIN) / 100f))

    /**
     * A panel's words in the house type (UI-JBRAND §K "Type"): Plex Sans for words, Archivo for a panel's title, and
     * group headings in mono caps or over a brush underline ([JbType.heading], a Look setting).
     */
    fun words(v: android.widget.TextView) { v.typeface = JbType.body(context) }

    /** Big words on a small screen: a row of two things has room for one. */
    val tight: Boolean get() = context.resources.configuration.run { fontScale > 1.3f && screenWidthDp < 380 }

    /** Words that keep to one line [widthDp] wide: the biggest text steps down only as far as it must. */
    fun oneLine(v: android.widget.TextView, widthDp: Float): android.widget.TextView = v.apply {
        maxLines = 1
        val room = dp(widthDp) - compoundPaddingLeft - compoundPaddingRight
        val wide = paint.measureText(text.toString())
        if (wide > room) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, kotlin.math.floor(textSize * room / wide))
    }

    fun title(v: android.widget.TextView) { v.typeface = JbType.display(context) }

    /** Every tappable thing is labelled (visual language §2): hover label = TalkBack name = tooltip. */
    fun label(v: View, text: String) {
        v.contentDescription = text
        ViewCompat.setTooltipText(v, text)
    }

    /**
     * The ✓ that closes a LIVE panel (UI-JBRAND X/Cancel/Done): its changes are already made, so there is no Cancel and never an
     * ✕; Undo still takes them back. Top right of the panel, room colour, a full touch target. [label] says what closes.
     */
    fun doneTick(label: String, onDone: () -> Unit): android.widget.TextView = android.widget.TextView(context).apply {
        text = "✓"; textSize = 16f
        gravity = android.view.Gravity.CENTER
        setTextColor(p.roomEnd)
        minHeight = dpi(TOUCH_DP); minWidth = dpi(TOUCH_DP)
        setPadding(dpi(12f), 0, dpi(12f), 0)
        label(this, label)
        setOnClickListener { onDone() }
    }

    /** The selected ring (a state colour is always a ring, never a fill): 1.5 dp of cyan around [r]. */
    fun drawSelected(c: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        paint.style = Paint.Style.FILL
        paint.color = ink(0.12f)
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = p.stateSelected
        c.drawCircle(cx, cy, r, paint)
    }

    companion object {
        /** The smallest touch target in the chrome, dp. */
        const val TOUCH_DP = 40f

        /** 90% (0.9 × 255), the mockup's `--chrome`. */
        const val CHROME_ALPHA = 230
    }
}

package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.content.SharedPreferences

/**
 * The Look sheet's settings (UI-JBRAND §K "Look settings"): the calls the owner wants to live with on the phone before
 * deciding. Each is one row, changes live with no restart, and the first choice of each is the default. Old behaviour
 * stays one tap away (house rule): the strip's old near-solid panel is not lost, it is "Pure black"'s near neighbour,
 * and the gradient pill stays the swash's fallback.
 *
 * Views read the current value when they draw and listen through [listen], so a change in the Look sheet repaints
 * whatever is on screen.
 */
class JbLook private constructor(private val prefs: SharedPreferences) {

    /** One setting: its key, the label the Look sheet shows, and its choices (default first). */
    enum class Setting(val key: String, val title: String, val choices: List<Choice>) {
        HEADINGS("headings", "Headings", listOf(
            Choice("mono", "Mono caps"), Choice("underline", "Words on a brush underline"))),
        CHOSEN_STYLE("chosen_style", "Chosen style", listOf(
            Choice("swash", "Brush swash"), Choice("pill", "Gradient pill"))),
        CHOSEN_COLOUR("chosen_colour", "Chosen colour", listOf(
            Choice("gradient", "JoyBrush gradient"), Choice("mine", "Your brush colour everywhere (trial)"))),
        SIZE_BUTTON("size_button", "Size button", listOf(
            Choice("number", "Number"), Choice("wedge", "Wedge"))),
        STRIP_BACKING("strip_backing", "Strip + layers backing", listOf(
            Choice("dark", "Very dark"), Choice("glass", "Glass"), Choice("invisible", "Invisible"), Choice("black", "Pure black"))),
        EDGE("edge", "Edge", listOf(
            Choice("none", "None"), Choice("light", "Light-catch, super subtle (trial)"))),
        /** BRUSH-UI item 2 (owner 11-14): the outline under a hovering pen is one of these two, never something between. */
        HOVER_OUTLINE("hover_outline", "Pen hover outline", listOf(
            Choice("largest", "Largest mark"), Choice("smallest", "Smallest mark")));

        val default: Choice get() = choices.first()
    }

    data class Choice(val id: String, val label: String)

    fun get(s: Setting): Choice {
        val id = prefs.getString(s.key, null)
        return s.choices.firstOrNull { it.id == id } ?: s.default
    }

    fun set(s: Setting, id: String) {
        require(s.choices.any { it.id == id }) { "${s.key} has no choice $id" }
        prefs.edit().putString(s.key, id).apply()
    }

    /** The next choice round the list (the Look sheet's tap-to-change row). */
    fun next(s: Setting): Choice {
        val i = s.choices.indexOf(get(s))
        val n = s.choices[(i + 1) % s.choices.size]
        set(s, n.id)
        return n
    }

    fun `is`(s: Setting, id: String): Boolean = get(s).id == id

    val swash: Boolean get() = `is`(Setting.CHOSEN_STYLE, "swash")
    val monoHeadings: Boolean get() = `is`(Setting.HEADINGS, "mono")
    val numberSize: Boolean get() = `is`(Setting.SIZE_BUTTON, "number")
    val colourEverywhere: Boolean get() = `is`(Setting.CHOSEN_COLOUR, "mine")
    val stripBacking: String get() = get(Setting.STRIP_BACKING).id
    val lightCatch: Boolean get() = `is`(Setting.EDGE, "light")
    val largestHoverOutline: Boolean get() = `is`(Setting.HOVER_OUTLINE, "largest")

    /**
     * Calls [onChange] whenever any Look setting changes. The listener is returned so the caller can hold it: shared
     * preferences keep listeners weakly, so an unheld one stops being called.
     */
    fun listen(onChange: (Setting) -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            Setting.values().firstOrNull { it.key == key }?.let(onChange)
        }
        prefs.registerOnSharedPreferenceChangeListener(l)
        return l
    }

    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        const val PREFS = "jb_look"

        @JvmStatic
        fun of(context: Context): JbLook = JbLook(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
    }
}

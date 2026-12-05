package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Typeface
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * The house type in JoyBrush (UI-JBRAND §K "Type"): Archivo for titles, IBM Plex Sans for words, Plex Mono for
 * headings and numbers, the same three faces as the rest of the app (studiokit's `joy_display` / `joy_body` /
 * `joy_mono`). A face that fails to load falls back to the system's, never a crash.
 */
object JbType {

    private var display: Typeface? = null
    private var body: Typeface? = null
    private var mono: Typeface? = null

    private fun load(c: Context, id: Int, fallback: Typeface): Typeface =
        try { ResourcesCompat.getFont(c, id) ?: fallback } catch (e: RuntimeException) { fallback }

    fun display(c: Context): Typeface = display ?: load(c, com.fadcam.studiokit.R.font.joy_display, Typeface.DEFAULT_BOLD).also { display = it }
    fun body(c: Context): Typeface = body ?: load(c, com.fadcam.studiokit.R.font.joy_body, Typeface.DEFAULT).also { body = it }
    fun mono(c: Context): Typeface = mono ?: load(c, com.fadcam.studiokit.R.font.joy_mono, Typeface.MONOSPACE).also { mono = it }

    /** A group heading: mono caps with wide tracking (default), or plain words over a brush underline (Look setting). */
    fun heading(v: TextView, title: String, look: JbLook) {
        if (look.monoHeadings) {
            v.typeface = mono(v.context)
            v.text = title.uppercase()
            v.letterSpacing = 0.14f
        } else {
            v.typeface = Typeface.create(body(v.context), Typeface.BOLD)
            v.text = title
            v.letterSpacing = 0f
            v.background = BrushUnderline(v.context)
        }
    }
}

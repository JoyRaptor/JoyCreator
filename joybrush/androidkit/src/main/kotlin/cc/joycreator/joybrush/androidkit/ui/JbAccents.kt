package cc.joycreator.joybrush.androidkit.ui

import android.content.Context
import android.graphics.Color

/**
 * The app's accent colours for the paint library's own views (STY-b, 2026-12-22; owner rule 11-22: on the phone cyan and
 * magenta come from the shared palette, never a room's own hex). The palette lives in the app's resources (`s_armed`,
 * `s_live` in studio_tokens.xml), which this library module cannot name at compile time, so they are read by name from the
 * app it runs in, once. A host without the palette (a unit test) gets the plain system colours.
 */
object JbAccents {
    private var armed: Int? = null
    private var live: Int? = null

    /** Selected, or armed: the palette's cyan. */
    fun armed(context: Context): Int = armed ?: read(context, "s_armed", Color.CYAN).also { armed = it }

    /** Recording, playing, the playhead: the palette's magenta. */
    fun live(context: Context): Int = live ?: read(context, "s_live", Color.MAGENTA).also { live = it }

    /** [colour] with its alpha replaced by [alpha] (0..255). */
    fun withAlpha(colour: Int, alpha: Int): Int = (colour and 0x00FFFFFF) or (alpha shl 24)

    private fun read(context: Context, name: String, fallback: Int): Int {
        val res = context.resources
        @Suppress("DiscouragedApi")
        val id = res.getIdentifier(name, "color", context.packageName)
        return if (id == 0) fallback else res.getColor(id, context.theme)
    }
}

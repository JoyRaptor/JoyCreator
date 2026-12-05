package cc.joycreator.joybrush.android

import android.content.SharedPreferences
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_WATERCOLOUR
import cc.joycreator.joybrush.core.brush.UnibrushModes

/** Tool preference, not drawing content. Existing drawings and frozen brush definitions stay portable. */
internal class BrushLinePreferences(private val prefs: SharedPreferences) {
    fun enabled(brush: BrushPreset?): Boolean {
        if (!canSwitch(brush)) return false
        val key = PREFIX + requireNotNull(brush).id
        if (prefs.contains(key)) return prefs.getBoolean(key, false)
        return brush.engine == ENGINE_WATERCOLOUR || brush.id in LINE_IDS || isUnibrush(brush)
    }

    fun set(brush: BrushPreset?, enabled: Boolean) {
        if (!canSwitch(brush)) return
        prefs.edit().putBoolean(PREFIX + requireNotNull(brush).id, enabled).apply()
    }

    companion object {
        private const val PREFIX = "joybrush.brushMakesLines."

        /**
         * Owner, 12-04: every Unibrush brush (the built-in modes and his own copies) starts as editable lines. They are all
         * stamp brushes the line engine redraws from the stroke's record (seed, pen samples, tip pictures kept), so the
         * default changes nothing about the mark; it only keeps it editable. His switch, once touched, wins.
         */
        private fun isUnibrush(brush: BrushPreset): Boolean =
            brush.extensions[UnibrushModes.FAMILY_KEY] in setOf(UnibrushModes.BUILTIN_FAMILY, "user")
        // K25: pixel-reading/stateful engines cannot become vector lines, even with a stale saved ON flag. And the switch
        // is only offered where the canvas will keep the line (11-27, Concepts parity): before, the Fill pen and Wire
        // defaulted to "lines" and were refused at every pen-down. Only the BRUSH's own reasons count here; a tiled board
        // or a layer of realistic paint is a reason of the moment, and the canvas still says so when it happens.
        fun canSwitch(brush: BrushPreset?): Boolean = brush != null && brush.engine !in PIXELS_ALWAYS &&
            cc.joycreator.joybrush.androidkit.lines.LineAdmission.lineRefusal(brush, erase = false, smoothing = 0.5f,
                zoom = 1f, tiledBoard = false, holdsRealisticPaint = false) == null

        private val PIXELS_ALWAYS = setOf("media", "smudge", "push", "wet", "blur", "clone", "paste")
        private val LINE_IDS = setOf(
            "joybrush.ink", // The shipped Ink brush, not a name/substring guess for imported painting brushes.
            "joybrush.lines.brush_pen", "joybrush.lines.chisel_marker", "joybrush.lines.dash_pen",
            "joybrush.lines.fill_pen", "joybrush.lines.fineliner", "joybrush.lines.pen",
            "joybrush.lines.shading_pencil", "joybrush.lines.sketch_pencil", "joybrush.lines.watercolour",
            "joybrush.lines.wire",
        )
    }
}

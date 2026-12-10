package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.brush.BrushPreset

/**
 * The knife's two ways of pressing (the "Pressure" step in a knife's settings): laying more paint, or digging in and
 * scraping. [nextPosition] is the slider position that flips it, for a pen button to apply through the brush's tuning.
 */
object KnifeFlip {
    const val KEY = "media.paste.press"

    /** The slider position to set to flip [tuned] to its other mode, or null when this brush is not a knife with that choice. */
    fun nextPosition(tuned: BrushPreset): Float? {
        val knob = BrushKnobs.forBrush(tuned).firstOrNull { it.key == KEY } ?: return null
        return if (knob.get(tuned) < 0.5f) 1f else 0f
    }

    /** What the brush now does, in the artist's words, for the one-line note after a flip. */
    fun say(tuned: BrushPreset): String? {
        val knob = BrushKnobs.forBrush(tuned).firstOrNull { it.key == KEY } ?: return null
        return if (knob.get(tuned) < 0.5f) "Knife: laying paint" else "Knife: scraping"
    }
}

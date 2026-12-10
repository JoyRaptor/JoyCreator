package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET

/**
 * W1-P034/P035: two per-brush choices the paint engine offers that are NOT in the brush file (writing them there would
 * change every saved brush), so they live with the brush's slider positions in JoyBrush's own tuning, under keys no
 * brush knob uses (BrushTuning.apply ignores them; Reset forgets them, back to the default):
 *
 * - **Keeps its water** (watercolour, off by default): the next stroke starts with what the last one left; the jar
 *   (a tap on the water gauge) fills it again.
 * - **Picks up colour underneath** (oil, on by default): the paint drags a little of the colour it crosses.
 */
object MediaChoices {
    const val KEEPS_WATER = "app.keepsWater"
    const val OIL_PICKS_UP = "app.oilPicksUp"

    /** One tick box: its tuning [key], words, hover label and value when never touched. */
    class Choice(val key: String, val label: String, val hint: String, val default: Boolean)

    private val keepsWater = Choice(KEEPS_WATER, "Keeps its water",
        "Off: every stroke starts with a full brush. On: the next stroke starts with the water the last one left, so the " +
            "brush dries out over a few strokes; tap the water drop to fill it from the jar", false)
    private val oilPicksUp = Choice(OIL_PICKS_UP, "Picks up colour underneath",
        "On: the paint drags a little of the colour it crosses, like a real loaded brush. Off: it lays only its own colour", true)

    /** The tick boxes this brush offers (none for brushes that are not watercolour or oil). */
    fun forBrush(p: BrushPreset?): List<Choice> {
        val m = p?.takeIf { it.engine == ENGINE_MEDIA }?.media ?: return emptyList()
        return when (m.medium) {
            MEDIUM_WET -> listOf(keepsWater)
            MEDIUM_PASTE -> listOf(oilPicksUp)
            else -> emptyList()
        }
    }

    /** The choice's value in a brush's saved positions. */
    fun isOn(positions: Map<String, Float>?, c: Choice): Boolean = positions?.get(c.key)?.let { it >= 0.5f } ?: c.default

    /** What the engine is told for the brush in hand: keeps-water only for a watercolour that ticked it; oil's pick-up. */
    fun keepsWater(p: BrushPreset?, positions: Map<String, Float>?): Boolean =
        forBrush(p).any { it.key == KEEPS_WATER && isOn(positions, it) }

    fun oilPicksUp(p: BrushPreset?, positions: Map<String, Float>?): Boolean =
        forBrush(p).firstOrNull { it.key == OIL_PICKS_UP }?.let { isOn(positions, it) } ?: true
}

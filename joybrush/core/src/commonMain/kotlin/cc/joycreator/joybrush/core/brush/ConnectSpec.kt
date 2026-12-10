package cc.joycreator.joybrush.core.brush

import kotlinx.serialization.Serializable

/**
 * Connected lines (brush version 19), the Harmony / Krita "sketching chrome" and "elemental webs"
 * idea: as the pen moves, thin faint lines are drawn from where it is now to nearby EARLIER points of
 * the same stroke, so crossing back over a stroke builds up webby shading.
 *
 * Opt-in: a brush without a `connect` section places its dabs exactly as before. Only a stamp brush
 * with no whole-stroke `line` shaping draws links (see [BrushDabber.placer]); [BrushValidate] says so.
 * Every link choice comes from the stroke's seed through its own random stream, never the dabber's,
 * so a line replays the same and no other brush setting changes.
 *
 * @property reach How far a link may reach, in multiples of the dab's diameter at the point it starts.
 * @property width A link dab's radius as a fraction of the main dab's radius (never under 0.5 px).
 * @property flow A link's strength: the main dab's flow times this, fading to nothing at full reach
 *   (times 1 - distance/reach).
 * @property density The chance, 0..1, that any one nearby earlier point gets a link.
 * @property inset How much of each end of a link is left off, 0..0.45 of its length. Harmony's chrome
 *   draws only the middle part, so the links float between the strokes instead of touching them.
 * @property maxLinks The most links drawn from one point.
 * @property everyPx Only points at least this far apart along the stroke (px) start links and are
 *   remembered as earlier points, so the cost does not depend on the brush's spacing.
 */
@Serializable data class ConnectSpec(
    val reach: Float = 4f,
    val width: Float = 0.25f,
    val flow: Float = 0.25f,
    val density: Float = 0.5f,
    val inset: Float = 0f,
    val maxLinks: Int = 8,
    val everyPx: Float = 3f,
) {
    /** Every range problem, in the file's own words. Empty = it draws. */
    fun problems(): List<String> {
        val out = ArrayList<String>()
        if (!(reach > 0f && reach <= MAX_REACH)) out += "connect.reach $reach must be above 0 and at most $MAX_REACH"
        if (!(width > 0f && width <= 1f)) out += "connect.width $width must be above 0 and at most 1"
        if (!(flow in 0f..1f)) out += "connect.flow $flow is outside 0..1"
        if (!(density in 0f..1f)) out += "connect.density $density is outside 0..1"
        if (!(inset in 0f..MAX_INSET)) out += "connect.inset $inset is outside 0..$MAX_INSET"
        if (maxLinks !in 1..MAX_LINKS) out += "connect.maxLinks $maxLinks is outside 1..$MAX_LINKS"
        if (!(everyPx in MIN_EVERY_PX..MAX_EVERY_PX)) out += "connect.everyPx $everyPx is outside $MIN_EVERY_PX..$MAX_EVERY_PX"
        return out
    }

    companion object {
        const val MAX_REACH = 64f
        const val MAX_INSET = 0.45f
        const val MAX_LINKS = 32
        const val MIN_EVERY_PX = 0.5f
        const val MAX_EVERY_PX = 64f
    }
}

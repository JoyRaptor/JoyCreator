package cc.joycreator.joybrush.core.chrome

/**
 * How far an animation board's frame strip scrolls. Everything right of [FADE] of the board's width is faded away, so
 * the end of the strip has to come left of that: the old limit (cells minus the board's width) stopped with the + still
 * off the end, and on a small phone a seventh frame could not be added (12-23, emulator).
 */
object FrameStripScroll {
    /** Where the strip's fade starts, as a share of the board's width. */
    const val FADE = 0.82f
    private const val LEAD = 8f
    private const val CELL = 44f
    private const val ADD = 26f

    /** The furthest scroll, screen px: the + just clear of the fade. [ticks] is every frame's hold added up. */
    fun max(ticks: Long, width: Float, density: Float): Float =
        ((LEAD + ticks * CELL + ADD + LEAD) * density - width * FADE).coerceAtLeast(0f)

    /**
     * [scroll], moved as little as shows frame [current] (from 0) of [holds]; the last frame brings the + with it.
     */
    fun follow(scroll: Float, holds: List<Int>, current: Int, width: Float, density: Float): Float {
        val ticks = holds.sumOf { it.toLong() }
        val at = current.coerceIn(0, (holds.size - 1).coerceAtLeast(0))
        val left = (LEAD + holds.take(at).sumOf { it.toLong() } * CELL) * density
        val right = if (at >= holds.size - 1) (LEAD + ticks * CELL + ADD) * density
            else left + (holds[at] * CELL) * density
        val shown = scroll.coerceAtMost(left - LEAD * density).coerceAtLeast(right - width * FADE)
        return shown.coerceIn(0f, max(ticks, width, density))
    }
}

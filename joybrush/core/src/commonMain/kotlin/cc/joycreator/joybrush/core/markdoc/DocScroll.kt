package cc.joycreator.joybrush.core.markdoc

import kotlin.math.abs
import kotlin.math.sign

/**
 * DOC-1 A0: scrolling a laid-out document in a window [viewportPx] tall. Every host (the Capture prompter, the
 * JoyBrush board, Studio's keyed scroll) moves by these, so "next heading" or "two lines down" means the same thing.
 * A scroll value is the document y at the window's top.
 */
/** One heading in the outline: [scroll] in px lands it at the top; [progress] is the same place as 0..1. */
data class OutlineEntry(val title: String, val level: Int, val scroll: Float, val progress: Float)

class DocScroll(private val lay: DocLayout, val viewportPx: Float) {
    val maxScroll: Float get() = maxOf(0f, lay.height - viewportPx)

    fun clamp(y: Float): Float = y.coerceIn(0f, maxScroll)

    /** 0 at the top, 1 at the bottom (0 when it all fits). */
    fun progress(y: Float): Float = if (maxScroll <= 0f) 0f else clamp(y) / maxScroll

    fun atProgress(p: Float): Float = maxScroll * p.coerceIn(0f, 1f)

    /** The index of the line at document y (the last line above it in a gap), or -1 when empty. */
    fun lineAt(y: Float): Int {
        val ls = lay.lines
        if (ls.isEmpty()) return -1
        var lo = 0; var hi = ls.size - 1
        while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (ls[mid].y <= y + 0.01f) lo = mid else hi = mid - 1 }
        return lo
    }

    /** [n] lines down (or up when negative) from the line at the window's top; lands on that line's top. */
    fun byLines(y: Float, n: Int): Float {
        val i = lineAt(y)
        if (i < 0) return 0f
        val target = (i + n).coerceIn(0, lay.lines.size - 1)
        return clamp(lay.lines[target].y)
    }

    /**
     * The next heading below the line at the window's top, landing it at the top; the end when there is none. (At
     * the very top the first line sits a margin below 0: a heading there is the one already being read.)
     */
    fun nextHeading(y: Float): Float {
        val i = lineAt(y)
        val from = if (i >= 0) maxOf(y, lay.lines[i].y) else y
        return land(lay.headings.firstOrNull { it.y > from + 1f }?.y ?: maxScroll)
    }

    /** The heading above the window's top; the start when there is none. */
    fun prevHeading(y: Float): Float = land(lay.headings.lastOrNull { it.y < y - 1f }?.y ?: 0f)

    /** A target on the document's first line means the very top (its margin shows, as when it opened). */
    /**
     * Studio's Outline tab: every heading with its level and the scroll that lands it at the window's top, plus the
     * same place as 0..1 (the keyframe value). Headings past the end share the end.
     */
    fun outline(): List<OutlineEntry> = lay.headings.map { h ->
        val s = land(h.y)
        OutlineEntry(h.text, h.level, s, progress(s))
    }

    private fun land(y: Float): Float = if (lay.lines.isNotEmpty() && y <= lay.lines[0].y + 0.5f) 0f else clamp(y)

    companion object {
        /**
         * B2's speed scrubber: [offset] from the strip's centre (px, down positive) over [halfRange] gives a speed in
         * px a second: a still zone in the middle, the sign is the direction, and it grows with the square of the
         * distance so small moves are fine control.
         */
        @kotlin.jvm.JvmStatic
        fun speedFromScrubber(offset: Float, halfRange: Float, maxPxPerSec: Float, deadZone: Float = 0.08f): Float {
            if (halfRange <= 0f) return 0f
            val t = (offset / halfRange).coerceIn(-1f, 1f)
            val a = abs(t)
            if (a <= deadZone) return 0f
            val k = (a - deadZone) / (1f - deadZone)
            return sign(t) * k * k * maxPxPerSec
        }
    }
}

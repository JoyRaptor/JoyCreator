package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The pure half of [MediaAtlasLedgerProbe] (L2), host-tested (MediaAtlasLedgerPlanTest): the strokes it paints, how many
 * tiles they cover, and its verdict. Queue 93 (12-11): watercolour came back with the same pixels but nothing parked or
 * evicted, so the verdict now names every reason a run proves nothing instead of a bare pass=false.
 */
internal object MediaAtlasLedgerPlan {

    /**
     * Stroke [i]: a long wavy line across many tiles, negative coordinates included, so a small atlas must evict while it
     * paints and its water has neighbours on every side. Pressure and time vary along it.
     *
     * [wet]: [WET_SCALE] times as long at the same sample spacing. The single stroke covers 25 tiles within the wet reach,
     * barely past the squeezed atlas's 23 slots; this one is well past them, so its water must park and its tiles leave
     * while it runs. Not longer: the water spreads to nearly twice the stroke's own tiles, and in a step in blocks each can
     * need two places in the park (its current and its next half). At twice the length that was 83 tiles, more park than the
     * phone's memory holds beside the atlas, and running tiles left through their half-float stores (Note 9, 12-22), which
     * no comparison can match. Oil keeps the single stroke (queue 93's proof).
     */
    fun path(i: Int, wet: Boolean = false): List<MediaSample> {
        val scale = if (wet) WET_SCALE else 1.0
        val n = (360 * scale).roundToInt()
        val x0 = -700.0 + 90 * i; val y0 = -500.0 + 140 * i
        return List(n) { k ->
            val t = k / (n - 1.0)
            MediaSample(x0 + 2100.0 * scale * t, y0 + 900.0 * scale * t + 220 * sin(2 * PI * t * 1.5 * scale + i),
                0.35 + 0.5 * abs(sin(3 * PI * t)), 0.6, 0.4 + t, k * 8.0)
        }
    }

    /** Layer tiles within [reachPx] of any sample (a square reach): what the stroke needs resident over its life. */
    fun footprintTiles(samples: List<MediaSample>, reachPx: Double): Int {
        val s = Tiles.SIZE.toDouble()
        val keys = HashSet<Long>()
        for (p in samples) {
            val x0 = floor((p.x - reachPx) / s).toInt(); val x1 = floor((p.x + reachPx) / s).toInt()
            val y0 = floor((p.y - reachPx) / s).toInt(); val y1 = floor((p.y + reachPx) / s).toInt()
            for (tx in x0..x1) for (ty in y0..y1) keys += Tiles.key(tx, ty)
        }
        return keys.size
    }

    /** A wet stroke's length against the single one's ([path]). */
    const val WET_SCALE = 1.4

    /** What the runs did, for the verdict. */
    data class Outcome(
        val roomyRefused: String?, val squeezedRefused: String?, val unexplained: Int, val paintedLookTiles: Int,
        /** The squeezed run made an atlas at all (the wet sheet takes watercolour away from it). */
        val squeezedAtlas: Boolean,
        val evictions: Int, val parked: Int, val wet: Boolean, val roomyFrames: Int, val squeezedFrames: Int, val glOk: Boolean,
        /** Running tiles that found the park full and left through their half-float stores: not exact by design. */
        val parkFull: Int = 0,
    )

    /** The least look tiles a run must paint to count. */
    const val MIN_PAINTED = 12

    /** Every reason [o] is not a pass, in words; empty = pass. A run that squeezed nothing is never a pass. */
    fun failures(o: Outcome): List<String> = buildList {
        o.roomyRefused?.let { add("roomy run refused: $it") }
        o.squeezedRefused?.let { add("squeezed run refused: $it") }
        if (!o.squeezedAtlas) add("no atlas was made in the squeezed run (the strokes went elsewhere, e.g. the wet sheet)")
        if (o.evictions + o.parked == 0) add("nothing was squeezed: no tile parked or evicted, so the same pixels prove nothing")
        else if (o.evictions == 0) add("no tile was evicted")
        if (o.wet && o.parked == 0) add("the water never parked, so the park's write-back is unproven")
        if (o.parkFull > 0) add("the park was full ${o.parkFull} times, so running water left through its half-float stores: give the park more units")
        if (o.unexplained > 0) add("${o.unexplained} tiles differ")
        if (o.paintedLookTiles < MIN_PAINTED) add("only ${o.paintedLookTiles} look tiles painted (at least $MIN_PAINTED)")
        if (o.roomyFrames != o.squeezedFrames) add("frames differ: ${o.roomyFrames} roomy, ${o.squeezedFrames} squeezed")
        if (!o.glOk) add("GL error")
    }
}

package cc.joycreator.joybrush.core.media

import kotlin.math.min

/**
 * A wide pencil that falls behind the pen (MED-e, 2026-12-25). Its marks lie 2.5 px apart whatever its size, so twice the
 * size was four times the pixels, and a frame that took long left more marks for the next one until the line hung far
 * behind the pen. Of the marks that wait for one frame, neighbours in the middle become one that slid as far as they did
 * together, [SHARE] of the mark's width apart at most: as much paint on every millimetre. The first and last [ENDS] stay as
 * they are, so a line begins and ends as it always did, and so does all of it where few marks wait or the mark is narrow.
 */
object DryThin {
    const val SHARE = 0.04
    const val ENDS = 8

    /** Bench only (`jb_dry_thin`): 0 lays every mark, as until 2026-12-25. */
    var share = SHARE

    private const val HOP_PX = 2.5
    private const val SLIDE = 15   // where a mark says how far it slid (jb_dry_dab.vert)

    fun of(b: DabBatch, pxPerMm: Double): DabBatch {
        val f = DabBatch.FLOATS
        val boxes = b.boxes
        if (share <= 0 || boxes == null || b.count <= 2 * ENDS + 1) return b
        var wide = Double.MAX_VALUE
        for (i in 0 until b.count) wide = min(wide, min((b.dabs[i * f + 5] - b.dabs[i * f + 4]).toDouble(), 2.0 * b.dabs[i * f + 6]) * pxPerMm)
        val together = (share * wide / HOP_PX).toInt()
        if (together < 2) return b
        val dabs = FloatArray(b.count * f)
        val box = DoubleArray(b.count * 4)
        var n = 0
        var i = 0
        while (i < b.count) {
            val k = if (i < ENDS || i >= b.count - ENDS) 1 else min(together, b.count - ENDS - i)
            val mid = i + k / 2
            b.dabs.copyInto(dabs, n * f, mid * f, (mid + 1) * f)
            var slid = 0f
            for (j in i until i + k) slid += b.dabs[j * f + SLIDE]
            dabs[n * f + SLIDE] = slid
            boxes.copyInto(box, n * 4, mid * 4, (mid + 1) * 4)
            n++
            i += k
        }
        return DabBatch(dabs.copyOf(n * f), n, b.dirty, box.copyOf(n * 4))
    }
}

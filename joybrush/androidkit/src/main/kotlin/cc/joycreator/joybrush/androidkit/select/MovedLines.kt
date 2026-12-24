package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.LineTransform
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * Where moved lines started (12-24). A line scaled to almost nothing is kept at the thinnest width a file holds, so
 * scaled back up from THAT it came back several times too thick, and every turn rounded its points again. While a line is
 * still as the last move left it, the next move is made from where the line started, through all the moves together:
 * tiny and back, or turned all the way round, it is as it was. Any other change of its shape starts it afresh.
 */
internal class MovedLines {
    private class Moved(val start: StrokeRecord, val by: Homography, val weight: LineTransform.Weight, val now: StrokeRecord)

    private val moved = LinkedHashMap<LineAddress, Moved>()
    private var epoch = -1

    /** [line] carried through [h]; null = a point of it would land nowhere. [epoch]: the drawing it belongs to. */
    fun move(line: AddressedStroke, h: Homography, weight: LineTransform.Weight, epoch: Int): AddressedStroke? {
        if (epoch != this.epoch) { moved.clear(); this.epoch = epoch }
        val r = line.record
        val last = moved.remove(line.address)?.takeIf { it.weight == weight && sameShape(it.now, r) }
        // Its colour, brush, lock and group are the line's own of now; only the shape goes back to the start.
        val start = if (last == null) r else r.copy(samples = last.start.samples, screenPerDoc = last.start.screenPerDoc,
            widthScale = last.start.widthScale, washFrame = last.start.washFrame, laneFrame = last.start.laneFrame)
        val by = last?.by?.then(h) ?: h
        val now = LineTransform.apply(start, by, weight)
            ?: return LineTransform.apply(r, h, weight)?.let { AddressedStroke(line.address, it) }
        if (r.capturedPhysicalSource == null) {
            moved[line.address] = Moved(start, by, weight, now)
            if (moved.size > MOST) moved.remove(moved.keys.first())
        }
        return AddressedStroke(line.address, now)
    }

    private fun sameShape(a: StrokeRecord, b: StrokeRecord) = a.widthScale == b.widthScale && a.screenPerDoc == b.screenPerDoc &&
        a.washFrame == b.washFrame && a.laneFrame == b.laneFrame && a.samples == b.samples

    private companion object { const val MOST = 4000 }
}

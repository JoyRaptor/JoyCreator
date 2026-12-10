package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.FillPen
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * DRG-c (12-10): a fill line as the picker sees it. A fill draws no dabs, so it has no ribbon; it is its shape: the fill
 * pen's own outline of the record ([FillPen.outline], as the fill is drawn), closed back to its first point, with no
 * width, marked [InkLine.filled] so a tap inside it picks it ([StrokePicker]). The box Select fits round it is the
 * shape's box.
 */
object FillInkLine {
    /** The fill's outline as a filled [InkLine], or null when the record has no shape to fill. */
    fun of(record: StrokeRecord): InkLine? {
        val usable = record.samples.filter { it.isPlaceable && !it.predicted }
        val zoom = if (record.screenPerDoc.isFinite() && record.screenPerDoc > 0f) record.screenPerDoc else 1f
        val amount = if (record.smoothing.isFinite()) record.smoothing.coerceIn(0f, 1f) else 0f
        val outline = FillPen.outline(usable, amount, zoom, record.stabilizer)
            .filter { it.x.isFinite() && it.y.isFinite() }
        if (outline.size < 3) return null
        val n = outline.size + 1
        return InkLine(
            id = record.id,
            xs = DoubleArray(n) { outline[it % outline.size].x },
            ys = DoubleArray(n) { outline[it % outline.size].y },
            halfWidths = DoubleArray(n),
            filled = true,
        )
    }
}

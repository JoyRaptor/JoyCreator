package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.tools.FillPenRaster
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.ENGINE_FILL
import cc.joycreator.joybrush.core.brush.FillPen
import cc.joycreator.joybrush.core.fill.MaskPaint
import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkReplay
import kotlin.math.floor

/**
 * DRG-c (12-10): the fill pen as an editable line. Pure (no GL): the engine uploads what this returns.
 *
 * A fill line is redrawn from its record exactly as the pen painted it: the fill pen's own shape of the recorded samples
 * ([FillPenRaster.prepare] with the record's smoothing, zoom and stabilizer), then its own pixels over nothing
 * ([MaskPaint.units]: coverage x colour x opacity, premultiplied) applied with the brush's operator. That is the same
 * source a fill slab keeps (editable lines v1.2), so on a transparent tile it is byte for byte the pixel fill.
 *
 * Only `normal`, `erase` and `behind` fill brushes become lines: the pixel fill paints any other blend as plain fill,
 * and a line's operator must be its brush's blend (RecordedScene checks that).
 */
internal object FillLine {

    /** The operators a fill line may carry: the three things a fill does. */
    val OPERATORS = setOf("normal", "erase", "behind")

    fun isFill(p: BrushPreset?): Boolean = p?.engine == ENGINE_FILL

    /** The pixel fill's mode for a brush blend, as the canvas maps it. */
    fun mode(blend: String): MaskPaintMode = when (blend) {
        "erase" -> MaskPaintMode.ERASE
        "behind" -> MaskPaintMode.BEHIND
        else -> MaskPaintMode.FILL
    }

    /** The fill's shape, from the record alone. */
    fun mask(record: StrokeRecord): SelectionMask =
        FillPenRaster.prepare(record.samples, record.smoothing, record.screenPerDoc, record.stabilizer)

    /**
     * The line's own premultiplied pixels, tile by tile, to be applied with [BrushPreset.blend]. [onlyTiles] keeps just
     * those tiles (DRG-e): a fill is a shape, so any tile of it is exact on its own.
     */
    fun sources(record: StrokeRecord, preset: BrushPreset, onlyTiles: Set<Long>? = null): Map<Long, ByteArray> {
        val units = MaskPaint.units(mask(record), record.colorArgb, preset.opacity.base)
        return if (onlyTiles == null) units else units.filterKeys { it in onlyTiles }
    }

    /** Why these fill records can't be kept as lines, null = they can. Cheap: nothing is rasterised. */
    fun refusal(records: List<StrokeRecord>, preset: BrushPreset): String? {
        if (BrushValidate.validate(preset).isNotEmpty()) return "its frozen brush is not valid"
        if (preset.blend !in OPERATORS) return "the ${preset.blend} fill is painted as plain fill, so its line would redraw differently"
        for (r in records) InkReplay.refusal(r, preset)?.let { return it }
        return null
    }

    /**
     * The tiles a fill line may draw on: every tile of the box round its outline and its samples, with a pixel to spare
     * for the antialiased edge. A superset of the shape (NativeLines asks only for a superset).
     */
    fun footprint(record: StrokeRecord): Set<Long> {
        var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
        fun take(x: Double, y: Double) {
            if (!x.isFinite() || !y.isFinite()) return
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        val usable = record.samples.filter { it.isPlaceable && !it.predicted }
        for (s in usable) take(s.x.toDouble(), s.y.toDouble())
        val outline = try {
            val zoom = if (record.screenPerDoc.isFinite() && record.screenPerDoc > 0f) record.screenPerDoc else 1f
            val amount = if (record.smoothing.isFinite()) record.smoothing.coerceIn(0f, 1f) else 0f
            FillPen.outline(usable, amount, zoom, record.stabilizer)
        } catch (e: Exception) { emptyList() }
        for (p in outline) take(p.x, p.y)
        if (minX > maxX || minY > maxY) return emptySet()
        val size = Tiles.SIZE.toDouble()
        val x0 = floor((minX - PAD_PX) / size).toInt(); val x1 = floor((maxX + PAD_PX) / size).toInt()
        val y0 = floor((minY - PAD_PX) / size).toInt(); val y1 = floor((maxY + PAD_PX) / size).toInt()
        // The fill pen refuses anything past 64 tiles; a corrupt record must not ask for millions here.
        if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1) > MAX_FOOTPRINT_TILES) return emptySet()
        val out = HashSet<Long>()
        for (ty in y0..y1) for (tx in x0..x1) out += Tiles.key(tx, ty)
        return out
    }

    /**
     * The records of one fill: the pen's own record, and under a symmetry guide one more per copy, each holding the copy's
     * own samples ([copies], as [cc.joycreator.joybrush.androidkit.symmetry.SymmetryFill.copies] gives them, original
     * first). The engine puts them in one group, in one undo step. The pixel fill shapes without a stabilizer, so the
     * records carry none: their redraw is then the shape that was painted.
     */
    fun records(record: StrokeRecord, copies: List<List<PenSample>>, newId: () -> String): List<StrokeRecord> =
        copies.mapIndexed { i, samples ->
            record.copy(id = if (i == 0) record.id else newId(), samples = samples, stabilizer = null)
        }

    /**
     * True when two of the copies' shapes share a pixel. The pixel fill joins the copies by coverage (paint goes on once
     * where they overlap); separate lines would put it on twice there, so overlapping copies stay pixels.
     */
    fun overlap(masks: List<SelectionMask>): Boolean {
        for (i in masks.indices) for (j in i + 1 until masks.size) {
            val a = masks[i]; val b = masks[j]
            for (key in a.tileKeys) {
                if (key !in b.tileKeys) continue
                val ta = a.tile(key) ?: continue
                val tb = b.tile(key) ?: continue
                for (k in ta.indices) if (ta[k].toInt() != 0 && tb[k].toInt() != 0) return true
            }
        }
        return false
    }

    private const val PAD_PX = 2.0
    private const val MAX_FOOTPRINT_TILES = 4096L
}

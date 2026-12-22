package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.svg.LineSvg

/**
 * A drawing's editable lines as one SVG (JBX-19). The pure core ([LineSvg]) turns recorded strokes into outlines; this
 * is the document half: which layers count, in what order, shifted so the board's top-left corner is 0,0.
 *
 * NOTHING IS DROPPED SILENTLY. A layer left out (hidden, 0% opaque, with regions), paint pixels an SVG cannot hold, a
 * line the core refuses (an eraser, watercolour...) and a layer blend mode other than Normal each become a plain-words
 * entry in [Result.warnings], which the screen says after the export. A drawing with no writable line is refused.
 */
object SvgDrawingExport {
    class Result(val svg: String, val warnings: List<String>)

    /** @param region the board's rectangle, or [ExportPicture.wholeDrawing]. [frameId] picks the cel of animated layers. */
    fun encode(contents: JbContents, region: RectPx, frameId: String?, brushLookup: ((String) -> BrushPreset?)? = null): Result {
        val doc = contents.doc
        val builtIn by lazy { BrushLibrary.builtIn().associateBy { it.id } }
        val lookup: (String) -> BrushPreset? = brushLookup ?: { contents.brushes[it] ?: builtIn[it] }
        val warnings = ArrayList<String>()
        val records = ArrayList<StrokeRecord>()
        val layerOf = ArrayList<Layer>()
        val order = ArrayList<Long>()
        for ((layerIndex, layer) in doc.layers.withIndex()) {
            val opacity = if (layer.opacity.isFinite()) layer.opacity.coerceIn(0f, 1f) else 1f
            val why = when {
                !layer.visible -> "it is hidden"
                opacity <= 0f -> "it is 0% opaque"
                layer.regions.isNotEmpty() -> "it has animated regions"
                else -> null
            }
            if (why != null) { warnings.add("Layer \"${layer.name}\" was left out: $why"); continue }
            val cel = DocOps.celFor(layer, frameId) ?: continue
            if (layer.blend != BlendMode.NORMAL) warnings.add("Layer \"${layer.name}\" has a blend mode an SVG cannot keep; its lines are written as normal")
            if (cel.tiles.isNotEmpty() || layer.mask != null) warnings.add("Layer \"${layer.name}\" has paint, which an SVG cannot hold; only its lines are in the file")
            for (r in contents.strokes[layer.id to cel.id].orEmpty()) {
                val dx = region.x.toFloat(); val dy = region.y.toFloat()
                records.add(r.copy(samples = r.samples.map { it.copy(x = it.x - dx, y = it.y - dy) },
                    colorArgb = withOpacity(r.colorArgb, opacity)))
                layerOf.add(layer)
                order.add((layerIndex.toLong() shl 32) or (r.seq and 0xFFFF_FFFFL))
            }
        }
        if (records.isEmpty()) throw JbArchiveException("there are no editable lines to write as an SVG. Paint can't be written as a vector file")
        val result = try {
            LineSvg.export(region.w.toDouble(), region.h.toDouble(), records, lookup, seqOf = { i, _ -> order[i] })
        } catch (e: IllegalArgumentException) { throw JbArchiveException("these lines can't be written as an SVG: ${e.message}") }
        for (s in result.skipped) warnings.add("A line on \"${layerOf[s.index].name}\" was left out: " + plain(s.reason))
        for (s in result.approximated) warnings.add("A line on \"${layerOf[s.index].name}\" is simplified: " + plain(s.reason))
        if (result.skipped.size == records.size) throw JbArchiveException("none of these lines can be written as an SVG. " + warnings.last())
        return Result(result.svg, warnings)
    }

    /** The export menu's SVG of board [boardId] (null: the whole drawing), from the drawing as it is. */
    fun encodeDrawing(contents: JbContents, boardId: String?, frameId: String?): Result {
        val region = if (boardId == null) ExportPicture.wholeDrawing(ExportPicture.asShown(contents))
            else contents.doc.boards.first { it.id == boardId }.rect
        return encode(contents, region, frameId)   // not [ExportPicture.asShown]: there the lines are already pixels
    }

    private fun withOpacity(argb: Int, opacity: Float): Int {
        if (opacity >= 1f) return argb
        val a = ((argb ushr 24) * opacity).toInt().coerceIn(0, 255)
        return (a shl 24) or (argb and 0xFFFFFF)
    }

    /** The core's reasons name the stroke id; the person sees the part after the semicolon or the verb. */
    private fun plain(reason: String): String = reason.substringAfter("\" ", reason)
}

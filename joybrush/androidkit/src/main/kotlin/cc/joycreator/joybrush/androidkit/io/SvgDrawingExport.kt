package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_FILL
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.render.LayerMask
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.svg.LineSvg
import cc.joycreator.joybrush.core.vector.svg.SvgWriter

/**
 * A drawing as one SVG (JBX-19; edge hunt 12-23: it looks like the page). Layer by layer, bottom first:
 *
 * - A layer of plain editable lines is outlines, one path a line ([LineSvg]), sharp at any size.
 * - Any other layer (words, paint, a line an outline can't hold: an eraser's, a grainy or see-through brush's; a mask, a
 *   clip) is a picture of that layer, exactly as the PNG export draws it. Before this the file left all of it out.
 * - A layer's opacity and blend are its group's, so lines that cross in a see-through layer show no darker spot.
 * - A blend SVG has no word for makes everything up to that layer one picture, so what is seen stays right.
 *
 * What is left out (hidden, 0% opaque) or went in as a picture is said in [Result.warnings], in plain words.
 */
object SvgDrawingExport {
    class Result(val svg: String, val warnings: List<String>)

    /** [region]: the board's rectangle, or [ExportPicture.wholeDrawing]. [frameId] picks the cel of animated layers. */
    fun encode(contents: JbContents, region: RectPx, frameId: String?, brushLookup: ((String) -> BrushPreset?)? = null,
        includePaper: Boolean = false): Result {
        val doc = contents.doc
        val builtIn by lazy { BrushLibrary.builtIn().associateBy { it.id } }
        val lookup: (String) -> BrushPreset? = brushLookup ?: { contents.brushes[it] ?: builtIn[it] }
        val warnings = ArrayList<String>()
        // The picture as the PNG export has it, made only when a layer (or the paper) needs it.
        val pictures by lazy {
            OraExport.plan(ExportPicture.asShown(withoutUnseenLines(contents)), "", frameId, includePaper, null, { warnings.add(it) }, lookup,
                { warnings.add(it) }, region, checkOps = false)
        }
        val items = ArrayList<SvgWriter.Item>()
        val asPictures = ArrayList<String>()
        var drawn = 0
        fun paper(): SvgWriter.Item? {
            val color = (if (includePaper && !doc.paper.screenTransparent) pictures.paper else null) ?: return null
            if (pictures.renderer != null) return picture("paper", -1, region) { band -> pictures.renderer!!(band) }
            val w = region.w.toDouble(); val h = region.h.toDouble()
            return SvgWriter.Fill(-1, "paper", listOf(Pt(0.0, 0.0), Pt(w, 0.0), Pt(w, h), Pt(0.0, h)), color.drop(1).toInt(16) or (0xFF shl 24), 1f)
        }
        paper()?.let(items::add)
        for ((index, layer) in doc.layers.withIndex()) {
            val opacity = OraExport.opacityOf(layer)
            if (!layer.visible || opacity <= 0f) {
                warnings.add("Layer \"${layer.name}\" was left out: it is " + if (layer.visible) "0% opaque" else "hidden")
                continue
            }
            val css = CSS[layer.blend]
            if (layer.blend != BlendMode.NORMAL && css == null) {
                // SVG has no word for this blend: the page up to here as one picture
                val shown = pictures
                val upTo = shown.doc.copy(layers = shown.doc.layers.take(index + 1))
                val all = picture("up-to-" + layer.id, index.toLong(), region) { band ->
                    RegionRenderer.render(upTo, shown.tiles, band, frameId, if (shown.renderer == null) shown.paper else null, shown.renderer,
                        shown.lookup, shown.strokes, shown.refusal)
                }
                items.clear(); asPictures.clear()
                if (all != null) { items.add(all); drawn++; asPictures += doc.layers.take(index + 1).filter { it.visible }.map { it.name } } else paper()?.let(items::add)
                continue
            }
            val lines = outlines(contents, index, frameId, region, lookup)
            val inside: List<SvgWriter.Item> = when {
                lines != null && lines.exact -> lines.made.items
                lines == null || lines.seen -> {
                    val entry = if (hasPixels(layer, frameId)) pictures.entries.firstOrNull { it.layerId == layer.id } else null
                    listOfNotNull(entry?.let { picture("paint-" + layer.id, 0, region) { band -> it.pixels(band, frameId) } })
                        .also { if (it.isNotEmpty()) asPictures += layer.name }
                }
                // Lines whose look was never saved have no picture to fall back on: the layer's paint as one, what outlines
                // can say over it, and the rest said.
                else -> {
                    val under = if (hasPixels(layer, frameId)) pictures.entries.firstOrNull { it.layerId == layer.id } else null
                    val paint = under?.let { picture("paint-" + layer.id, Long.MIN_VALUE, region) { band -> it.pixels(band, frameId) } }
                    if (paint != null) asPictures += layer.name
                    listOfNotNull(paint) + lines.made.items
                }.also {
                    for (s in lines.made.skipped) warnings.add("A line on \"${layer.name}\" was left out: " + plain(s.reason))
                    for (s in lines.made.approximated) warnings.add("A line on \"${layer.name}\" is simplified: " + plain(s.reason))
                }
            }
            if (inside.isEmpty()) continue
            drawn += inside.size
            items.add(SvgWriter.Group(index.toLong(), "layer-" + layer.id, inside, opacity, css))
        }
        if (drawn == 0) throw JbArchiveException("nothing is drawn here yet, so there are no lines or paint to write as an SVG")
        if (asPictures.isNotEmpty()) warnings.add("Lines you can edit stay sharp at any size; " +
            (if (asPictures.size == 1) "\"${asPictures[0]}\" is in the file as a picture" else "${asPictures.size} layers are in the file as pictures") +
            " (words, paint and textured or see-through brushes)")
        val svg = try { SvgWriter.write(region.w.toDouble(), region.h.toDouble(), items).svg }
            catch (e: OutOfMemoryError) { throw JbArchiveException("this drawing is too big to write as an SVG on this phone. Export one board at a time, or as a PNG") }
        return Result(svg, warnings)
    }

    /** The export menu's SVG of board [boardId] (null: the whole drawing), from the drawing as it is. */
    fun encodeDrawing(contents: JbContents, boardId: String?, frameId: String?, includePaper: Boolean = false): Result {
        if (boardId == null) return encode(contents, ExportPicture.wholeDrawing(ExportPicture.asShown(contents)), frameId, null, includePaper)
        val board = CanvasPng.boardContents(contents, boardId, frameId)
        // not [ExportPicture.asShown]: there the lines are already pixels
        return encode(board, board.doc.boards.first { it.id == boardId }.rect, frameId, null, includePaper)
    }

    /** A layer's lines as outlines; [exact]: together they look like the layer does. [seen]: the drawing holds their look. */
    private class Outlines(val made: LineSvg.Items, val exact: Boolean, val seen: Boolean)

    /** [c] without the lines whose look was never saved: a picture can't show them, and must not refuse every other layer. */
    private fun withoutUnseenLines(c: JbContents): JbContents {
        val unseen = c.doc.layers.filter { it.kind != LayerKind.INK }.flatMap { l ->
            l.cels.filter { it.strokesFile != null && it.looks.isEmpty() && c.strokes[l.id to it.id]?.isEmpty() != true }.map { l.id to it.id }
        }.toHashSet()
        if (unseen.isEmpty()) return c
        return c.copy(doc = c.doc.copy(layers = c.doc.layers.map { l -> l.copy(cels = l.cels.map { if (l.id to it.id in unseen) it.copy(strokesFile = null) else it }) }),
            strokes = c.strokes.filterKeys { it !in unseen })
    }

    /** The core's reasons name the stroke id; the person sees the part after the verb. */
    private fun plain(reason: String): String = reason.substringAfter("\" ", reason)

    /** The layer's lines as outlines in [region]'s own pixels, or null when it has none (or they can't be read as such). */
    private fun outlines(c: JbContents, index: Int, frameId: String?, region: RectPx, lookup: (String) -> BrushPreset?): Outlines? {
        val layer = c.doc.layers[index]
        if (layer.regions.isNotEmpty()) return null
        val cel = DocOps.celFor(layer, frameId) ?: return null
        val records = c.strokes[layer.id to cel.id].orEmpty()
        if (records.isEmpty()) return null
        val dx = region.x.toFloat(); val dy = region.y.toFloat()
        val made = try {
            LineSvg.items(records.map { r -> r.copy(samples = r.samples.map { it.copy(x = it.x - dx, y = it.y - dy) }) }, lookup)
        } catch (_: IllegalArgumentException) { return null }
        val exact = layer.mask == null && LayerMask.clipBaseOf(index, c.doc.layers) == null && cel.tiles.isEmpty() && cel.slabs.isEmpty() &&
            made.skipped.isEmpty() && made.approximated.isEmpty() &&
            records.all { r -> lookup(r.brushId)?.let { b -> LineSvg.flatBrush(b) && looksFlat(c, layer, cel, r, b) } == true }
        return Outlines(made, exact, cel.looks.isNotEmpty())
    }

    /**
     * Whether the page shows this line as one even colour: its saved look is read along the middle of the line. Paper tooth,
     * a brush that builds up slowly or a look that is not this line's all show there, whatever the brush's settings say.
     */
    private fun looksFlat(c: JbContents, layer: Layer, cel: Cel, r: StrokeRecord, brush: BrushPreset): Boolean {
        if (cel.looks.isEmpty() || brush.engine == ENGINE_FILL) return true
        val dabs = LineSvg.placedDabs(r, brush).filter { it.radius >= 1.5f }
        if (dabs.isEmpty()) return true
        val want = LineSvg.lineOpacity(r, brush, dabs) * 255
        var seen = 0; var off = 0
        for (i in dabs.indices step maxOf(1, dabs.size / 256)) {
            val x = kotlin.math.floor(dabs[i].x).toInt(); val y = kotlin.math.floor(dabs[i].y).toInt()
            val tx = Math.floorDiv(x, TILE_SIZE); val ty = Math.floorDiv(y, TILE_SIZE)
            val tile = c.looks[Triple(layer.id, cel.id, DocOps.key(tx, ty))]
            val a = tile?.let { it[((y - ty * TILE_SIZE) * TILE_SIZE + (x - tx * TILE_SIZE)) * 4 + 3].toInt() and 0xFF } ?: 0
            seen++
            if (a < want - 26) off++   // a tenth fainter; lines that cross only make it stronger
        }
        return off * 20 <= seen
    }

    private fun hasPixels(layer: Layer, frameId: String?): Boolean =
        layer.regions.isNotEmpty() || DocOps.celFor(layer, frameId)?.let { it.tiles.isNotEmpty() || it.looks.isNotEmpty() || it.slabs.isNotEmpty() } == true

    /** [render]'s picture of [region], cut to what is painted, as an SVG image; null when it is blank. */
    private fun picture(id: String, seq: Long, region: RectPx, render: (RectPx) -> ByteArray): SvgWriter.Slab? {
        val px = ExportPicture.renderInBands(region, render = render)
        var x0 = region.w; var y0 = region.h; var x1 = -1; var y1 = -1
        for (y in 0 until region.h) {
            var i = y * region.w * 4 + 3
            for (x in 0 until region.w) { if (px[i].toInt() != 0) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y }; i += 4 }
        }
        if (x1 < 0) return null
        val w = x1 - x0 + 1; val h = y1 - y0 + 1
        val cut = if (w == region.w && h == region.h) px else ByteArray(w * h * 4).also { o ->
            for (y in 0 until h) System.arraycopy(px, ((y0 + y) * region.w + x0) * 4, o, y * w * 4, w * 4)
        }
        return SvgWriter.Slab(seq, id, x0.toDouble(), y0.toDouble(), w.toDouble(), h.toDouble(), PngWriter.encode(w, h, cut))
    }

    /** The blends CSS computes as this app does; any other makes the page up to that layer one picture. */
    private val CSS = mapOf(
        BlendMode.MULTIPLY to "multiply", BlendMode.SCREEN to "screen", BlendMode.OVERLAY to "overlay", BlendMode.DARKEN to "darken",
        BlendMode.LIGHTEN to "lighten", BlendMode.COLOR_DODGE to "color-dodge", BlendMode.COLOR_BURN to "color-burn",
        BlendMode.HARD_LIGHT to "hard-light", BlendMode.SOFT_LIGHT to "soft-light", BlendMode.DIFFERENCE to "difference",
        BlendMode.EXCLUSION to "exclusion", BlendMode.HUE to "hue", BlendMode.SATURATION to "saturation", BlendMode.COLOR to "color",
        BlendMode.LUMINOSITY to "luminosity",
    )
}

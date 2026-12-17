package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.hasPixels
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.render.MAX_REGION_PX
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.joybrush.core.render.TileSource

/** Export the active board through the same document compositor used by other exports. */
object CanvasPng {
    /** Explicit target captured by board chrome. A frame override exists only in this export copy. */
    fun encodeBoard(contents: JbContents, boardId: String, includePaper: Boolean, frameId: String? = null,
        paperRenderer: ((RectPx) -> ByteArray)? = null, onWarning: (String) -> Unit = {},
    ): ByteArray {
        return encode(boardContents(contents, boardId, frameId), includePaper, paperRenderer, onWarning)
    }

    /** The export copy of [contents] with [boardId] active and, when given, [frameId] showing. The drawing is untouched. */
    fun boardContents(contents: JbContents, boardId: String, frameId: String? = null): JbContents {
        val original = contents.doc
        if (original.boards.none { it.id == boardId }) throw JbArchiveException("that board no longer exists")
        val selected = original.copy(activeBoardId = boardId)
        val doc = if (frameId == null) selected else RegionDocumentOps.selectFrame(selected, boardId, frameId)
        return contents.copy(doc = doc)
    }

    fun encode(contents: JbContents, includePaper: Boolean,
        paperRenderer: ((RectPx) -> ByteArray)? = null,
        onWarning: (String) -> Unit = {},
    ): ByteArray = encodeRegion(contents, null, includePaper, paperRenderer, onWarning)

    /**
     * [region] of the drawing in document pixels, null for the active board's. The whole-drawing export (LAYER_OPS §6)
     * passes [ExportPicture.wholeDrawing]: every board inside it shows its current frame, as on screen.
     */
    fun encodeRegion(contents: JbContents, region: RectPx?, includePaper: Boolean,
        paperRenderer: ((RectPx) -> ByteArray)? = null,
        onWarning: (String) -> Unit = {},
    ): ByteArray = encodeRegion(contents, region, includePaper, paperRenderer, onWarning, STRIP_PX)

    internal fun encodeRegion(contents: JbContents, region: RectPx?, includePaper: Boolean,
        paperRenderer: ((RectPx) -> ByteArray)?, onWarning: (String) -> Unit, stripPx: Long,
    ): ByteArray {
        var png: PngWriter.Strips? = null
        try {
            renderStrips(contents, region, includePaper, paperRenderer, onWarning, stripPx) { rect, _, rows, rgba ->
                val w = png ?: PngWriter.Strips(rect.w, rect.h).also { png = it }
                w.rows(rgba, rows)
            }
            return (png ?: throw JbArchiveException("an empty area has no picture to export")).finish()
        } catch (e: Throwable) { png?.abandon(); throw e }
    }

    /**
     * EVD-p: [region] (null: the active board's) rendered in bands of whole rows, top to bottom, each no more than
     * [stripPx] pixels, handed to [strip] as (the whole region, the band's first row, its row count, its straight
     * RGBA8). The compositor is per pixel and every layer, tile and paper block is read in document coordinates, so
     * the bands are the same pixels one render would give: a picture of any size up to [ExportPicture.MAX_PICTURE_PX]
     * exports, and one band's render (20 bytes a pixel, see [MAX_REGION_PX]) is all that is ever alive at once.
     * Every refusal comes before the first band and before the paper is resolved. Returns the region.
     */
    fun renderStrips(contents: JbContents, region: RectPx?, includePaper: Boolean,
        paperRenderer: ((RectPx) -> ByteArray)? = null,
        onWarning: (String) -> Unit = {},
        stripPx: Long = STRIP_PX,
        strip: (region: RectPx, y0: Int, rows: Int, rgba: ByteArray) -> Unit,
    ): RectPx {
        val doc = contents.doc
        RegionRenderer.unsupportedContentReason(doc)?.let { throw JbArchiveException(it) }
        val problems = DocOps.validate(doc)
        if (problems.isNotEmpty()) throw JbArchiveException(problems.joinToString("; "))
        // A media layer exports its look, which is all the compositor ever reads (contract point 10).
        if (doc.layers.any { !it.kind.hasPixels || it.animatedIn != null }) {
            throw JbArchiveException("this PNG renderer supports raster layers; vector rendering is not connected")
        }
        val rect = region ?: (doc.boards.firstOrNull { it.id == doc.activeBoardId }
            ?: doc.boards.singleOrNull()
            ?: throw JbArchiveException("choose a board to export")).rect
        for (layer in doc.layers) for (cel in DocOps.storedCels(layer)) for (key in cel.tiles) {
            if (Triple(layer.id, cel.id, key) !in contents.tiles) {
                throw JbArchiveException("a tile of \"${layer.name}\" is missing; the PNG was not written")
            }
        }
        val source = TileSource { layer, cel, tx, ty -> contents.tiles[Triple(layer, cel, DocOps.key(tx, ty))] }
        // Paper is decided ONCE, here, and then handed to the compositor as a callback — the renderer lays it down
        // as the floor of the stack, in bounded blocks, BEFORE the first layer (JB-9.06b: a MULTIPLY layer must
        // multiply the paper, as on screen). THE REGION IS REFUSED BEFORE THE PAPER IS EVEN NAMED: resolving it
        // decodes two 1024² textures, and a region that is going to be refused must not pay for that.
        ExportPicture.requireFits(rect)
        val renderer = paperRendererFor(contents, includePaper, paperRenderer, onWarning)
            ?: flatPaperRenderer(contents, includePaper, onWarning)
        val band = bandRows(rect.w, rect.h, stripPx)
        var y = 0
        while (y < rect.h) {
            val rows = minOf(band, rect.h - y)
            val pixels = RegionRenderer.render(doc, source, RectPx(rect.x, rect.y + y, rect.w, rows), null, null, renderer)
            strip(rect, y, rows, pixels)
            y += rows
        }
        return rect
    }

    /**
     * Rows per band: as many as fit in [stripPx] (at least one), whole tiles of them when a tile's worth fits, so a
     * band reads each tile it crosses once. A region that fits in one band is one band.
     */
    internal fun bandRows(w: Int, h: Int, stripPx: Long): Int {
        val fit = maxOf(1L, stripPx / maxOf(1, w)).coerceAtMost(h.toLong()).toInt()
        if (fit >= h || fit < TILE_SIZE) return maxOf(1, fit)
        return fit / TILE_SIZE * TILE_SIZE
    }

    /**
     * One band's pixels: 2^21, so a band's render is 40 MiB (20 bytes a pixel) where one 4K render used to be 160.
     * A whole-photo export is about six bands.
     */
    const val STRIP_PX = 2_097_152L

    /**
     * The paper for a document with no look, no texture and no tint: still [PaperResources], not the
     * bare `#RRGGBB`, and that is a deliberate difference from the animation and OpenRaster paths.
     *
     * [paperRendererFor] answers null for such a document, because those two exporters pass the
     * colour to [RegionRenderer] itself and have always done so. This one never has: it has always
     * resolved the paper through [PaperResources], and a document can carry a SURFACE with no look,
     * no texture and no tint, in which case the resource path has relief to contribute and a bare
     * colour would quietly drop it. Resolving the material is a separate decision from deciding
     * WHERE it is composited, and this row changes only the second.
     */
    private fun flatPaperRenderer(
        contents: JbContents,
        includePaper: Boolean,
        onWarning: (String) -> Unit,
    ): ((RectPx) -> ByteArray)? {
        if (!includePaper || contents.doc.paper.screenTransparent) return null
        val loaded = PaperResources.load(contents.doc.paper)
        loaded.warnings.forEach(onWarning)
        return loaded::render
    }

    internal fun paperRendererFor(contents: JbContents, includePaper: Boolean,
        renderer: ((RectPx) -> ByteArray)?, onWarning: (String) -> Unit,
    ): ((RectPx) -> ByteArray)? {
        if (!includePaper || contents.doc.paper.screenTransparent) return null
        if (renderer != null) return renderer
        val p = contents.doc.paper
        // Keep legacy flat animation/ORA compositing byte-for-byte for existing documents.
        if (p.lookId == null && p.textureId == null && p.tint == null) return null
        val loaded = PaperResources.load(p)
        loaded.warnings.forEach(onWarning)
        return loaded::render
    }
}

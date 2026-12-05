package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.joybrush.core.render.TileSource

/**
 * TWEEN-LIVE: the export side of a tween clip ([TweenExposureRenderer] for GIF, PNG frames and sprite sheets).
 *
 * Every exposure goes through the SAME picture path as a plain frame export ([RegionRenderer.render] over the saved
 * looks, with the same paper rule), so a frame that is not between two others is byte-for-byte the plain export. Only an
 * in-between (tick 1..n-1 of a tweening hold) asks [inBetweenTiles] for the tiles the engine redrew for it, in the saved
 * tile format (premultiplied RGBA8, 256 x 256), keyed (layer, cel, "tx_ty"); a null value is a tile that is empty there.
 * Those are drawn by the same GPU replay and composer the screen uses, so export shows what playback shows.
 */
class TweenExportRenderer(
    private val inBetweenTiles: (TweenFrameSample) -> Map<Triple<String, String, String>, ByteArray?>,
    private val onWarning: (String) -> Unit = {},
) : (JbContents, TweenFrameSample, RectPx, Boolean) -> ByteArray {
    private var paperFor: JbContents? = null
    private var paperIncluded = false
    private var paper: ((RectPx) -> ByteArray)? = null

    override fun invoke(contents: JbContents, sample: TweenFrameSample, rect: RectPx, includePaper: Boolean): ByteArray {
        val doc = contents.doc
        // One paper load per export, as the plain path does, not one per frame.
        if (paperFor !== contents || paperIncluded != includePaper) {
            paper = CanvasPng.paperRendererFor(contents, includePaper, null, onWarning)
            paperFor = contents; paperIncluded = includePaper
        }
        val renderer = paper
        val flat = if (includePaper && !doc.paper.screenTransparent) AnimExportRunner.checkedPaper(doc.paper.color) else null
        val inBetween = sample.nextFrameId != null && sample.tickOffset > 0L
        val override = if (inBetween) inBetweenTiles(sample) else emptyMap()
        val tiles = TileSource { layerId, celId, tx, ty ->
            val key = Triple(layerId, celId, DocOps.key(tx, ty))
            if (key in override) override[key] else contents.tiles[key]
        }
        return RegionRenderer.render(doc, tiles, rect, sample.frameId, if (renderer == null) flat else null, renderer)
    }
}

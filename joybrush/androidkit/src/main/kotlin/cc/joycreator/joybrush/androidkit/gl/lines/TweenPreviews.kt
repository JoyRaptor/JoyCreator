package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.anim.TweenFrameCache
import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.anim.TweenScene
import cc.joycreator.joybrush.core.doc.DocException
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * TWEEN-LIVE: the in-betweens a playing clip shows (JB-5.40 T1), drawn on the GL thread by the engine's own line replay
 * and composer and kept only as display. Nothing here writes line storage, saved cels, the current frame or undo.
 *
 * For each playing board with a tween sample, every layer's source-frame cel is redrawn where its tweened lines change
 * a tile ([TweenOverlayPlan]); the engine's projection then shows those tiles in place of the cel's own. Rendered
 * in-betweens are kept in a byte-budgeted cache for the next loop and freed on stop, on any edit (the document or the
 * line bookkeeping changing), on release and, without deleting dead names, when the graphics context is lost.
 *
 * Something the replay cannot draw (a wire, a turned watercolour wash, a tile board...) is refused ONCE per slide (one
 * frame into the next) and drawing state with its sentence, and that slide then plays its plain frame: never a wrong
 * in-between. The clip's other slides still slide (ANIM-H: one bad slide used to stop them all, from the second loop on).
 */
internal class TweenPreviews<U : Any>(
    private val lines: NativeLines,
    budgetBytes: Long,
    private val tileBytes: Long,
    private val gpu: Gpu<U>,
) {
    /** The engine's side. Every call runs on the GL thread inside [show]. */
    interface Gpu<U : Any> {
        /** The layer's shared cel id; a tween never redraws shared paint. */
        fun sharedCel(layerId: String): String?
        /** One line through the live replay (playback-safe entry); the caller discards it. */
        fun render(layerId: String, record: StrokeRecord): U
        fun tilesOf(unit: U): Set<Long>
        fun discard(unit: U)
        /** base ∘ items of [tile] with [unitOf]'s lines, clipped to the plane: a fresh texture, or null for transparent. */
        fun compose(layerId: String, plane: LinePlane, tile: TweenOverlayPlan.Tile, unitOf: (StrokeRecord) -> U?): Int?
        fun release(texture: Int)
    }

    companion object {
        /**
         * Kept in-betweens across a loop: 48 MB, about 190 tiles of 256 px. A 1024 px clip with three tweening holds of
         * six ticks fits; a bigger one re-renders the oldest in-betweens instead of holding more memory.
         */
        const val BUDGET_BYTES: Long = 48L shl 20
    }

    /** One rendered in-between: (layer, source cel) to tile to texture (null = transparent there). */
    class Overlay(val tiles: Map<Pair<String, String>, Map<Long, Int?>>) {
        val textures: List<Int> get() = tiles.values.flatMap { it.values.filterNotNull() }
    }

    private data class Key(val boardId: String, val frameId: String, val nextFrameId: String?, val fraction: Double)

    private val cache = TweenFrameCache<Key, Overlay>(budgetBytes,
        bytesOf = { it.textures.size * tileBytes }, release = { o -> o.textures.forEach(gpu::release) })
    private var stampDoc: JbDocument? = null
    private var stampRevision = Long.MIN_VALUE
    /** The slides that cannot be drawn: (board, frame, next frame). */
    private val refused = HashSet<Triple<String, String, String?>>()
    private val saidWhy = HashSet<Pair<String, String>>()
    /** Grows on every [clear]: an in-between drawn across a clear belongs to nothing and is not kept. */
    private var clears = 0L

    /** What the projection shows now, by (layer, source cel). */
    var shown: Map<Pair<String, String>, Map<Long, Int?>> = emptyMap()
        private set

    /** Texture names held by kept in-betweens (a context-loss test expects none afterwards). */
    val heldTextures: Int get() = cache.values().sumOf { it.textures.size }

    /** In-betweens drawn so far (a probe proves a loop reuses them instead of drawing again). */
    var renders = 0
        private set

    /** Why the kept in-betweens were last dropped by [show] (a probe says it when a loop draws one again). */
    var lastReset = ""
        private set

    /**
     * Show [samples] (board id to its in-between) on [doc]. Returns the layers whose shown tiles changed, and the
     * sentences of boards refused for the first time.
     */
    fun show(doc: JbDocument, samples: Map<String, TweenFrameSample>): Pair<Set<String>, List<String>> {
        if (doc !== stampDoc || lines.revision != stampRevision) {
            if (stampDoc != null) lastReset = when {
                doc !== stampDoc -> "the document object changed (equal: ${doc == stampDoc})"
                else -> "the lines changed (revision $stampRevision to ${lines.revision})"
            }
            clear()
            stampDoc = doc; stampRevision = lines.revision
        }
        val said = ArrayList<String>()
        val keys = samples.map { (board, s) -> Key(board, s.frameId, s.nextFrameId, s.fraction) }
        cache.pin(keys)
        val merged = LinkedHashMap<Pair<String, String>, Map<Long, Int?>>()
        for ((key, entry) in keys.zip(samples.entries)) {
            val slide = Triple(key.boardId, key.frameId, key.nextFrameId)
            if (slide in refused) continue
            val overlay = cache.get(key) ?: try {
                render(doc, entry.key, entry.value).also { cache.put(key, it) }
            } catch (e: Exception) {
                refused += slide
                val why = e.message ?: "This tween cannot be drawn yet; the clip plays its frames"
                if (saidWhy.add(key.boardId to why)) said += why
                continue
            }
            merged.putAll(overlay.tiles)
        }
        val changed = (shown.keys + merged.keys).filter { shown[it] != merged[it] }.mapTo(HashSet()) { it.first }
        shown = merged
        return changed to said
    }

    /** The cel's tiles as shown: [physical] with this in-between's redrawn tiles in place. */
    fun display(layerId: String, cel: String?, physical: Map<Long, Int>): Map<Long, Int> {
        val over = cel?.let { shown[layerId to it] } ?: return physical
        val out = HashMap(physical)
        for ((key, tex) in over) if (tex == null) out.remove(key) else out[key] = tex
        return out
    }

    /**
     * Export (TWEEN-LIVE piece 4): draw one in-between without keeping or showing it, hand its tiles to [read] (texture or
     * null = empty, keyed by (layer, source cel) and tile), then free it. What is on screen is left exactly as it was.
     * A slide [show] would refuse is a [DocException] in the same words, so the export can go on with the plain frame.
     */
    fun <R> renderOnce(doc: JbDocument, boardId: String, sample: TweenFrameSample,
                       read: (Map<Pair<String, String>, Map<Long, Int?>>) -> R): R {
        val overlay = try { render(doc, boardId, sample) }
            catch (e: StoppedWhileDrawing) { throw e }
            catch (e: Exception) { throw DocException(e.message ?: "This tween cannot be drawn yet") }
        try { return read(overlay.tiles) } finally { overlay.textures.forEach(gpu::release) }
    }

    /**
     * A plain frame between two tweening holds: nothing shown, but the kept in-betweens stay for the next loop.
     * Returns the layers that showed one.
     */
    fun hide(): Set<String> {
        val had = shown.keys.mapTo(HashSet()) { it.first }
        shown = emptyMap()
        cache.pin(emptyList())
        return had
    }

    /** Stop: nothing shown, every in-between freed. Returns the layers that showed one. */
    fun clear(): Set<String> {
        clears++
        val had = shown.keys.mapTo(HashSet()) { it.first }
        shown = emptyMap()
        cache.clear()
        refused.clear()
        saidWhy.clear()
        stampDoc = null; stampRevision = Long.MIN_VALUE
        return had
    }

    private class StoppedWhileDrawing : IllegalStateException("Playback stopped while an in-between was being drawn")

    private fun render(doc: JbDocument, boardId: String, sample: TweenFrameSample): Overlay {
        val before = clears
        val overlay = renderUnguarded(doc, boardId, sample)
        // The engine once stopped playback from inside the replay it lent a tween, wiping every kept in-between each
        // time a new one was drawn (Note 9 probe, 12-05). A stop during a draw is a fault: say so, keep nothing.
        if (clears != before) {
            overlay.textures.forEach(gpu::release)
            throw StoppedWhileDrawing()
        }
        return overlay
    }

    private fun renderUnguarded(doc: JbDocument, boardId: String, sample: TweenFrameSample): Overlay {
        renders++
        val scene = TweenScene.buildLive(doc, boardId, sample,
            lines = { layerId, cel -> lines.lines(LinePlane(layerId, cel)) }, brush = lines::brush)
        val out = LinkedHashMap<Pair<String, String>, Map<Long, Int?>>()
        val made = ArrayList<Int>()
        try {
            for (layer in scene.layers) {
                if (layer.records.isEmpty() || layer.sourceCelId == gpu.sharedCel(layer.layerId)) continue
                val plane = LinePlane(layer.layerId, layer.sourceCelId)
                val first = TweenOverlayPlan.plan(lines, plane, layer.records) { lines.estimate(it) } ?: continue
                val units = HashMap<String, U>()
                try {
                    for (r in first.render) units[r.id] = gpu.render(layer.layerId, r)
                    // Second pass: a line the GPU drew wider than its estimate still has every tile it reached redrawn.
                    val plan = TweenOverlayPlan.plan(lines, plane, layer.records) { r ->
                        lines.estimate(r) + (units[r.id]?.let(gpu::tilesOf) ?: emptySet())
                    } ?: continue
                    for (r in plan.render) if (r.id !in units) units[r.id] = gpu.render(layer.layerId, r)
                    val tiles = LinkedHashMap<Long, Int?>()
                    for (tile in plan.tiles) {
                        val tex = gpu.compose(layer.layerId, plane, tile) { units[it.id] }
                        if (tex != null) made += tex
                        tiles[tile.key] = tex
                    }
                    out[layer.layerId to layer.sourceCelId] = tiles
                } finally {
                    units.values.forEach(gpu::discard)
                }
            }
        } catch (e: Throwable) {
            made.forEach(gpu::release)
            throw e
        }
        return Overlay(out)
    }
}

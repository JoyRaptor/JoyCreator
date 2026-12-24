package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.MEDIA_LOOK
import cc.joycreator.joybrush.androidkit.gl.MediaRoomException
import cc.joycreator.joybrush.core.media.MediaAtlasDraw
import cc.joycreator.joybrush.core.media.MediaAtlasPage
import cc.joycreator.joybrush.core.media.MediaAtlasPlacement
import cc.joycreator.joybrush.core.media.MediaAtlasSlots
import cc.joycreator.joybrush.core.media.MediaAtlasWater
import cc.joycreator.joybrush.core.media.MediaAtlasWaterMeter
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.media.WaterParkPlan
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Media Atlas v2, slice B2 (tasks/joybrush/specs/MEDIA_ATLAS_V2_20261016.md): the media engine's state on ONE layer with
 * no window. Layer tiles are placed freely in [media]'s slots (15 resident + 1 staging, A1's [MediaAtlasSlots]) and loaded
 * where the passes need them (the residency rule, [MediaAtlasPlacement]: each pass's rectangle and its read reach). B3:
 * a frame is admitted whole before it draws ([admit]); room comes from writing back the least recently used tiles that
 * are not held, so a stroke crosses any number of tiles and is refused, in words and before drawing, only if one frame
 * needs more than the atlas holds. There is no edge to move, so nothing is ever clipped or creased by one.
 *
 * Same contract as [MediaWindow] towards [MediaCanvas] ([MediaPlace]) and towards the layer's stores: the payload, the
 * look and the ground travel through [GlPaintEngine.writableMediaTiles] (copy-on-write, so undo and the running-water rule
 * hold), a tile with no payload lies on its own look (ground-from-look), dried water is dropped, and undo stops the water.
 * Proved headless bit for bit against one big window (tools/media_atlas_b2_check.js); off by default
 * ([MediaAtlasGl.enabled]) until the device probe has passed. GL thread only.
 */
class MediaAtlas(private val paint: GlPaintEngine, val media: MediaLayerEngine, private val renderLook: (FloatArray) -> Unit,
                 /** Dries the water of these tiles (layer px) where it lies: [MediaLayerEngine.dryTilesNow] with the canvas's paper. */
                 private val dryTiles: (List<FloatArray>) -> Unit = {},
                 /** [renderLook] for several rectangles in one go (the program set once). */
                 private val renderLooks: (List<FloatArray>) -> Unit = { rs -> rs.forEach(renderLook) },
                 /**
                  * A brush settings preview's fixed small atlas (MediaCanvas.slotGrid): no water park
                  * ([MediaPreviewAtlas.PARK_UNITS]), and a stroke's start loads only what fits ([place]). False: the drawing's.
                  */
                 private val preview: Boolean = false) : MediaPlace {
    override var layerId: String? = null; private set
    override var plane: String? = null; private set
    override var stats: cc.joycreator.joybrush.androidkit.bench.FrameStats? = null
    override var legacyLook = false
    override var lookHalo = MediaWindow.LOOK_HALO_MAX

    private val tile get() = Tiles.SIZE
    // The window's reservation already pays for these slots (the same textures): the byte budget is one unit per slot.
    private val slots = MediaAtlasSlots(media.slotCount, 1L, media.slotCount.toLong(), media.slotColumns)
    /** Pages held for the frame in progress (released at [flush]): a later pass of the same frame may still read them. */
    private val pinned = LinkedHashSet<MediaAtlasPage>()
    /** Load water as it comes in (a stroke) or leave it asleep (an undo reloading tiles, the Lead's rule). */
    private var resumeOnLoad = true
    private var dryPending = false
    /** Water ran here at the last [flush]: when it no longer does, the wash has dried ([waterDried]). */
    private var ranWet = false
    /** Tiles that left the atlas while water ran: when it dries, their stored water goes too, not only that of the tiles here. */
    private val leftWet = HashSet<Long>()
    private val groundFromLook = HashSet<Long>()

    /**
     * K26: the layer's look texture each resident tile was loaded with or last written as ([lookTargets]). A tile whose look
     * is something else now was changed outside the media funnel (an editable-line edit recomposes its tiles without telling
     * the window), so its ground and paint here are stale: [reloadChangedLooks] loads it again before a stroke reads it.
     */
    private val seenLook = HashMap<Long, Int>()

    /** The look tiles to write for [keys] (the media funnel), noted as this window's own ([seenLook]). */
    private fun lookTargets(id: String, keys: Collection<Long>): Map<Long, Int> =
        paint.writableMediaTiles(id, keys, listOf(MEDIA_LOOK), plane).getValue(MEDIA_LOOK).also { seenLook.putAll(it) }

    /**
     * K26: loads again every resident tile whose look changed outside the media funnel since it was loaded ([seenLook]), so
     * a stroke never paints over a ground that a line edit has since moved. Plain writes already reload theirs
     * ([lookWritten]); this catches the rest. Returns how many it reloaded.
     */
    fun reloadChangedLooks(): Int {
        val id = layerId ?: return 0
        if (staleDrawing() || media.asleep || id !in paint.layerIds()) return 0
        val changed = resident().keys.filterTo(HashSet()) { (paint.mediaTile(id, MEDIA_LOOK, it, plane) ?: NO_LOOK_SEEN) != seenLook[it] }
        if (changed.isNotEmpty()) lookWritten(id, plane, changed)
        return changed.size
    }
    private var lastActiveMs = 0L
    private val pendingStores = LinkedHashSet<String>()
    private var pendingRect: FloatArray? = null

    // ---- B3 steps 3-5: the water, tile by tile (MediaAtlasWater; the Lead's D1/D2) ----
    private val water = MediaAtlasWater()
    /**
     * L2, the water park (ATLAS_ROOM_20261023): a tile whose water still runs leaves the atlas into it, exactly, and comes
     * back exactly (the f16 stores lose its flow and round its state). Off until [MediaAtlasPark.units] > 0.
     */
    private var park: MediaWaterPark? = null
    /** The park's most units: the drawing's [MediaAtlasPark.units]; a preview's [MediaPreviewAtlas.PARK_UNITS]. */
    private val parkUnits: Int get() = if (preview) cc.joycreator.joybrush.core.media.MediaPreviewAtlas.PARK_UNITS else MediaAtlasPark.units
    /** Tile key -> its park unit, for tiles out of the atlas whose exact state waits in [park]. */
    private val parked = HashMap<Long, Int>()
    /** In a block step (P2): tiles out of the atlas whose block ran this step, their next half (current is in [parked]). */
    private val parkedNext = HashMap<Long, Int>()
    /** Ring-only copies are temporary reads; their canonical water state remains owned by the park. */
    private val borrowedBlockTiles = HashSet<Long>()
    private var loadingBorrowedBlockTile: Long? = null
    private data class ParkOwnership(
        val key: Long,
        val parked: Int?,
        val parkedNext: Int?,
        val borrowed: Boolean,
        val groundFromLook: Boolean,
    )
    private class ParkAdmission(
        val incoming: ParkOwnership,
        val victim: ParkOwnership?,
        val residencyBefore: Map<Long, Int>,
        val previousPark: MediaWaterPark?,
        val parkedTotalBefore: Int,
    ) {
        val takenUnits = ArrayList<Int>(2)
        val deferredUnits = ArrayList<Int>(2)
        var consumeOnCommit: Long? = null
        var createdPark: MediaWaterPark? = null
    }
    private var parkAdmission: ParkAdmission? = null
    /** This frame's water did not fit whole (park on): its job runs in blocks instead of being refused. */
    private var outOfCore = false
    /** The water's tiles this frame: what blocks own; the rest of its rectangle is dry and beyond its reach. */
    private var waterDomainKeys: Set<Long> = emptySet()
    /** Pages a block holds while its passes run, besides the frame's own [pinned]. */
    private val blockPinned = LinkedHashSet<MediaAtlasPage>()
    /** Tiles whose block has run in the step under way. */
    private val doneThisStep = HashSet<Long>()
    /** Blocks run, tiles moved in for them (bench). */
    var blocksRun = 0; private set
    /** What the water needs held (its tiles and their 8-neighbours, as last admitted): pinned before anything else loads. */
    private var waterHeld: Set<Long> = emptySet()
    /** This frame's own drawing (its passes' rects, where the brush put water): where the look is recomputed besides the water. */
    private val frameDirty = ArrayList<FloatArray>()
    /**
     * This frame's wet dabs, their own boxes: brush input not yet in the water changes only the colour under it (the look adds
     * it), not the paint's body, so its look needs no shading halo; the halo comes with the water's look once a step takes
     * it in. The whole halo round each frame's dabs and their water margin was 200-450 k px a frame (10-21, Note 9).
     */
    private val frameInput = ArrayList<FloatArray>()
    private var framesSinceQuery = 0
    /** Which tiles a water measurement speaks for, and where each was read (L2 B2: the same tiles whatever the atlas's size). */
    private val meter = MediaAtlasWaterMeter()
    /** Reads the measured tiles that are out of the atlas (parked, or in their stores); made when first needed. */
    private var meterGl: MediaWaterMeterGl? = null
    /** The tiles [meterGl] reads, in its order. */
    private var meterAway: List<Long> = emptyList()
    /** Quiet components dried in place, and drip tails dried and taken out of the water (D1, D2), since this atlas was made. */
    var settledComponents = 0; private set
    var drainedTails = 0; private set

    init {
        media.onNeed = { rect, reach -> need(rect, reach) }
        media.onNeedWater = { rect, reach -> needWater(rect, reach) }
        media.setResidency(emptyMap())   // free placement from now on: the engine has no window edge
    }

    private fun page(key: Long) = MediaAtlasPage(layerId!!, plane, key)
    private fun resident(): Map<Long, Int> = slots.residents().associate { it.page.tileKey to it.slot }
    /** L2 probe: every tile here, its slot and what the last measurement said of its water. */
    internal fun probeTiles(): Map<Long, Pair<Int, String>> =
        resident().mapValues { (k, s) -> s to (water.state(k)?.name ?: "none") + (if (k in water.paused) " paused" else "") }
    override fun heldKeys(): List<Long> = slots.residents().map { it.page.tileKey }

    // ---- SEL-i: realistic paint kept inside a paint selection ----
    /** The paint selection the passes keep to (layer px = document px on a media layer), or null: they paint freely. */
    var clip: cc.joycreator.joybrush.core.select.SelectionMask? = null; private set
    /** The selection's tiles, read once each (a tile is a 64 KB copy); absent = not read yet. */
    private val clipTiles = HashMap<Long, ByteArray?>()
    private fun cover(key: Long): ByteArray? = if (clipTiles.containsKey(key)) clipTiles[key] else clip?.tile(key).also { clipTiles[key] = it }
    /** True for a tile the selection covers none of while one is held: nothing the passes do may reach it. */
    private fun outsideClip(key: Long): Boolean = clip != null && cover(key) == null

    /**
     * Keeps the passes inside [mask] from now on (null: free again). The caller has settled water that ran under the last
     * one first (MediaCanvas.begin). Every resident slot learns its coverage now; a tile loaded later learns it in [loadSlot].
     */
    fun setClip(mask: cc.joycreator.joybrush.core.select.SelectionMask?) {
        if (mask === clip) return
        clip = mask
        clipTiles.clear()
        media.setClip(mask != null)
        if (mask != null) for (r in slots.residents()) media.fillSelect(r.slot, cover(r.page.tileKey))
    }
    /** Besides the tiles in slots: the one loading into the staging slot (not resident until committed), and the park's. */
    override fun keptForRoom(): Collection<Long> =
        heldKeys() + listOfNotNull(parkAdmission?.incoming?.key) + parked.keys + parkedNext.keys

    override fun touched(nowMs: Long) { lastActiveMs = nowMs }

    /** The drawing this atlas's state was loaded from: none of it is written back once another has opened. */
    private val drawing = DocumentStamp { paint.documentGeneration }

    /** Another drawing opened since this loaded ([DocumentStamp]): let everything go unwritten. True when it did. */
    private fun staleDrawing(): Boolean {
        if (layerId == null || !drawing.stale) return false
        android.util.Log.w("JoyBrushMedia", "another drawing opened under the live paint: let it go unwritten")
        forget()
        return true
    }

    override fun releaseIfIdle(nowMs: Long): Boolean {
        if (layerId == null || media.asleep || media.wetActive || paint.mediaStrokeInProgress) return false
        if (nowMs - lastActiveMs < MediaWindow.IDLE_MS) return false
        release()
        return true
    }

    override fun release() {
        if (layerId == null || staleDrawing()) return
        flush()
        try { layerId?.let(::publishParked) } catch (x: MediaRoomException) { android.util.Log.w(TAG, "parked water not kept: ${x.message}") }
        for (r in slots.residents()) if (r.dirty) writeBackSlot(r.slot, r.page.tileKey)
        pinned.clear(); admitted = false; slots.clear(); borrowedBlockTiles.clear(); media.setResidency(emptyMap()); media.waterPaused = emptySet()
        unpark()   // the water sleeps from its stores (as before the park)
        ranWet = false; leftWet.clear()
        resetWater()
        meterGl?.release(); meterGl = null
        media.sleep()
        layerId = null
    }

    override fun place(layer: String, plane: String?, docX: Double, docY: Double, resumeWater: Boolean) {
        staleDrawing()
        if (layerId != null && (layer != layerId || plane != this.plane)) release()
        if (layerId == null) {
            // Requirement 5 happens per tile as it loads (dropStalePayload in [loadSlot]).
            media.wake()
            drawing.stamp()
            layerId = layer; this.plane = plane
            groundFromLook.clear(); seenLook.clear()
        }
        // The tiles round the pen, so water lying there can run again ([wakeWater]) as it did in the window.
        resumeOnLoad = resumeWater
        val (lx, ly) = layerPx(docX, docY)
        val at = floatArrayOf(lx, ly, lx + 1f, ly + 1f)
        try {
            if (!preview) need(at, tile)
            else {
                // A preview's 10 slots (BUI-c, 12-10): the 3 x 3 ring beside running water's tiles (the marks' 9) was 12 areas
                // of 10, and hold threw, so the stage's test curve was refused at its start. This is only a cache: load what
                // fits beside what must stay (MediaAtlasPlacement.startLoad), never refuse; the frames' admission decides.
                val held = pinned.mapTo(HashSet()) { it.tileKey }
                if (media.wetActive) waterHeld.filterTo(held) { slots.resident(page(it)) != null }
                val ring = tilesOf(at, tile)
                val keys = MediaAtlasPlacement.startLoad(ring, tilesOf(at, 0), slots.capacity, held)
                if (keys.size < ring.size) android.util.Log.i(TAG, "settings preview: the stroke's start loads ${keys.size} of ${ring.size} areas beside ${held.size} held")
                if (keys.isNotEmpty() && !keys.all { page(it) in pinned }) hold(keys)
            }
        } finally { resumeOnLoad = true }
        // Loaded, not held: the first frame's admission decides what it needs (these tiles must not crowd it out).
        unpinAll()
    }

    /** Whether the atlas is on another layer, or another plane of it, now. */
    fun elsewhere(layer: String, plane: String?): Boolean = layerId != null && (layer != layerId || plane != this.plane)

    /**
     * EVD-l2: GL thread, between strokes. Loads up to [most] of [keys] (the view's tiles, middle first) that are not resident
     * yet, as a cache only: nothing is held, nothing is evicted for a guess, and a layer already placed is never swapped. The
     * stroke's own [place] and first frame then find them loaded. Returns how many loaded; -1 when nothing more will.
     */
    fun warm(layer: String, plane: String?, keys: List<Long>, most: Int): Int {
        staleDrawing()
        if (paint.mediaStrokeInProgress || media.wetActive || media.waterInBlocks || preview) return -1
        if (elsewhere(layer, plane)) return -1
        if (layerId == null) {
            media.wake()
            drawing.stamp()
            layerId = layer; this.plane = plane
            groundFromLook.clear(); seenLook.clear()
        }
        var n = 0
        try {
            for (k in keys) {
                if (n >= most) break
                if (slots.resident(page(k)) != null) continue
                if (slots.residents().size >= slots.capacity - WARM_FREE) return -1
                hold(listOf(k)); n++
            }
        } finally { unpinAll() }
        return if (n == 0) -1 else n
    }

    /** The atlas has no edge to keep a stroke inside: each frame is admitted whole instead ([admit]). */
    override fun follow(docRect: DoubleArray, penX: Double, penY: Double) {}

    /** This frame's look is drawn tile by tile after its passes (its paint and the look's whole ring did not fit at once). */
    private var lookInParts = false

    /** True between a frame's [admit] and its [flush]: every pass of the frame should find its tiles held already. */
    private var admitted = false
    /** Passes that asked past their frame's admission (a planning bug; the pass is still served if there is room). */
    var admissionMisses = 0; private set
    /** Tiles written back and let go to make room or at release (bench). */
    var writeBacks = 0; private set
    /** Tiles pushed out to make room (bench). */
    var evictions = 0; private set

    override fun admit(needs: List<MediaLayerEngine.Need>) = mediaTrace("JB.media.atlas.admit") { admitInner(needs) }
    private fun admitInner(needs: List<MediaLayerEngine.Need>) {
        if (staleDrawing() || layerId == null || needs.isEmpty()) return
        val now = nowMs()
        if (!media.wetActive && needs.none { it.water }) resetWater()
        outOfCore = false
        val keys = LinkedHashSet<Long>()
        frameDirty.clear()
        frameInput.clear()
        var box: FloatArray? = null
        var waterRect: FloatArray? = null
        for (n in needs) {
            if (n.water) { waterRect = n.rect; continue }
            keys += tilesOf(n.rect, n.reach)
            if (n.input && n.lookRect != null && media.waterBudget.isFinite()) frameInput += n.lookRect else frameDirty += n.rect
            box = union(box, n.rect)
            if (n.input) meter.brushed(tilesOf(n.rect, 0))
            if (n.input) water.touched(intArrayOf(floor(n.rect[0]).toInt(), floor(n.rect[1]).toInt(), ceil(n.rect[2]).toInt(), ceil(n.rect[3]).toInt()), now)
        }
        // The look at the frame's end ([writeLook]): the dirty area (inside these rects), its halo, whole pixels, its reach.
        val lookKeys = box?.let { tilesOf(it, lookHalo + 1 + MediaAtlasPlacement.LOOK_REACH) }.orEmpty()
        val paintKeys = LinkedHashSet(keys)
        keys += lookKeys
        waterHeld = if (waterRect != null) admitWater(waterRect, keys, box ?: waterRect, now) else emptySet()
        keys += waterHeld
        // Tiles taken out of the water (D2) and tiles set aside (D3) are walls to it and are not simulated.
        media.waterSkip = water.excluded.toSet() + water.setAside
        // Water in blocks needs its room for the blocks: the frame holds its paint alone and draws its look tile by tile after.
        lookInParts = outOfCore && lookKeys.isNotEmpty()
        if (lookInParts) { keys.clear(); keys += paintKeys }
        // A ring copy holds only what a block read: paint must land on the real tile, brought back from the park.
        for (key in keys) if (key in borrowedBlockTiles) dropBorrowedBlockTile(key)
        try { hold(keys) } catch (r: MediaRoomException) {
            // A frame whose paint fits but not with its look's whole shading ring (one palette-knife step: 20 areas of 18 on the
            // Note 9): the paint is held alone and the look is drawn afterwards tile by tile ([writeLook]), each part with its
            // own reads. Dry media only: running water must keep everything it reads at once.
            if (waterRect != null || media.wetActive || lookKeys.isEmpty()) throw r
            hold(paintKeys)
            lookInParts = true
        }
        admitted = true
    }

    /**
     * The water's part of a frame: only what holds water and what that water reads (MediaAtlasWater.mustStay), never the
     * whole simulated rectangle, so a long wet stroke moves on like a dry one. Short of room, D1 then D2 make it: whole quiet
     * components dry in place, farthest from the pen first; then the oldest drip loses its far end. Refused only when this
     * frame itself cannot fit.
     */
    private var lastSimLog = 0L
    private fun admitWater(waterRect: FloatArray, frame: Set<Long>, pen: FloatArray, now: Long): Set<Long> {
        val domain = tilesOf(waterRect, 0)
        val reads = tilesOf(waterRect, MediaAtlasPlacement.WET_REACH)
        for (k in domain) if (water.state(k) == null) water.entered(k, now, storedWater(k))
        val held = pinned.mapTo(HashSet()) { it.tileKey }
        val look = lookHalo + MediaAtlasPlacement.LOOK_REACH
        // While the pen paints, only the pools by it run; every other pool is set aside whole, kept as it is, and may leave the
        // atlas. With the pen up they run again, nearest first, as far as there is room (2026-10-21: the owner's crowded
        // drawing ran every pool on the page in every frame, and ran out of room).
        val (newlyPaused, _) = water.schedule(domain, reads, frame, held, painting = frame.isNotEmpty(), capacity = slots.capacity,
            penX = (pen[0] + pen[2]) / 2.0, penY = (pen[1] + pen[3]) / 2.0, lookReach = look, nowMs = now, aside = parkUnits <= 0)
        if (newlyPaused.isNotEmpty()) media.holdStill(newlyPaused.mapNotNull { k -> slots.resident(page(k))?.let { media.slotTexel(it.slot) } })
        media.waterPaused = water.paused.toSet()
        var must = water.mustStay(domain, reads, look)
        if (now - lastSimLog > 1000) {   // measurement (2026-10-20): what the water passes draw vs what the water needs
            lastSimLog = now
            android.util.Log.i(TAG, "water: ${domain.count { slots.resident(page(it)) != null }} resident tiles in its rectangle, ${water.mustStay(domain, reads, 0).size} hold water or are within its reach, ${must.size} kept with the look; " +
                "of the ${domain.count(water::holdsWater)} wet, ${water.stillCount(domain, now, 500)} still for 0.5 s, ${water.stillCount(domain, now, 2000)} for 2 s; ${water.paused.size} paused, ${water.setAside.size} set aside")
        }
        waterDomainKeys = water.mustStay(domain, reads, 0)
        if (MediaAtlasPlacement.waterFitsWhole(slots.capacity, frame, must, held)) return must
        // ATLAS_ROOM P2: with the park on, water too wide for the atlas (too many slots, or too far from the pen for one page
        // table: ATL-d) runs block by block (each block and its ring here in turn, the rest parked exactly) instead of drying
        // old water or refusing: slower when there is a lot of it, never refused.
        if (parkUnits > 0) {
            if (!outOfCore) android.util.Log.i(TAG, "water out of core: must stay ${must.size} + frame ${frame.size} of ${slots.capacity} slots" +
                (if (MediaAtlasPlacement.fits(slots.capacity, frame + must, held)) ", too far apart for one table" else "") + "; in blocks")
            outOfCore = true
            return emptySet()
        }
        val plan = water.plan(domain, reads, frame, held, slots.capacity, (pen[0] + pen[2]) / 2.0, (pen[1] + pen[3]) / 2.0, now, look)
            ?: run { android.util.Log.w(TAG, "water refused: frame ${frame.size}, water must stay ${must.size}, held ${held.size}, capacity ${slots.capacity}"); null }
            ?: throw MediaRoomException("This watercolour stroke reaches further than this phone can hold at once. " +
                "Paint a smaller area at a time.")
        for (a in plan) {
            // Every tile here holds water, so it is resident (water never leaves), and so are its neighbours (it reads them).
            val rects = a.keys.map(::tileRect)
            // Where their water was: the look changes only there (and its halo), and everything that reads is held.
            val wet = a.keys.mapNotNull { water.extent(it) }.map { e -> floatArrayOf(e[0].toFloat(), e[1].toFloat(), e[2].toFloat(), e[3].toFloat()) }
            // The tiles and everything their new look reads, here and held while it is drawn: a tail that came back into
            // the water may border a tile that left long ago (b3w, 2026-10-18: 86 px read from a tile not loaded).
            val brief = holdBriefly(a.keys + wet.flatMap { tilesOf(it, lookHalo + MediaAtlasPlacement.LOOK_REACH) },
                slots.residents().map { it.page.tileKey }.filter(water::holdsWater))
            dryTiles(rects)
            water.dried(a.keys, a.drain)
            pendingStores += media.takeDirtyStores()
            for (k in a.keys) slots.resident(page(k))?.let { slots.markDirty(it.page) }
            // Their look now, while everything it reads is still here: once dry they may leave this very frame.
            for (r in wet) writeLook(layerId!!, r, hold = false)
            for (p in brief) { if (slots.resident(p) != null) slots.unpin(p); pinned -= p }
            if (a.drain) {
                drainedTails++
                android.util.Log.i(TAG, "watercolour: a drip's tail dried where it lay to make room (${a.keys.size} area)")
            } else settledComponents++
        }
        must = water.mustStay(domain, reads, look)
        return must
    }

    private fun nowMs(): Long = MediaSimClock.nanoTime() / 1_000_000

    private fun storedWater(key: Long): Boolean = paint.mediaTile(layerId!!, "w0", key, plane) != null

    private fun resetWater() {
        water.reset(); waterHeld = emptySet(); media.waterSkip = emptySet(); media.waterPaused = emptySet(); framesSinceQuery = 0
        meter.reset(); meterGl?.drop(); meterAway = emptyList()
    }

    /** The water passes' ask: after admission it is held by the water's rules; outside a frame (the Dry button), the same rules. */
    private fun needWater(rect: FloatArray, reach: Int) {
        if (layerId == null || admitted) return
        val now = nowMs()
        val domain = tilesOf(rect, 0)
        for (k in domain) if (water.state(k) == null) water.entered(k, now, storedWater(k))
        waterHeld = water.mustStay(domain, tilesOf(rect, reach), lookHalo + MediaAtlasPlacement.LOOK_REACH)
        hold(waterHeld)
    }

    /** Takes in a finished measurement and starts the next one every [QUERY_FRAMES] frames while water runs. */
    private fun measureWater() {
        media.takeWaterActivity()?.let { a ->
            val asked = meter.take()
            val away = if (meterAway.isEmpty()) null else meterGl?.take()
            applyActivity(a, asked, away)
            meterAway = emptyList()
        }
        if (++framesSinceQuery >= QUERY_FRAMES && !meter.waiting && media.requestWaterActivity()) {
            // The tiles the water's rules need (what runs, and what it may run into), wherever each is: a squeezed atlas
            // measures the same tiles as a roomy one (L2 B2), the ones out of the atlas from their park unit or their stores.
            val asked = meter.request(waterDomainKeys, resident(), parked)
            val items = ArrayList<MediaWaterMeterGl.Item>()
            val away = ArrayList<Long>()
            val cells = MediaAtlasDraw.SIDE / media.waterCell
            for ((key, src) in asked) {
                when (src) {
                    is MediaAtlasWaterMeter.Source.Slot -> continue
                    is MediaAtlasWaterMeter.Source.Park -> {
                        val (ux, uy) = park!!.texel(src.unit)
                        items += MediaWaterMeterGl.Item(park!!.texture(src.unit, WaterParkPlan.Plane.W0), ux / media.waterCell, uy / media.waterCell, cells, linear = false)
                    }
                    MediaAtlasWaterMeter.Source.Stores -> {
                        // No stored water: it reads as none, as it would in a slot ([applyActivity]).
                        val w0 = paint.mediaTile(layerId!!, "w0", key, plane) ?: continue
                        items += MediaWaterMeterGl.Item(w0, 0, 0, Tiles.SIZE, linear = media.waterCell > 1)
                    }
                }
                away += key
            }
            if (items.isNotEmpty()) (meterGl ?: MediaWaterMeterGl(media).also { meterGl = it }).request(items)
            meterAway = away
            framesSinceQuery = 0
        }
    }

    /**
     * A finished measurement into the water's ledger: [a] the atlas's own reading, [away] what [meterGl] read for [meterAway].
     * A tile read out of the atlas with no stored water reads as none.
     */
    private fun applyActivity(a: FloatArray, asked: Map<Long, MediaAtlasWaterMeter.Source>, away: FloatArray?) {
        val now = nowMs()
        val perRow = media.textureWidth / 16   // the measurement's rows: one value per 16 px of the atlas's width
        val awayAt = meterAway.withIndex().associate { (i, k) -> k to i }
        val none = FloatArray(4)
        for ((key, src) in asked) {
            if (src is MediaAtlasWaterMeter.Source.Slot) {
                val (ax, ay) = media.slotTexel(src.slot)
                MediaAtlasWaterMeter.observe(water, key, a, { i, j -> ((ay / 16 + j) * perRow + ax / 16 + i) * 4 }, now, WET_MIN_MM, FLOW_EPS)
                continue
            }
            val item = awayAt[key]
            if (item == null) { MediaAtlasWaterMeter.observe(water, key, none, { _, _ -> 0 }, now, WET_MIN_MM, FLOW_EPS); continue }
            // The GPU did not answer for the tiles out of the atlas: they keep their last measurement.
            val r = away ?: continue
            val gl = meterGl ?: continue
            MediaAtlasWaterMeter.observe(water, key, r, { i, j -> gl.offset(item, i, j) }, now, WET_MIN_MM, FLOW_EPS)
        }
    }

    private fun layerPx(x: Double, y: Double): Pair<Float, Float> = media.toLayerPx(x, y)

    /**
     * The residency rule ([MediaLayerEngine.onNeed]): every tile [rect] (layer px) dilated by [reach] touches is resident and
     * held for this frame. After [admit] that is already true for every pass of the frame (the fast path); a pass asking
     * past its admission is counted and served if it fits, else refused before it draws.
     */
    private fun need(rect: FloatArray, reach: Int) {
        if (layerId == null) return
        val keys = tilesOf(rect, reach)
        if (keys.all { page(it) in pinned }) return
        if (admitted) {
            admissionMisses++
            android.util.Log.w(TAG, "a pass asked past its frame's admission (${keys.size} areas)")
        }
        hold(keys)
    }

    private fun tilesOf(r: FloatArray, reach: Int): List<Long> =
        MediaAtlasPlacement.tiles(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toDouble(), reach)

    /**
     * Makes [keys] resident and held until [flush], atomically: first counts them with every tile that must stay (this
     * frame's, and what running water holds and reads) against the slots, and only then loads. Room
     * comes from writing back the least recently used unpinned tiles (A1's [MediaAtlasResidency]): a stroke moves on over
     * any number of tiles, and is only refused when ONE frame needs more than the atlas holds.
     */
    private fun hold(keys: Collection<Long>) {
        val wanted = keys.toSet()
        // Running water keeps what it holds and reads (MediaAtlasWater.mustStay, as last admitted); nothing else is held for it.
        if (media.wetActive) for (k in waterHeld) {
            val p = page(k)
            if (slots.resident(p) != null && p !in pinned) { slots.pin(p); pinned += p }
        }
        val held = pinned.mapTo(HashSet()) { it.tileKey }
        if (!MediaAtlasPlacement.fits(slots.capacity, wanted, held)) {
            throw MediaRoomException("This pencil, watercolour or oil stroke reaches further than this phone can hold at once " +
                "(${(wanted + held).size} areas of ${slots.capacity}). Paint a smaller area at a time.")
        }
        letGoFar(wanted)
        // Hold what is here first: loading the rest writes back and evicts whatever is not held.
        for (key in wanted) {
            val p = page(key)
            if (slots.resident(p) != null) { slots.touch(p); if (p !in pinned) { slots.pin(p); pinned += p } }
        }
        var loaded = false
        for (key in wanted) {
            val p = page(key)
            if (slots.resident(p) != null) continue
            residency.ensure(p) ?: throw MediaRoomException("There is no room for more pencil, watercolour or oil here right now.")
            slots.pin(p); pinned += p; loaded = true
        }
        if (loaded) media.setResidency(resident())
    }

    /** Tiles written back and let go because they lay too far from the pen for one page table (bench). */
    var farLetGo = 0; private set

    /**
     * Before [wanted] loads: resident tiles nobody holds that lie too far from it for one page table are written back and let
     * go, the farthest first ([MediaAtlasPlacement.farToLetGo]). They were only cached. Without this a small mark far from
     * old paint failed its frame ("resident tiles spread over too large a table") with most of the atlas free.
     */
    private fun letGoFar(wanted: Set<Long>) {
        val here = slots.residents()
        val must = wanted + here.filter { it.pins > 0 }.map { it.page.tileKey }
        val loose = here.filter { it.pins == 0 && it.page.tileKey !in wanted }
        val far = MediaAtlasPlacement.farToLetGo(must, loose.map { it.page.tileKey })
            ?: throw MediaRoomException("This stroke is too far from paint that is still wet to be painted in one go. Let the wet paint settle, then paint here.")
        if (far.isEmpty()) return
        val gone = far.toSet()
        for (r in loose) if (r.page.tileKey in gone) letGo(r)
        farLetGo += far.size
        media.setResidency(resident())
        android.util.Log.i(TAG, "${far.size} cached areas far from the pen let go to keep one page table")
    }

    /** One resident tile nobody holds leaves, as when its slot is given to another: live water to the park, pending paint to the stores. */
    private fun letGo(r: MediaAtlasSlots.Resident) {
        val key = r.page.tileKey
        if (key in borrowedBlockTiles) { dropBorrowedBlockTile(key); return }
        backing.evicted(r.slot, r.page)
        if (r.dirty) backing.writeBack(r.slot, r.page)
        slots.remove(r.page)
    }

    /** Cached tiles handed back because the drawing's media room was tight (bench). */
    var yielded = 0; private set

    /**
     * The drawing's media room is nearly full ([GlPaintEngine.mediaRoomTight]): the tiles this atlas only caches (not held by
     * the frame, no water) are written back and let go, oldest first, a few a frame. Out of the atlas they are ordinary old
     * paint, which may set to make room ([cc.joycreator.joybrush.core.media.MediaRoom]); in it they are kept from setting, and
     * a room smaller than the atlas's cache had nothing to set at all (Note 9, 24 MB bench room, 2026-11-10: 24 of 40 strokes
     * refused). A tile the pen comes back to is simply loaded again.
     */
    private fun yieldForRoom() {
        // What this frame's stores are about to add (tiles new to the layer): a frame that needs more than the room's slack at
        // once was refused the first time the room filled, before anything had been handed back (Note 9, 2026-11-10).
        val id = layerId ?: return
        val coming = pendingRect?.let { rect ->
            val keys = keysIn(rect).filter { slots.resident(page(it)) != null && it !in borrowedBlockTiles }
            paint.mediaNewBytes(id, keys, pendingStores.filter { it !in MediaStores.WATER || media.wetActive }, plane) +
                paint.mediaNewBytes(id, keys.filter { it in groundFromLook }, listOf(MediaStores.GROUND), plane)
        } ?: 0L
        if (!paint.mediaRoomTight(coming)) return
        val loose = slots.residents().filter { it.pins == 0 && it.page.tileKey !in borrowedBlockTiles && !water.holdsWater(it.page.tileKey) }
        if (loose.isEmpty()) return
        // A big need takes everything that is only cached; the usual trickle is a few tiles a frame.
        val most = if (coming > paint.mediaRoomSlack()) loose.size else YIELD_PER_FRAME
        var n = 0
        try { for (r in loose) { if (n >= most) break; letGo(r); n++ } }
        catch (x: MediaRoomException) { android.util.Log.w(TAG, "a cached tile could not be written back to make room: ${x.message}") }
        if (n > 0) { yielded += n; media.setResidency(resident()) }
    }

    /**
     * Loads and pins [keys] for a moment (a draining tail's look); returns what it pinned, to let go after. Nothing in
     * [keep] (the tiles holding water) may be evicted to make room: its flow is not stored, so a water tile pushed out
     * mid-frame would come back without it, and rounded to half floats (b3w). None loaded if they cannot fit beside it.
     */
    private fun holdBriefly(keys: Collection<Long>, keep: Collection<Long>): List<MediaAtlasPage> {
        val wanted = keys.toSet()
        if (!MediaAtlasPlacement.fits(slots.capacity, wanted + keep.filter { slots.resident(page(it)) != null }, pinned.mapTo(HashSet()) { it.tileKey })) {
            android.util.Log.w(TAG, "a draining tail's look and its reads do not fit (${wanted.size} areas): drawn with what is here")
            return emptyList()
        }
        val added = ArrayList<MediaAtlasPage>()
        // What must stay is pinned while the rest loads, then let go with the rest (the frame's own hold pins it again).
        for (key in keep) { val p = page(key); if (p !in pinned && slots.resident(p) != null) { slots.pin(p); pinned += p; added += p } }
        var loaded = false
        for (key in wanted) {
            val p = page(key)
            if (p in pinned) continue
            if (slots.resident(p) != null) slots.touch(p)
            else { residency.ensure(p) ?: continue; loaded = true }
            slots.pin(p); pinned += p; added += p
        }
        if (loaded) media.setResidency(resident())
        return added
    }

    private fun unpinAll() {
        for (p in pinned) if (slots.resident(p) != null) slots.unpin(p)
        pinned.clear()
    }

    private val residency by lazy { MediaAtlasResidency(slots, backing) }
    private val backing = object : MediaAtlasBacking {
        override fun beginAdmission(page: MediaAtlasPage, victim: MediaAtlasSlots.Resident?) = beginParkAdmission(page.tileKey, victim?.page?.tileKey)
        override fun load(slot: Int, page: MediaAtlasPage) = mediaTrace("JB.media.atlas.load") { loadSlot(slot, page.tileKey) }
        override fun writeBack(slot: Int, page: MediaAtlasPage) = mediaTrace("JB.media.atlas.writeBack") {
            writeBacks++
            writeBackSlot(slot, page.tileKey)
            borrowedBlockTiles.remove(page.tileKey)
            dropFromTable(page.tileKey)
        }
        override fun evicted(slot: Int, page: MediaAtlasPage) {
            evictions++
            if (media.wetActive && page.tileKey !in borrowedBlockTiles) leftWet += page.tileKey
            parkIfLive(slot, page.tileKey)
        }
        override fun prepareCommitAdmission(page: MediaAtlasPage, victim: MediaAtlasSlots.Resident?) = prepareParkAdmissionCommit()
        override fun commitAdmission(page: MediaAtlasPage, victim: MediaAtlasSlots.Resident?) = commitParkAdmission()
        override fun rollbackAdmission(page: MediaAtlasPage, victim: MediaAtlasSlots.Resident?) = rollbackParkAdmission()
    }

    /** One tile into [slot]: its payload, its look and its ground (its `g`, or its look when it has no payload), its paper. */
    private fun loadSlot(slot: Int, key: Long) {
        val id = layerId!!
        stats?.let { if (it.recording) it.mediaWindowLoads++ }
        paint.dropStalePayload(id, listOf(key), plane)
        val (ax, ay) = media.slotTexel(slot)
        media.clearSlot(ax, ay)
        if (clip != null) media.fillSelect(slot, cover(key))
        var wetHere = false
        for (store in MediaStores.PAYLOAD) {
            val src = paint.mediaTile(id, store, key, plane) ?: continue
            if (store == "w0") wetHere = true
            media.loadStoreTile(store, src, ax, ay)
        }
        val look = paint.mediaTile(id, MEDIA_LOOK, key, plane)
        seenLook[key] = look ?: NO_LOOK_SEEN
        look?.let { media.blit(it, 0, 0, tile, tile, media.lookTexture(), ax, ay, ax + tile, ay + tile) }
        groundFromLook.remove(key)
        if (look != null && !paint.hasPayload(id, key, plane)) {
            media.blit(look, 0, 0, tile, tile, media.groundTexture(), ax, ay, ax + tile, ay + tile)
            groundFromLook.add(key)
        }
        // The table must hold the new tile before its paper is baked through it.
        val table = resident().toMutableMap().also { it[key] = slot }
        mediaTrace("JB.media.atlas.table") { media.setResidency(table) }
        // Parked water comes back exactly, over what the stores just loaded (their f16 copy, no flow). Inside a block step
        // (nothing may finish the job) into the current half and the other: the stores' paint first in both halves too.
        if (media.waterInBlocks) {
            media.mirrorPaint(slot)
            if (loadingBorrowedBlockTile == key) {
                borrowedBlockTiles += key
                parked[key]?.let { unit -> mediaTrace("JB.media.park.ring") { media.loadHalf(park!!, unit, slot, both = false, ringOnly = true) } }
            } else if (parkAdmission != null) {
                parkAdmission!!.consumeOnCommit = key
                parked[key]?.let { unit -> mediaTrace("JB.media.park.in") { media.loadHalf(park!!, unit, slot, both = true, ringOnly = false) } }
                parkedNext[key]?.let { unit -> mediaTrace("JB.media.park.next.in") { media.loadHalf(park!!, unit, slot, both = false, ringOnly = false, asNext = true) } }
            } else {
                parked.remove(key)?.let { unit -> mediaTrace("JB.media.park.in") { media.loadHalf(park!!, unit, slot, both = true, ringOnly = false) }; park!!.give(unit) }
                parkedNext.remove(key)?.let { unit -> mediaTrace("JB.media.park.next.in") { media.loadHalf(park!!, unit, slot, both = false, ringOnly = false, asNext = true) }; park!!.give(unit) }
            }
        } else if (parkAdmission != null) {
            parkAdmission!!.consumeOnCommit = key
            parked[key]?.let { unit -> mediaTrace("JB.media.park.in") { media.unparkSlot(park!!, unit, slot) } }
        } else parked.remove(key)?.let { unit -> mediaTrace("JB.media.park.in") { media.unparkSlot(park!!, unit, slot) }; park!!.give(unit) }
        mediaTrace("JB.media.atlas.bake") { media.bakeTile(key, paint.mediaPaper()) }
        if (wetHere && resumeOnLoad && water.startsAgain(key, media.wetActive)) media.resumeWater(tileRect(key))
    }

    private fun tileRect(key: Long) = floatArrayOf((Tiles.tx(key) * tile).toFloat(), (Tiles.ty(key) * tile).toFloat(),
        ((Tiles.tx(key) + 1) * tile).toFloat(), ((Tiles.ty(key) + 1) * tile).toFloat())

    private fun dropFromTable(key: Long) { media.setResidency(resident().filterKeys { it != key }) }

    private fun beginParkAdmission(incoming: Long, victim: Long?) {
        check(parkAdmission == null) { "atlas park admission is already active" }
        fun snapshot(key: Long) = ParkOwnership(key, parked[key], parkedNext[key], key in borrowedBlockTiles, key in groundFromLook)
        parkAdmission = ParkAdmission(
            incoming = snapshot(incoming),
            victim = victim?.let(::snapshot),
            residencyBefore = resident(),
            previousPark = park,
            parkedTotalBefore = parkedTotal,
        )
    }

    /** Commit consumed incoming park units and old units replaced by this victim, after slot publication. */
    private fun commitParkAdmission() {
        val a = checkNotNull(parkAdmission) { "atlas park admission is missing" }
        val p = park
        val consume = a.consumeOnCommit
        if (consume != null && p != null) {
            parked.remove(consume)?.let(p::give)
            parkedNext.remove(consume)?.let(p::give)
        }
        if (p != null) {
            var i = 0
            while (i < a.deferredUnits.size) { p.give(a.deferredUnits[i]); i++ }
        }
        a.takenUnits.clear()
        parkAdmission = null
    }

    /** Do allocation and ownership checks before MediaAtlasSlots publishes the incoming page. */
    private fun prepareParkAdmissionCommit() {
        val a = checkNotNull(parkAdmission) { "atlas park admission is missing" }
        val key = a.consumeOnCommit
        val current = key?.let { parked[it] }
        val next = key?.let { parkedNext[it] }
        val count = (if (current != null) 1 else 0) + (if (next != null) 1 else 0) + a.deferredUnits.size
        if (count == 0) return
        val release = IntArray(count)
        var at = 0
        if (current != null) release[at++] = current
        if (next != null) release[at++] = next
        var d = 0
        while (d < a.deferredUnits.size) { release[at++] = a.deferredUnits[d++] }
        val pool = checkNotNull(park) { "parked units have no pool" }
        for (i in 0 until count) {
            pool.checkCanGive(release[i])
            for (j in 0 until i) check(release[j] != release[i]) { "park unit ${release[i]} would be released twice" }
        }
    }

    /** Restore park ownership and the pre-admission texture table; never publishes failed staging pixels. */
    private fun rollbackParkAdmission() {
        val a = checkNotNull(parkAdmission) { "atlas park admission is missing" }
        var cleanupFailure: Throwable? = null
        fun attempt(block: () -> Unit) {
            try { block() } catch (failure: Throwable) {
                val first = cleanupFailure
                if (first == null) cleanupFailure = failure else if (first !== failure) first.addSuppressed(failure)
            }
        }
        try {
            fun restore(o: ParkOwnership) {
                parked.remove(o.key); o.parked?.let { parked[o.key] = it }
                parkedNext.remove(o.key); o.parkedNext?.let { parkedNext[o.key] = it }
                borrowedBlockTiles.remove(o.key); if (o.borrowed) borrowedBlockTiles += o.key
                groundFromLook.remove(o.key); if (o.groundFromLook) groundFromLook += o.key
            }
            restore(a.incoming); a.victim?.let(::restore)
            park = a.previousPark
            parkedTotal = a.parkedTotalBefore
            attempt { media.setResidency(a.residencyBefore) }
            val pool = a.createdPark ?: a.previousPark
            if (pool != null) {
                var i = 0
                while (i < a.takenUnits.size) { val unit = a.takenUnits[i++]; attempt { pool.give(unit) } }
            }
            a.takenUnits.clear()
            a.createdPark?.let { attempt { it.release() } }
        } finally {
            parkAdmission = null
        }
        cleanupFailure?.let { throw it }
    }

    private fun takeParkUnit(pool: MediaWaterPark): Int? = pool.take()?.also { parkAdmission?.takenUnits?.add(it) }

    private fun giveParkUnit(pool: MediaWaterPark, unit: Int) {
        val a = parkAdmission
        if (a == null) pool.give(unit)
        else if (a.takenUnits.remove(unit)) pool.give(unit)
        else a.deferredUnits += unit
    }

    /**
     * A tile leaving while its water still runs (a pool set aside, then pushed out for room) waits in the park, exactly; its
     * stores are written back as well (undo and saving read those). Not with brush input waiting there (the park holds none),
     * nor when the park is off or full: then it leaves as before, through its stores.
     */
    private fun parkIfLive(slot: Int, key: Long) {
        val leave = MediaAtlasLeave
        if (key in borrowedBlockTiles) { leave.borrowed++; return }
        val units = parkUnits
        if (units <= 0 || !media.wetActive || !media.hasWaterTextures) { leave.noWater++; return }
        if (media.inputPendingIn(key)) { leave.inputPending++; return }
        val inBlocks = media.waterInBlocks
        // In a block step every tile the water owns carries the step's state; outside one, live water only (L2 probe: every
        // tile, when [MediaAtlasLeave.parkAll] asks, so none leaves through its f16 stores while water runs).
        if (if (inBlocks) key !in waterDomainKeys else !(leave.parkAll || water.holdsWater(key))) { leave.notLive++; return }
        val p = park ?: MediaWaterPark(media.waterCell, units).also { park = it; parkAdmission?.createdPark = it }
        media.copyFailed()   // what an earlier pass left is not these copies'
        val unit = takeParkUnit(p) ?: run {
            leave.parkFull++
            android.util.Log.w(TAG, "water park full (${p.capacity} tiles): a running tile leaves through its stores")
            keepNextInStores(slot, key)
            return
        }
        if (inBlocks) {
            // Inside the job (nothing may finish it): its current half, and its next half if its block has run this step.
            mediaTrace("JB.media.park.out") { media.parkHalf(slot, p, unit, next = false) }
            if (key in doneThisStep) {
                val n = takeParkUnit(p) ?: run {
                    giveParkUnit(p, unit)
                    leave.parkFull++
                    android.util.Log.w(TAG, "water park full mid-step")
                    keepNextInStores(slot, key)
                    return
                }
                media.parkHalf(slot, p, n, next = true)
                parkedNext.put(key, n)?.let { giveParkUnit(p, it) }
            }
        } else mediaTrace("JB.media.park.out") { media.parkSlot(key, slot, p, unit) }
        if (media.copyFailed()) {
            // The slot still holds the only true copy, so it does not go to the park: a tile left with a bad copy would be lost.
            android.util.Log.e(TAG, "a tile's copy into the park failed: it leaves through its stores")
            giveParkUnit(p, unit)
            parkedNext.remove(key)?.let { giveParkUnit(p, it) }
            keepNextInStores(slot, key)
            return
        }
        parked.put(key, unit)?.let { giveParkUnit(p, it) }
        parkedTotal++
        leave.parked++
    }

    /**
     * A tile whose block has run this step, leaving with no room in the park: its stores take the half the step wrote. Written
     * back as it was, its new state would be gone at the step's flip: a step of paint and water that had already run.
     */
    private fun keepNextInStores(slot: Int, key: Long) {
        if (!media.waterInBlocks || key !in doneThisStep) return
        val id = layerId ?: return
        val stores = listOf("p0", "p1", "w0", "w1")
        val targets = paint.writableMediaTiles(id, listOf(key), stores, plane)
        val (ax, ay) = media.slotTexel(slot)
        for (store in stores) media.writeNextStoreTile(store, targets.getValue(store).getValue(key), ax, ay)
    }

    /** Parked tiles a step has moved on since their stores were written. */
    private val parkedMoved = HashSet<Long>()

    /**
     * What ran in the park reaches the stores: they, not the park, are what saving, undo and the next stroke read, and letting
     * the park go dropped every step those tiles had run. Back in a slot, a tile goes out with the rest of the frame's writes.
     */
    private fun publishParked(id: String, dried: Boolean = false) {
        val p = park
        if (p == null || parkedMoved.isEmpty()) return
        // Dried water reaches no store: what a parked tile still holds of it is only the last damp the drying left there.
        // Water that merely stopped (an undo, the atlas let go) is kept.
        val stores = if (dried) MediaStores.ALL - MediaStores.WATER.toSet() else MediaStores.ALL
        val away = parkedMoved.filter { key -> key in parked && slots.resident(page(key)) == null }
        for (key in parkedMoved) slots.resident(page(key))?.let { r ->
            slots.markDirty(r.page)
            pendingRect = union(pendingRect, tileRect(key))
            pendingStores.addAll(stores)
        }
        parkedMoved.clear()
        if (away.isEmpty()) return
        val targets = try { paint.writableMediaTiles(id, away, stores, plane) } catch (x: MediaRoomException) {
            // No room for these: the looks stand instead of stores that are behind them, and the refusal is said as usual.
            paint.distrustLooks(id, away, plane)
            throw x
        }
        for (key in away) for (store in stores) media.parkToStore(p, parked.getValue(key), store, targets.getValue(store).getValue(key))
    }

    /**
     * The atlas as a block host (ATLAS_ROOM P2): a job whose water did not fit this frame ([outOfCore]) runs block by block,
     * each block's tiles and their ring brought in (from the park, or their stores) and held while its passes run.
     */
    private val blocks = object : WaterBlockHost {
        override fun fitsWhole(cells: IntArray, skip: Set<Long>): Boolean = !outOfCore
        override fun dry(cells: IntArray): Set<Long> {
            val all = MediaAtlasPlacement.tiles(cells[0].toDouble(), cells[1].toDouble(), cells[2].toDouble(), cells[3].toDouble(), 0)
            return all.filterTo(HashSet()) { it !in waterDomainKeys }
        }
        override fun enter(block: cc.joycreator.joybrush.core.media.WaterBlocks.Block, k: Int) {
            blocksRun++
            val need = (block.own + block.ring).toSet()
            // Brush input not yet in the water never leaves (the park holds none).
            var inputHeld = 0
            for (r in slots.residents()) if (r.page.tileKey !in borrowedBlockTiles && media.inputPendingIn(r.page.tileKey)) { pinBlock(r.page); inputHeld++ }
            // The frame's paint passes are done by now: its tiles may leave (dirty, so written back); only waiting input stays.
            if (!MediaAtlasPlacement.fits(slots.capacity, need, (pinned + blockPinned).mapTo(HashSet()) { it.tileKey })) unpinAll()
            val held = (pinned + blockPinned).mapTo(HashSet()) { it.tileKey }
            if (!MediaAtlasPlacement.fits(slots.capacity, need, held))
                throw MediaRoomException("A block of water and its ring do not fit beside what the frame holds (${need.size} areas of " +
                    "${slots.capacity}; held ${held.size}: frame ${pinned.size}, brush input waiting $inputHeld, overlap ${need.count { it in held }}).")
            // A prior ring visit supplied read-only planes. Promotion needs canonical parked halves, not that partial copy.
            for (key in block.own) if (key in borrowedBlockTiles) dropBorrowedBlockTile(key)
            for (key in need) {
                val p = page(key)
                if (slots.resident(p) == null) {
                    resumeOnLoad = false
                    loadingBorrowedBlockTile = key.takeIf { it !in block.own }
                    try { residency.ensure(p) ?: throw MediaRoomException("There is no room for this water's block right now.") } finally {
                        loadingBorrowedBlockTile = null
                        resumeOnLoad = true
                    }
                    media.setResidency(resident())
                } else slots.touch(p)
                pinBlock(p)
            }
            // The look of the block's own tiles, now that they and what their look reads are here: the last finished step.
            layerId?.let { id -> writeLookOnce(id, emptyList(), block.own.map(::tileRect)) }
        }
        override fun leave(block: cc.joycreator.joybrush.core.media.WaterBlocks.Block, k: Int) {
            doneThisStep += block.own
            for (key in block.own) slots.resident(page(key))?.let { slots.markDirty(it.page) }
            unpinBlocks()
        }
        override fun stepDone(k: Int) {
            val p = park
            dropBorrowedBlockTiles()
            for ((t, u) in parkedNext) { val old = parked.put(t, u); if (old != null && p != null) p.give(old); parkedMoved += t }
            parkedNext.clear(); doneThisStep.clear()
        }
        override fun jobDone() {
            unpinBlocks()
            dropBorrowedBlockTiles()
            val p = park
            if (p != null) for (u in parkedNext.values) p.give(u)
            parkedNext.clear(); doneThisStep.clear()
        }
    }

    init { media.blockHost = blocks }   // after [blocks] is made (initialisers run in order)

    private fun pinBlock(p: MediaAtlasPage) {
        if (p in pinned || p in blockPinned || slots.resident(p) == null) return
        slots.pin(p); blockPinned += p
    }

    private fun unpinBlocks() {
        for (p in blockPinned) if (slots.resident(p) != null) slots.unpin(p)
        blockPinned.clear()
    }

    /** Discard borrowed atlas copies without touching their canonical parked current half. */
    private fun dropBorrowedBlockTiles() {
        for (key in borrowedBlockTiles.toList()) dropBorrowedBlockTile(key)
        borrowedBlockTiles.clear()
    }

    private fun dropBorrowedBlockTile(key: Long) {
        val resident = slots.resident(page(key))
        if (resident != null) check(resident.pins == 0) { "a borrowed block tile is still pinned" }
        borrowedBlockTiles.remove(key)
        if (resident == null) return
        // Dirty-region accounting can include a ring tile, but its borrowed planes are incomplete and must never be saved.
        if (resident.dirty) slots.clean(resident.page)
        // remove() has no backing write; the park remains the canonical water owner.
        slots.remove(resident.page)
        dropFromTable(key)
    }

    /** Parked state that no longer matches the stores (an undo, a look written from outside, the layer let go): forgotten. */
    private fun unpark(keys: Collection<Long>? = null) {
        val p = park
        val drop = keys?.toList() ?: (parked.keys + parkedNext.keys + borrowedBlockTiles).toSet().toList()
        parkedMoved.removeAll(drop.toSet())
        for (k in drop) {
            if (p != null) { parked.remove(k)?.let(p::give); parkedNext.remove(k)?.let(p::give) }
            if (k in borrowedBlockTiles) dropBorrowedBlockTile(k)
        }
        if (p != null && parked.isEmpty() && parkedNext.isEmpty()) { p.release(); park = null }
    }

    /** Tiles that went into the park since this atlas was made (bench). */
    var parkedTotal = 0; private set

    /** An evicted or released tile's pending stores (and its first ground) into the layer: copy-on-write, as [flush] does. */
    private fun writeBackSlot(slot: Int, key: Long) {
        if (key in borrowedBlockTiles) return
        // SEL-i: a tile the selection does not reach holds exactly what its stores hold: nothing to write, no step to join.
        if (outsideClip(key)) return
        val id = layerId ?: return
        val stores = pendingStores.filter { it !in MediaStores.WATER || media.wetActive }
        if (stores.isEmpty()) return
        val (ax, ay) = media.slotTexel(slot)
        val targets = paint.writableMediaTiles(id, listOf(key), stores, plane)
        for (store in stores) {
            media.writeStoreTile(store, targets.getValue(store).getValue(key), ax, ay)
        }
        if (key in groundFromLook) {
            val g = paint.writableMediaTiles(id, listOf(key), listOf(MediaStores.GROUND), plane).getValue(MediaStores.GROUND).getValue(key)
            media.blit(media.groundTexture(), ax, ay, ax + tile, ay + tile, g, 0, 0, tile, tile)
            groundFromLook.remove(key)
        }
    }

    // ---- the frame boundary (as MediaWindow.flush: the look every frame, the stores at the stroke's end) ----
    override fun flush(stores: Boolean) {
        val id = layerId ?: return
        if (staleDrawing()) return
        if (id !in paint.layerIds()) { forget(); return }
        if (dryPending && !paint.mediaStrokeInProgress) { dryPending = false; dropWater(id) }
        val rect = media.takeDirty()
        pendingStores += media.takeDirtyStores()
        if (rect != null) {
            pendingRect = union(pendingRect, rect)
            for (key in keysIn(rect)) slots.resident(page(key))?.let { slots.markDirty(it.page) }
        }
        if (media.wetActive) ranWet = true else if (ranWet) { ranWet = false; waterDried(id) }
        if (admitted && media.wetActive) {
            // The water's rectangle is mostly tiles that did not change (dry, maybe not even here): the look is redone
            // where the frame drew and where water lies (its extent), whose every read is held (MediaAtlasWater.mustStay).
            // Redoing still water's look only a few tiles a frame (10-21 night) left tiles showing different moments side by
            // side for many frames: a straight edge on screen. No tile-shaped decisions on water.
            // Water jobs (WATER_JOBS_20261021): the frame's own drawing at once (the look adds the brush input not yet in the
            // water, so a mark shows the frame it is drawn); the water's look each time a step has finished, drawn part by
            // part within the frame's [lookBudget] and copied out to the layer all at once.
            if (frameDirty.isNotEmpty() || frameInput.isNotEmpty()) writeLookOnce(id, frameDirty, frameInput)
            if (media.waterSteps != lookedSteps) {
                lookedSteps = media.waterSteps
                if (lookTodo.isEmpty() && lookDrawn.isEmpty()) startWaterLook() else lookAgain = true
            }
            advanceWaterLook(id, lookBudget)
        } else {
            if (lookTodo.isNotEmpty() || lookDrawn.isNotEmpty()) advanceWaterLook(id, Double.POSITIVE_INFINITY)
            if (rect != null) writeLook(id, rect)
        }
        if (media.wetActive) measureWater() else if (meter.waiting || framesSinceQuery != 0) resetWater()
        if (MediaAtlasDropDry.on && media.wetActive && !paint.mediaStrokeInProgress) dropDryWater(id)
        // Before this frame's stores are reserved or written: what is only cached makes way if the drawing's room is tight.
        yieldForRoom()
        if (stores) {
            publishParked(id)
            writeStores(id)
            // Water jobs: dabs the water had not taken in yet are not in what was just written; written in place once they
            // are (below), or before the next stroke starts ([payOwedStores]), so undo always has the whole stroke.
            storesOwed = media.inputPending
        } else if (storesOwed && !media.inputPending) { writeStores(id); storesOwed = false }
        else reserveStores()
        // The frame is over: its tiles may leave again (running water keeps its own, see [hold]).
        unpinAll()
        admitted = false
    }

    private fun keysIn(r: FloatArray): List<Long> = tilesOf(r, 0)
    /** The water step count ([MediaLayerEngine.waterSteps]) the water's look was last drawn at. */
    private var lookedSteps = -1L

    // ---- the water's look, part by part (WATER_JOBS_20261021) ----
    /** How much of the water's look a frame draws: px x [LOOK_WEIGHT]; infinite = all of it in the frame (as before jobs). */
    var lookBudget = Double.POSITIVE_INFINITY
    /** Parts (one per tile, layer px) still to draw; parts drawn into the look texture, with the slot they were drawn in. */
    private val lookTodo = LinkedHashMap<Long, FloatArray>()
    private val lookDrawn = LinkedHashMap<Long, Pair<FloatArray, Int>>()
    /** A step finished while a look was under way: another look once it is out. */
    private var lookAgain = false

    private fun startWaterLook() {
        val ext = waterHeld.mapNotNull { k -> water.extent(k)?.takeIf { slots.resident(page(k)) != null } }
            .map { e -> floatArrayOf(e[0].toFloat(), e[1].toFloat(), e[2].toFloat(), e[3].toFloat()) }
        lookTodo.putAll(lookParts(ext))
    }

    /**
     * Draws the water's look part by part until [budget] is spent (at least one part); once every part is drawn, copies them
     * all out to the layer's tiles together, so no tile shows a different moment from its neighbour for longer than one look.
     */
    private fun advanceWaterLook(id: String, budget: Double) {
        var spent = 0.0
        val todo = lookTodo.entries.iterator()
        val now = ArrayList<FloatArray>()
        while (todo.hasNext()) {
            val (key, r) = todo.next()
            val cost = (r[2] - r[0]).toDouble() * (r[3] - r[1]) * LOOK_WEIGHT
            if (spent > 0.0 && spent + cost > budget) break
            todo.remove()
            val res = slots.resident(page(key)) ?: continue
            // Everything this part's look reads must be here (it was while the water held it; a tile let go since is skipped).
            if (tilesOf(r, MediaAtlasPlacement.LOOK_REACH).any { k -> slots.resident(page(k)) == null }) continue
            now += r
            lookDrawn[key] = r to res.slot
            spent += cost
        }
        if (now.isNotEmpty()) renderLooks(now)
        MediaPhases.timer?.invoke("look.parts (count)", lookDrawn.size.toDouble())
        if (lookTodo.isNotEmpty() || lookDrawn.isEmpty()) return
        // Only parts still in the slot they were drawn in (a tile that left and another that came would copy the wrong pixels).
        val out = lookDrawn.filter { (key, v) -> slots.resident(page(key))?.slot == v.second }
        lookDrawn.clear()
        if (out.isNotEmpty()) copyLookOut(id, out.mapValues { it.value.first })
        if (lookAgain) { lookAgain = false; startWaterLook() }
    }

    private fun dropWaterLook() { lookTodo.clear(); lookDrawn.clear(); lookAgain = false }

    /** A stroke ended with brush input the water had not taken in yet: its stores are written again once it has. */
    var storesOwed = false; private set

    /**
     * Before a new stroke: the last one's stores while dabs of it still wait for the water (a quick next stroke). The water
     * catches up now ([MediaLayerEngine.settleInput]) and the stores are written in place, into the last stroke's step.
     */
    fun payOwedStores(paper: MediaPaperGl, pxPerMm: Double, wc0: cc.joycreator.joybrush.core.media.WetConstants) {
        if (!storesOwed) return
        val id = layerId ?: run { storesOwed = false; return }
        if (staleDrawing() || id !in paint.layerIds()) { storesOwed = false; return }
        // Owed until really written: a water room too tight to take the input in (MediaRoomException) leaves them owed, so a
        // later frame or payment still writes them (SAFE-b: a save that tried to pay them first must not lose them).
        media.settleInput(paper, pxPerMm, wc0)
        pendingStores += media.takeDirtyStores()
        media.takeDirty()?.let { r -> pendingRect = union(pendingRect, r); for (key in keysIn(r)) slots.resident(page(key))?.let { slots.markDirty(it.page) } }
        writeStores(id)
        storesOwed = false
    }

    /**
     * MED-r: before a frame lays more brush input, the water takes in what already waits if the new input would leave no room
     * for a block of water and its ring ([MediaAtlasPlacement.inputCrowdsBlocks]): waiting input never leaves the atlas, so
     * input on almost every slot refused every block, and the frames with it (tablet, 62 slots, three quick washes). Slower
     * for that frame, never refused. Outside admission, like [payOwedStores]; its writes go out with the frame's.
     */
    fun roomForInput(next: cc.joycreator.joybrush.core.media.DabBatch?, paper: MediaPaperGl, pxPerMm: Double,
                     wc0: cc.joycreator.joybrush.core.media.WetConstants) {
        if (next == null || next.count == 0 || !media.inputPending || layerId == null || staleDrawing()) return
        if (!MediaAtlasPlacement.inputCrowdsBlocks(slots.capacity, media.inputTiles(), media.wetInputTiles(next), media.blockSide)) return
        android.util.Log.i(TAG, "watercolour: brush input waits on ${media.inputTiles()?.size ?: "every"} of ${slots.capacity} areas; the water takes it in first")
        media.settleInput(paper, pxPerMm, wc0)
        pendingStores += media.takeDirtyStores()
        media.takeDirty()?.let { r -> pendingRect = union(pendingRect, r); for (key in keysIn(r)) slots.resident(page(key))?.let { slots.markDirty(it.page) } }
    }

    /** One part per tile: the part of each tile inside the [changed] rects grown by the look's halo (whole pixels). */
    private fun lookParts(changed: List<FloatArray>, h: Float = lookHalo.toFloat()): LinkedHashMap<Long, FloatArray> {
        val parts = LinkedHashMap<Long, FloatArray>()
        for (c in changed) {
            val g = floatArrayOf(floor(c[0] - h), floor(c[1] - h), ceil(c[2] + h), ceil(c[3] + h))
            for (key in keysIn(g)) {
                if (slots.resident(page(key)) == null) continue
                val tx0 = (Tiles.tx(key) * tile).toFloat(); val ty0 = (Tiles.ty(key) * tile).toFloat()
                val x0 = maxOf(g[0], tx0); val y0 = maxOf(g[1], ty0); val x1 = minOf(g[2], tx0 + tile); val y1 = minOf(g[3], ty0 + tile)
                if (x1 <= x0 || y1 <= y0) continue
                val p = parts[key]
                if (p == null) parts[key] = floatArrayOf(x0, y0, x1, y1)
                else { p[0] = minOf(p[0], x0); p[1] = minOf(p[1], y0); p[2] = maxOf(p[2], x1); p[3] = maxOf(p[3], y1) }
            }
        }
        return parts
    }

    /** The look texture's [parts] (layer px, one per resident tile) into the layer's look tiles. */
    private fun copyLookOut(id: String, parts0: Map<Long, FloatArray>) {
        val parts = if (clip == null) parts0 else parts0.filterKeys { !outsideClip(it) }
        if (parts.isEmpty()) return
        val targets = lookTargets(id, parts.keys)
        for ((key, r) in parts) {
            val (ax, ay) = media.slotTexel(slots.resident(page(key))!!.slot)
            val tx0 = Tiles.tx(key) * tile; val ty0 = Tiles.ty(key) * tile
            val x0 = r[0].toInt(); val y0 = r[1].toInt(); val x1 = r[2].toInt(); val y1 = r[3].toInt()
            media.blit(media.lookTexture(), ax + x0 - tx0, ay + y0 - ty0, ax + x1 - tx0, ay + y1 - ty0, targets.getValue(key), x0 - tx0, y0 - ty0, x1 - tx0, y1 - ty0)
        }
    }

    /**
     * K26: the paint of [keys] of this atlas's layer and plane over the bare paper, its ground left out
     * (MediaLayerEngine.lookOnPaper), each whole tile copied into [target] (a texture the caller owns). Only tiles here now;
     * returns the keys drawn. The stroke's end reads from it how much of the line under the paint shows through.
     */
    fun paintOnPaper(id: String, plane: String?, keys: Collection<Long>, target: (Long) -> Int): Set<Long> {
        if (id != layerId || plane != this.plane) return emptySet()
        val here = keys.filter { slots.resident(page(it)) != null }
        if (here.isEmpty()) return emptySet()
        val rects = here.map { k -> floatArrayOf((Tiles.tx(k) * tile).toFloat(), (Tiles.ty(k) * tile).toFloat(), ((Tiles.tx(k) + 1) * tile).toFloat(), ((Tiles.ty(k) + 1) * tile).toFloat()) }
        media.lookOnPaper = true
        try { renderLooks(rects) } finally { media.lookOnPaper = false }
        for (k in here) {
            val (ax, ay) = media.slotTexel(slots.resident(page(k))!!.slot)
            media.blit(media.lookTexture(), ax, ay, ax + tile, ay + tile, target(k), 0, 0, tile, tile)
        }
        return here.toSet()
    }

    /**
     * The look of everything [changed] (each grown by its halo), drawn ONCE per tile: the part of each tile inside the grown
     * rects that touch it. Drawn rect by rect, the water's tiles and their halos overlapped and the same pixels were drawn up
     * to four times a frame (10-21: the look was 60 % of a crowded wet frame). Everything it reads is held (the frame is
     * admitted, MediaAtlasWater.mustStay).
     */
    private fun writeLookOnce(id: String, changed: List<FloatArray>, unhaloed: List<FloatArray> = emptyList()) {
        val parts = lookParts(changed)
        for ((k, r) in lookParts(unhaloed, 0f)) {
            val p = parts[k]
            if (p == null) parts[k] = r else { p[0] = minOf(p[0], r[0]); p[1] = minOf(p[1], r[1]); p[2] = maxOf(p[2], r[2]); p[3] = maxOf(p[3], r[3]) }
        }
        if (parts.isEmpty()) return
        MediaPhases.timer?.invoke("look.frameParts (count)", parts.size.toDouble())
        MediaPhases.timer?.invoke("look.framePx k (count)", parts.values.sumOf { (it[2] - it[0]).toDouble() * (it[3] - it[1]) } / 1000)
        // The parts never overlap (each inside its own tile): all drawn, then each copied out once.
        renderLooks(parts.values.toList())
        copyLookOut(id, parts)
    }

    /** [hold] false: everything the look reads is known to be here already (it must not be held: the frame is admitted). */
    private fun writeLook(id: String, dirty: FloatArray, hold: Boolean = true) {
        val h = lookHalo.toFloat()
        // Recompute the dirty area and what it shades around it, with everything the look reads resident (no window edge).
        val out = floatArrayOf(dirty[0] - h, dirty[1] - h, dirty[2] + h, dirty[3] + h)
        val r = floatArrayOf(floor(out[0]), floor(out[1]), ceil(out[2]), ceil(out[3]))
        if (hold && lookInParts) { writeLookInParts(id, r); return }
        if (!hold) {
            val missingKeys = tilesOf(r, MediaAtlasPlacement.LOOK_REACH).filter { slots.resident(page(it)) == null }
            if (missingKeys.isNotEmpty()) android.util.Log.w(TAG, "look of a water tile with ${missingKeys.size} of its reads not here (should not happen): " +
                "rect ${r.joinToString(",") { it.toInt().toString() }}, missing ${missingKeys.joinToString { "(${Tiles.tx(it)},${Tiles.ty(it)})" }}, " +
                "water state there ${missingKeys.joinToString { water.state(it)?.name ?: "none" }}, held ${missingKeys.count { it in waterHeld }}")
        } else try { need(r, MediaAtlasPlacement.LOOK_REACH) } catch (e: MediaRoomException) {
            // Water wider than the atlas has just dried (it ran in blocks): drawn tile by tile, each with what it reads. Drawing
            // only the tiles still here left the others for good at the step before the last. Water still running may only leave
            // for the park (its flow is in no store), so without one its look stays cut short as below.
            if (!media.wetActive || parkUnits > 0) { writeLookInParts(id, r); return }
            // The look of what was painted still shows; only its shading reach is cut short (logged, never silent).
            android.util.Log.w("JoyBrushMediaAtlas", "look reach not resident: ${e.message}")
        }
        val keys = keysIn(r).filter { slots.resident(page(it)) != null && !outsideClip(it) }
        if (keys.isEmpty()) return
        renderLook(r)
        val targets = lookTargets(id, keys)
        for (key in keys) {
            val slot = slots.resident(page(key))!!.slot
            val (ax, ay) = media.slotTexel(slot)
            val tx0 = Tiles.tx(key) * tile; val ty0 = Tiles.ty(key) * tile
            val x0 = maxOf(r[0].toInt(), tx0); val y0 = maxOf(r[1].toInt(), ty0); val x1 = minOf(r[2].toInt(), tx0 + tile); val y1 = minOf(r[3].toInt(), ty0 + tile)
            if (x1 <= x0 || y1 <= y0) continue
            media.blit(media.lookTexture(), ax + x0 - tx0, ay + y0 - ty0, ax + x1 - tx0, ay + y1 - ty0, targets.getValue(key), x0 - tx0, y0 - ty0, x1 - tx0, y1 - ty0)
        }
    }

    /**
     * The look of [r] one tile at a time, each with the tiles its reads reach held only for its own draw: a frame too wide
     * for its paint and its look's ring at once (see [admit]). The frame's passes are done, so its tiles may leave meanwhile;
     * a tile that leaves is written back first (it is marked dirty), and one that is needed again is loaded again.
     */
    private fun writeLookInParts(id: String, r: FloatArray) {
        unpinAll()
        for (key in keysIn(r)) {
            val tx0 = (Tiles.tx(key) * tile).toFloat(); val ty0 = (Tiles.ty(key) * tile).toFloat()
            val part = floatArrayOf(maxOf(r[0], tx0), maxOf(r[1], ty0), minOf(r[2], tx0 + tile), minOf(r[3], ty0 + tile))
            if (part[2] <= part[0] || part[3] <= part[1]) continue
            if (outsideClip(key)) continue
            // Bare paper has no look to draw (a dried wash's rectangle is mostly that): not loaded for it.
            if (slots.resident(page(key)) == null && key !in parked && paint.mediaTile(id, MEDIA_LOOK, key, plane) == null && !paint.hasPayload(id, key, plane)) continue
            val held = holdBriefly(tilesOf(part, MediaAtlasPlacement.LOOK_REACH), emptyList())
            if (held.isEmpty()) { android.util.Log.w(TAG, "a part of the look could not be held: left as it was"); continue }
            val slot = slots.resident(page(key))?.slot
            if (slot != null) {
                renderLook(part)
                val target = lookTargets(id, listOf(key)).getValue(key)
                val (ax, ay) = media.slotTexel(slot)
                val x0 = part[0].toInt(); val y0 = part[1].toInt(); val x1 = part[2].toInt(); val y1 = part[3].toInt()
                val ix0 = tx0.toInt(); val iy0 = ty0.toInt()
                media.blit(media.lookTexture(), ax + x0 - ix0, ay + y0 - iy0, ax + x1 - ix0, ay + y1 - iy0, target, x0 - ix0, y0 - iy0, x1 - ix0, y1 - iy0)
            }
            for (p in held) if (slots.resident(p) != null) slots.unpin(p)
            pinned.removeAll(held.toSet())
        }
    }

    private fun writeStores(id: String) {
        val rect = pendingRect
        pendingRect = null
        val stores = pendingStores.toMutableList()
        pendingStores.clear()
        if (rect == null || stores.isEmpty()) return
        val keys0 = keysIn(rect).filter { slots.resident(page(it)) != null && it !in borrowedBlockTiles }
        // SEL-i: tiles the selection does not reach are as their stores already hold them: clean, not written.
        val keys = if (clip == null) keys0 else keys0.filter { k -> !outsideClip(k).also { out -> if (out) slots.resident(page(k))?.let { slots.clean(it.page) } } }
        if (keys.isEmpty()) return
        val written = HashSet<Long>()
        try { writeTiles(id, keys, stores, written) } finally {
            // Whatever stopped it, a tile not written shows paint its stores do not hold, and a stroke across it would redraw it
            // from them: distrusted, its look stands when it next loads.
            if (written.size < keys.size) paint.distrustLooks(id, keys.filter { it !in written }, plane)
        }
    }

    /** Bench only: the next stores written fail, as a failing tile copy would (MediaFailureProbe). */
    internal var failNextWrite = false

    private fun writeTiles(id: String, keys: List<Long>, stores: MutableList<String>, written: MutableSet<Long>) {
        if (failNextWrite) { failNextWrite = false; error("failed by the probe") }
        val water = stores.filter { it in MediaStores.WATER }
        val dried = water.isNotEmpty() && !media.wetActive
        if (dried && paint.mediaStrokeInProgress) dryPending = true
        val drop = dried && !dryPending
        if (drop) stores.removeAll(MediaStores.WATER)
        val firstTouch = if (stores.isEmpty()) emptyList() else keys.filter { it in groundFromLook }
        val grounds = if (firstTouch.isEmpty()) emptyMap() else paint.writableMediaTiles(id, firstTouch, listOf(MediaStores.GROUND), plane).getValue(MediaStores.GROUND)
        // A tile whose water is measured gone gets no water store (it would hold nothing): a drawing's media room is mostly
        // water while it is wet (2 of a watercolour tile's 4.5 half-MB stores), and it was only let go once ALL of it dried.
        val (waterStores, restStores) = stores.partition { it in MediaStores.WATER }
        val wetKeys = keys.filter { !MediaAtlasDropDry.on || !waterDry(it) || paint.mediaTile(id, MediaStores.WATER[0], it, plane) != null }
        val targets = HashMap<String, Map<Long, Int>>()
        // The drawing's room ran out: tiles that have their stores still get this stroke, or it would show on screen with
        // nothing under it and the next stroke across would redraw it empty. A tile with none keeps its look as plain pixels.
        var full: MediaRoomException? = null
        val roomy = try {
            if (restStores.isNotEmpty()) targets.putAll(paint.writableMediaTiles(id, keys, restStores, plane))
            keys
        } catch (x: MediaRoomException) {
            full = x
            keys.filter { k -> restStores.all { paint.mediaTile(id, it, k, plane) != null } }.also {
                if (it.isNotEmpty()) targets.putAll(paint.writableMediaTiles(id, it, restStores, plane))
            }
        }
        if (full == null && waterStores.isNotEmpty() && wetKeys.isNotEmpty()) targets.putAll(paint.writableMediaTiles(id, wetKeys, waterStores, plane))
        for (key in roomy) {
            val res = slots.resident(page(key))!!
            val (ax, ay) = media.slotTexel(res.slot)
            for (store in stores) {
                val dst = targets[store]?.get(key) ?: continue
                media.writeStoreTile(store, dst, ax, ay)
            }
            grounds[key]?.let { media.blit(media.groundTexture(), ax, ay, ax + tile, ay + tile, it, 0, 0, tile, tile) }
            slots.clean(res.page)
            written += key
        }
        groundFromLook.removeAll(firstTouch.toSet())
        if (drop) dropWater(id)
        full?.let { throw it }
        android.util.Log.i(TAG, "media room: ${paint.mediaResidentBytes() shr 20} MB held, ${driedTiles} tiles' dry water let go so far")
    }

    private fun reserveStores() {
        val id = layerId ?: return
        val rect = pendingRect ?: return
        val keys = keysIn(rect).filter { slots.resident(page(it)) != null && it !in borrowedBlockTiles && !outsideClip(it) }
        val stores = pendingStores.filter { it !in MediaStores.WATER || media.wetActive }
        if (keys.isEmpty() || stores.isEmpty()) return
        val (waterStores, restStores) = stores.partition { it in MediaStores.WATER }
        if (restStores.isNotEmpty()) paint.writableMediaTiles(id, keys, restStores, plane)
        val wetKeys = keys.filter { !MediaAtlasDropDry.on || !waterDry(it) || paint.mediaTile(id, MediaStores.WATER[0], it, plane) != null }
        if (waterStores.isNotEmpty() && wetKeys.isNotEmpty()) paint.writableMediaTiles(id, wetKeys, waterStores, plane)
        val firstTouch = keys.filter { it in groundFromLook }
        if (firstTouch.isNotEmpty()) paint.writableMediaTiles(id, firstTouch, listOf(MediaStores.GROUND), plane)
    }

    /** Nothing here has anywhere to go (the layer went, or the drawing did): drop it all, unwritten (no slot written back). */
    private fun forget() {
        dropWaterLook()
        storesOwed = false
        layerId = null; dryPending = false; ranWet = false; leftWet.clear(); pendingStores.clear(); pendingRect = null; pinned.clear(); admitted = false; slots.clear(); borrowedBlockTiles.clear(); media.setResidency(emptyMap()); media.waterPaused = emptySet()
        unpark()
        resetWater()
        meterGl?.release(); meterGl = null
        media.takeDirty(); media.takeDirtyStores(); media.stopWater()
    }

    /** True when this tile's water is measured gone: no depth, no dampness (MediaAtlasWater: DRY). */
    private fun waterDry(key: Long): Boolean = water.state(key) == MediaAtlasWater.State.DRY

    /**
     * Between strokes, while water still runs elsewhere: the water stores of resident tiles measured dry are let go (their
     * slot's water is nothing already), so a long session does not fill the drawing's media room with water that has gone.
     * [dropWater] did it only once the last of the water had dried, and a painter who keeps painting never got there:
     * "this drawing has used it" after ~15 strokes on the owner's Note 9 (2026-10-21).
     */
    private fun dropDryWater(id: String) {
        val dry = heldKeys().filter { waterDry(it) && paint.mediaTile(id, MediaStores.WATER[0], it, plane) != null }
        if (dry.isEmpty()) return
        for (store in MediaStores.WATER) paint.dropMediaTiles(id, store, dry.filter { paint.mediaTile(id, store, it, plane) != null }, plane)
        driedTiles += dry.size
    }
    /** Water stores let go by [dropDryWater] (bench). */
    var driedTiles = 0; private set

    /**
     * The last of the water has just dried. What ran in the park reaches the stores as dry paint and the park is let go, and
     * no tile keeps stored water, here or away: a tile that had left kept its old water, so the dried wash ran again the next
     * time that tile was loaded (L2, Note 9, 2026-12-22: 22 tiles). Before anything is loaded again (the look, below).
     */
    private fun waterDried(id: String) {
        try { publishParked(id, dried = true) } catch (x: MediaRoomException) { android.util.Log.w(TAG, "parked paint not kept: ${x.message}") }
        unpark()
        if (paint.mediaStrokeInProgress) dryPending = true else dropWater(id)
    }

    private fun dropWater(id: String) {
        val keys = (heldKeys() + leftWet).distinct()
        leftWet.clear()
        for (store in MediaStores.WATER) paint.dropMediaTiles(id, store, keys.filter { paint.mediaTile(id, store, it, plane) != null }, plane)
    }

    override fun restored(layer: String, plane: String?, keys: Set<Long>): Boolean {
        if (staleDrawing()) return false
        if (layer != layerId || plane != this.plane) return false
        val mine = heldKeys().toSet()
        if (keys.none { it in mine }) return false
        // Paint this atlas holds that no write has carried to the stores yet: taken back with the rest (MediaRestore).
        val painted = union(pendingRect, media.takeDirty())
        val waterAbout = media.wetActive || media.asleep || media.waterInBlocks || ranWet || storesOwed || leftWet.isNotEmpty() ||
            parked.isNotEmpty() || parkedNext.isNotEmpty() || borrowedBlockTiles.isNotEmpty()
        val again = MediaRestore.tiles(mine, keys, painted?.let { keysIn(it).toSet() }.orEmpty(), waterAbout)
        dropWaterLook()   // drawn from what the undo just replaced
        storesOwed = false   // the stroke they belonged to is undone (its waiting dabs go with it: MediaLayerEngine.stopWater)
        media.stopWater()
        unpark()   // the water stopped: what the stores hold now is the state
        ranWet = false; leftWet.clear()   // stopped, not dried: the stores keep their water
        resumeOnLoad = false
        try {
            mediaTrace("JB.media.restore") { for (key in again) slots.resident(page(key))?.let { loadSlot(it.slot, key) } }
            if (MediaRestore.mode == MediaRestore.Mode.CHECK || MediaRestore.mode == MediaRestore.Mode.NONE_CHECK) checkRestore()
        } finally { resumeOnLoad = true }
        media.takeDirty(); media.takeDirtyStores()
        // Everything here is what the stores hold now: nothing is waiting to be written (else the next flush wrote the restored
        // tiles back as a new, empty step, and redo was lost).
        pendingStores.clear(); pendingRect = null
        return true
    }

    /** Bench: every tile here as it lies now against the same tile read whole from its stores ([MediaRestore]). */
    private fun checkRestore() {
        val held = slots.residents().map { it.slot to it.page.tileKey }
        val hasher = cc.joycreator.joybrush.androidkit.gl.TileHasher(tile)
        val spare = MediaTex.make(tile, tile, filter = android.opengl.GLES30.GL_NEAREST)
        fun prints() = held.flatMap { (slot, _) ->
            val (ax, ay) = media.slotTexel(slot)
            MediaStores.PAYLOAD.filter { it !in MediaStores.WATER }.map { store ->
                media.writeStoreTile(store, spare, ax, ay); hasher.prints(intArrayOf(spare), booleanArrayOf(false))?.get(0)
            } + listOf(media.lookTexture(), media.groundTexture()).map { from ->
                media.blit(from, ax, ay, ax + tile, ay + tile, spare, 0, 0, tile, tile); hasher.prints(intArrayOf(spare), booleanArrayOf(false))?.get(0)
            }
        }
        try {
            val short = prints()
            for ((slot, key) in held) loadSlot(slot, key)
            val whole = prints()
            val each = if (held.isEmpty()) 1 else short.size / held.size
            MediaRestore.checked += held.size
            MediaRestore.wrong += held.indices.count { t -> (0 until each).any { short[t * each + it] == null || short[t * each + it] != whole[t * each + it] } }
            android.util.Log.i("JoyBrushMedia", "restorecheck: ${held.size} tiles; in all ${MediaRestore.checked} tiles, ${MediaRestore.wrong} differ")
        } finally { hasher.release(); MediaTex.deleteTex(spare) }
    }

    override fun lookWritten(layer: String, plane: String?, keys: Set<Long>) {
        if (staleDrawing()) return
        if (layer != layerId || plane != this.plane || media.asleep) return
        unpark(keys)
        for (key in keys) {
            val res = slots.resident(page(key)) ?: continue
            loadSlot(res.slot, key)
            media.stateRestored(tileRect(key))
        }
    }

    /** Tile by tile (each with what its look reads), so any area fits; held only while it is redone. */
    override fun refreshLook(rect: FloatArray) {
        if (staleDrawing()) return
        val id = layerId ?: return
        for (key in keysIn(rect)) {
            val part = MediaAtlasWater.intersect(intArrayOf(floor(rect[0]).toInt(), floor(rect[1]).toInt(), ceil(rect[2]).toInt(), ceil(rect[3]).toInt()),
                MediaAtlasWater.rectOf(key)) ?: continue
            writeLook(id, floatArrayOf(part[0].toFloat(), part[1].toFloat(), part[2].toFloat(), part[3].toFloat()))
            unpinAll()
        }
    }

    override fun wakeWater() {
        if (staleDrawing()) return
        val id = layerId ?: return
        if (media.wetActive) return
        val wet = heldKeys().filter { paint.mediaTile(id, "w0", it, plane) != null }
        if (wet.isEmpty()) return
        media.resumeWater(floatArrayOf(wet.minOf { Tiles.tx(it) } * tile.toFloat(), wet.minOf { Tiles.ty(it) } * tile.toFloat(),
            (wet.maxOf { Tiles.tx(it) } + 1) * tile.toFloat(), (wet.maxOf { Tiles.ty(it) } + 1) * tile.toFloat()))
    }

    private companion object {
        const val TAG = "JoyBrushMediaAtlas"
        /** [seenLook] for a tile that had no look tile (GL never names a texture 0). */
        const val NO_LOOK_SEEN = 0
        /** The most cached tiles handed back in one frame when the drawing's room is tight ([yieldForRoom]): each is a write-back. */
        const val YIELD_PER_FRAME = 6
        /** Slots a warm-up ([warm]) leaves free, so the first frame's ring never has to write anything back to fit. */
        const val WARM_FREE = 16
        /** The look's cost per px in the water's units (MediaLayerEngine JOB_WEIGHT: a flat flux px): ~30 ns on the Note 9. */
        const val LOOK_WEIGHT = 2.0
        /** Frames between water measurements (B3 plan: ~8; quiet means quiet for MediaAtlasWater.quietMs). */
        const val QUERY_FRAMES = 8
        /**
         * Outflow (mm/s) above which water is running (a drip), whatever its extent does. A settling pool keeps 0.2-0.4 mm/s
         * feeding its drying edge (measured: tools/media_atlas_b3w_check.js), so it is not "running"; its quiet is that its
         * extent stops changing (MediaAtlasWater.observe).
         */
        const val FLOW_EPS = 1.0f
        /** Water deeper than this (mm) is water (WetConstants.minMm). */
        val WET_MIN_MM = cc.joycreator.joybrush.core.media.WetConstants().minMm.toFloat()
    }

    private fun union(a: FloatArray?, b: FloatArray?): FloatArray? = when {
        a == null -> b?.copyOf()
        b == null -> a.copyOf()
        else -> floatArrayOf(minOf(a[0], b[0]), minOf(a[1], b[1]), maxOf(a[2], b[2]), maxOf(a[3], b[3]))
    }
}

/**
 * The water park's size in tiles (ATLAS_ROOM_20261023, P1): 0 = off, as shipped; the bench's `jb_water_park_units`. P4 sets it
 * from the memory the atlas leaves.
 */
object MediaAtlasPark { const val DEFAULT_UNITS = 24; @Volatile @JvmStatic var units = DEFAULT_UNITS }

/**
 * Why tiles left the atlas (L2, 12-16): exactly into the park, or through their f16 stores (no flow plane) and for which
 * reason. Bench counters only, reset by the ledger probe per run; [parkAll] (probe only, never shipped on) parks every tile
 * leaving while water runs, live or not, to test whether the f16 round trip is what separates a squeezed atlas from a roomy one.
 */
/**
 * L2 (12-16): every water job's start on the simulation clock (ms), its steps and its rectangle, for the ledger probe to
 * set a roomy run beside a squeezed one. Off unless the probe turns it on.
 */
object MediaWaterJobs {
    @Volatile @JvmStatic var on = false
    private val log = ArrayList<String>()
    fun started(rect: FloatArray, steps: Int) {
        if (!on) return
        log += "${MediaSimClock.nanoTime() / 1_000_000}:$steps:${rect.joinToString(",") { it.toInt().toString() }}"
    }
    fun take(): List<String> = ArrayList(log).also { log.clear() }
    /** Something finished a running job ahead of its frames, or a wet tile came back: when, and who (the caller's name). */
    fun event(kind: String) {
        if (!on) return
        val who = Throwable().stackTrace.getOrNull(2)?.methodName ?: "?"
        log += "${MediaSimClock.nanoTime() / 1_000_000}:$kind:$who"
    }
}

object MediaAtlasLeave {
    @Volatile @JvmStatic var parkAll = false
    @JvmField var parked = 0; @JvmField var parkFull = 0; @JvmField var inputPending = 0; @JvmField var notLive = 0
    @JvmField var borrowed = 0; @JvmField var noWater = 0
    fun reset() { parked = 0; parkFull = 0; inputPending = 0; notLive = 0; borrowed = 0; noWater = 0 }
    fun json(): org.json.JSONObject = org.json.JSONObject().put("parked", parked).put("parkFull", parkFull).put("inputPending", inputPending)
        .put("notLive", notLive).put("borrowed", borrowed).put("noWater", noWater).put("parkAll", parkAll)
}

/** Dry tiles let their water stores go while water runs elsewhere (MediaAtlas.dropDryWater); the bench's `jb_drop_dry` A/B. */
object MediaAtlasDropDry { @Volatile @JvmStatic var on = true }

package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.MediaRoomException
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.brush.MediaSpec
import cc.joycreator.joybrush.core.brush.mediaScale
import cc.joycreator.joybrush.core.brush.scaled
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.SymmetryCopy
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.media.DOC_PX_PER_MM
import cc.joycreator.joybrush.core.media.DabBatch
import cc.joycreator.joybrush.core.media.WaterCarry
import cc.joycreator.joybrush.core.media.MediaAtlasMemory
import cc.joycreator.joybrush.core.media.MediaAtlasPlacement
import cc.joycreator.joybrush.core.media.MediaPreviewAtlas
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.media.MediaInput
import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.MediaPin
import cc.joycreator.joybrush.core.media.MediaSafety
import cc.joycreator.joybrush.core.media.PasteStep
import cc.joycreator.joybrush.core.media.DryStroke
import cc.joycreator.joybrush.core.media.MediaSpline
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.media.MediaWindowMath
import cc.joycreator.joybrush.core.media.PasteBrush
import cc.joycreator.joybrush.core.media.PasteSpacing
import cc.joycreator.joybrush.core.media.PasteStroke
import cc.joycreator.joybrush.core.media.StickMaterial
import cc.joycreator.joybrush.core.media.THINNER
import cc.joycreator.joybrush.core.media.WaterAB
import cc.joycreator.joybrush.core.media.WaterQuiet
import cc.joycreator.joybrush.core.media.WaterSchedule
import cc.joycreator.joybrush.core.media.WETNESS
import cc.joycreator.joybrush.core.media.WetConstants
import cc.joycreator.joybrush.core.media.WetStroke
import cc.joycreator.joybrush.core.media.opaquePaint
import cc.joycreator.joybrush.core.media.paintFromColor
import cc.joycreator.joybrush.core.media.thinnerStroke
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.symmetry.SymmetryFamily
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes
import kotlin.math.max

/**
 * Media strokes on the GL thread (step 4c): the lab's live loop (main.js startStroke and the frame loop), driving one
 * [MediaLayerEngine] through a [MediaWindow] on the app's stores. The canvas feeds pen samples ([add]) as they come,
 * and calls [frame] once per drawn frame: dabs and steps are run per FRAME, never per pen report, as in the lab, so the
 * water runs at the same speed however fast the pen reports.
 *
 * Everything that can refuse does so in words before anything is made (the Lead's rules): a GPU without float colour
 * buffers, a phone without the free memory for the window, a drawing past the media ceiling.
 *
 * [memory] answers (available bytes, low-memory threshold) from the phone (ActivityManager.MemoryInfo).
 */
class MediaCanvas(
    private val paint: GlPaintEngine,
    private val memory: () -> Pair<Long, Long>,
    private val shaders: ShaderLibrary = ShaderLibrary(),
) {
    private var engine: MediaLayerEngine? = null
    init {
        paint.registerPaperTextureBorrower(this) { engine?.borrowedPaperTextureHandles().orEmpty() + sheet?.borrowedPaper().orEmpty() }
        // The wet sheet (WetSheet): it prints before anything else writes its layer, and follows the undo log by its marks.
        paint.beforeLayerWrite = { id -> settleSheet(id) }
        paint.onSheetHistory = { mark, forward ->
            // Never out of an undo: a sheet that cannot be brought back (no graphics memory) is left empty, and said in the log.
            try { sheet?.historyMoved(mark, forward) } catch (x: RuntimeException) { android.util.Log.e("JoyBrushMedia", "the wet sheet could not follow the history", x) }
            paint.layerOverlays = listOfNotNull(sheet?.overlay())
        }
        paint.sheetTakeBack = { mark -> sheet?.takeBack(mark).also { paint.layerOverlays = listOfNotNull(sheet?.overlay()) } }
        paint.sheetUndoBlocked = { mark -> sheet?.undoBlocked(mark) ?: true }
        paint.sheetRedoBlocked = { mark -> sheet?.redoBlocked(mark) ?: false }
        paint.sheetStepLost = { mark, forward -> sheet?.stepLost(mark, forward) ?: !forward }
    }
    private var window: MediaPlace? = null
    init {
        // When the drawing's media room is full, old paint sets to make room (MediaRoom); never what the tool holds.
        paint.mediaPaintOnPaper = { layer, plane, keys, target ->
            (window as? MediaAtlas)?.let { w -> if (w.paintOnPaper(layer, plane, keys, target).isEmpty()) null else look.paperColor }
        }
        paint.mediaRoomKeep = { layer, plane -> window?.takeIf { it.layerId == layer && it.plane == plane }?.keptForRoom().orEmpty() }
    }
    /**
     * The atlas's slot grid, columns x rows, instead of the phone's memory: debug probes (MediaUndoProbe,
     * MediaAtlasLedgerProbe) and a brush settings preview (JbCanvasView.smallMediaPreview), which must stay small.
     */
    internal var slotGrid: Pair<Int, Int>? = null
    /**
     * A brush settings preview's atlas (JbCanvasView.smallMediaPreview, beside [slotGrid]): its water sized for its few slots
     * ([MediaPreviewAtlas]: coarse cells, no park) and a stroke's start never refused for room (MediaAtlas.place). Not set by
     * the probes that use [slotGrid] to try the drawing's atlas at a size. Set before the first stroke. False: the drawing's.
     */
    internal var stagePreview = false
    /** Coarse water for the next engine: a preview's own ([MediaPreviewAtlas.COARSE_WATER]), else the drawing's default. */
    /** BUI-c: a settings preview's water settles after 10 simulated seconds; a drawing keeps 240 (MediaPreviewAtlas). */
    private val wetSeconds: Double get() = benchWetSeconds ?: MediaPreviewAtlas.maxWetSeconds(stagePreview)
    /** Bench only: the water's longest life (s); 0 = it dries at the end of the next frame, as it does by itself in the end. */
    internal var benchWetSeconds: Double? = null
    private val wantCoarse: Boolean get() = if (stagePreview) MediaPreviewAtlas.COARSE_WATER else MediaLayerEngine.coarseWaterDefault
    /**
     * Cells along the wet sheet's long side instead of the owner's Water detail switch ([WetSheet.longCells]): a brush
     * settings preview (JbCanvasView.smallMediaPreview), whose stage is small on screen. Set before the first wet stroke.
     */
    internal var sheetLongCells: Int? = null
    /** The atlas in use, if the engine places tiles freely (probe counters: parked tiles, admission misses, blocks). */
    internal val atlas: MediaAtlas? get() = window as? MediaAtlas
    /** Why this GPU cannot do media, once found out: said again rather than retried every stroke. Read by the UI thread. */
    @Volatile var unsupported: String? = null
        private set

    /** Debug A/B only (bench `jb_media_legacy`): the pre-2026-10-10 window placement and every-frame store copies. */
    @Volatile var legacyWindow = false

    /**
     * Debug comparison only (bench `jb_wet_substeps`): the water's time step, coarser for fewer, longer substeps per frame
     * (the same simulated time, less accuracy). Null = the shipped constants.
     */
    @Volatile var wetQuality: cc.joycreator.joybrush.core.media.WetConstants? = null

    /**
     * The owner's watercolour A/B ([WaterAB]: brush first, sleep when still, flat look while wet, no relief). The default
     * is today's water exactly. Set from any thread; read on the GL thread each frame.
     */
    @Volatile var waterAB = WaterAB()
    /** Water jobs in the atlas (WATER_JOBS_20261021): the brush at the screen's pace. Off = every frame runs its water whole. */
    @Volatile var waterJobs = true
    private val schedule = WaterSchedule()
    private val quiet = WaterQuiet(WetConstants().minMm.toFloat())
    /** Option S: the water stood still long enough; it is not simulated again until a stroke, a tilt or an undo. */
    private var waterAsleep = false
    /** Where the look was drawn flat while wet and not yet drawn over in full (layer px). */
    private var flatArea: FloatArray? = null
    private var activitySeen = 0
    private var framesSinceQuery = 0

    /** The water's constants this frame: the shipped ones (or the bench's), with the A/B applied. */
    private fun water(): WetConstants = waterAB.apply(wetQuality ?: WetConstants())

    /** The look drawn now: without relief while water runs, when the A/B asks for it. */
    private fun lookNow(): MediaLook =
        if (waterAB.flatLookWhileWet && engine?.wetActive == true && !waterAsleep)
            MediaLook(look.paperColor, look.lamp, impasto = 0f, sheen = look.sheen, capMm = look.capMm)
        else look

    private fun haloOf(l: MediaLook) = if (l.impasto > 0f) MediaWindow.LOOK_HALO_MAX else MediaWindow.LOOK_HALO_FLAT

    /** The water stopped or slept: the full look over everything drawn flat while it ran. */
    private fun refreshFlat(w: MediaPlace) {
        val r = flatArea ?: return
        flatArea = null
        w.lookHalo = haloOf(look)
        mediaTrace("JB.media.look.refresh") { w.refreshLook(r) }
    }

    /** Option S's watch: how long the water has stood still. The atlas measures the water for its own rules; a window here. */
    private fun quietMs(e: MediaLayerEngine, w: MediaPlace, nowMs: Long): Long {
        if (w !is MediaAtlas) {
            e.takeWaterActivity()
            if (++framesSinceQuery >= QUIET_QUERY_FRAMES && e.requestWaterActivity()) framesSinceQuery = 0
        }
        if (e.activitySeq != activitySeen) { activitySeen = e.activitySeq; e.lastActivity?.let { quiet.observe(it, nowMs) } }
        return quiet.quietFor(nowMs)
    }

    /** The debug replay's counters, handed to each window made (null in normal use). */
    var stats: cc.joycreator.joybrush.androidkit.bench.FrameStats? = null

    /** The paper's downhill slope in document space (the phone-tilt switch, M5.6); [0, 0] = flat. */
    var slope = floatArrayOf(0f, 0f)
    /** The slope the last [frame] saw: a change wakes water that is lying still (owner: tilt worked only at the next stroke). */
    private var lastSlope = floatArrayOf(0f, 0f)
    /** Undo or redo stopped the water; only the next stroke ([begin]) may start it again, never a tilt (the Lead's rule). */
    private var waterStoppedByUndo = false

    // The app's lamp, in document space (y DOWN, unlike the lab's y-up view): light from the upper left.
    private var look = MediaLook(floatArrayOf(1f, 1f, 1f), lamp = MediaLook.normalise(floatArrayOf(-0.55f, -0.55f, 0.62f)))

    /**
     * ONE lane of a media stroke: its own spline and its own wet, dry or paste builder.
     *
     * The lanes share the ONE engine, the ONE window and the ONE undo step; what they do NOT
     * share is their own STATE: a lane's spline, its water and its paint are its own, so a copy is
     * drawn from the pen's samples transformed into the copy's own frame and never from the
     * original's dabs moved afterwards.
     */
    private class Lane(
        /** The copy's own map, or null for the ORIGINAL (lane 0). */
        val map: SymmetryCopy?,
        /** The lane's own spline: the samples it heard, curved. */
        val spline: MediaSpline,
        /** The lane's own dry stroke (the pencil). */
        val dry: DryStroke? = null,
        /** The lane's own wet stroke (the watercolour). */
        val wet: WetStroke? = null,
        /** The lane's own paste stroke (the oil). */
        val paste: PasteStroke? = null,
        /** The lane's own thinner stroke (the water riding a thinned oil stroke). */
        val thin: WetStroke? = null,
    ) {
        private var ended = false
        /** The lane's tail, once: the spline's catch-up, then the water's lift. */
        fun finish() {
            if (ended) return
            ended = true
            spline.finish(); wet?.finish(); thin?.finish()
        }
        val live: Boolean get() = !ended
    }

    /**
     * The PIN of a symmetry stroke: the centre the window is pinned on, the window's own tile, and
     * the radius of the zone the pen may paint in.
     */
    private class Pin(val cx: Double, val cy: Double, val tx: Int, val ty: Int, val radius: Double)

    /**
     * ONE media stroke: the lanes (the ORIGINAL first, then the copies), the tools they share and
     * the pin that holds the window still.
     */
    private class Stroke(
        val layerId: String,
        val seed: Int,
        /** The lanes: the ORIGINAL first, then the copies. ONE lane when the symmetry is off. More fingers add theirs. */
        first: List<Lane>,
        /** The paste brush (the oil): shared by every lane — the copies are the same brush. */
        val brush: PasteBrush? = null,
        /** The stick's material (the pencil): shared by every lane. */
        val mat: StickMaterial? = null,
        /** The symmetry's pin, or null when the window follows the pen. */
        val pin: Pin? = null,
        /** True when the guide is symmetric: the lean and the twist are copied too. */
        val symmetric: Boolean = false,
        /** The pen's own tilt reach (the tuned pencil's), as the media input reads it. */
        val reachDeg: Double = MediaInput.REACH_DEG,
        val erase: Boolean = false,
        /** A watercolour stroke on the wet sheet ([WetSheet]): its dabs go to the sheet, the atlas and its window take no part. */
        val sheet: Boolean = false,
        /** Another finger's lanes, from its number (Kids mode); null where the stroke holds one finger only. */
        val more: ((Int) -> List<Lane>)? = null,
        /** The most lanes painting at once on this phone. */
        val laneCap: Int = 1,
    ) {
        val lanes = ArrayList(first)
        /** The lanes each finger draws; 0 is the first finger. */
        val fingers = HashMap<Int, List<Lane>>().also { it[0] = first }
        var penX = 0.0
        var penY = 0.0
        var reachPx = 0.0
        /** When this stroke's last frame was drawn (0: none yet), for [PasteSpacing]. */
        var lastFrameMs = 0L
        /** Eraser dabs waiting for the next frame: x, y, radius, strength (then 16 unused floats each). */
        val eraseDabs = ArrayList<Dab>()
        /** The stroke was REFUSED: it is said once, in words, and nothing more is painted. */
        var refused = false
        /** The window is pinned on the symmetry centre: it does not move for the whole stroke. */
        val pinned: Boolean get() = pin != null
        /** The stroke has a wet stroke (the watercolour), in any lane. */
        val wet: Boolean get() = lanes.any { it.wet != null }
        /** The stroke has a thinner stroke (the water riding a thinned oil stroke), in any lane. */
        val thin: Boolean get() = lanes.any { it.thin != null }
    }

    private var stroke: Stroke? = null

    /**
     * The water the brush holds now, in the engine's units (a share of its capacity), while a watercolour stroke is
     * going on; null otherwise. Read-only, for the water gauge on the tilt pad (UI-JBRAND): a plain read from the UI
     * thread of what the GL thread writes, so at worst the gauge is a frame behind.
     */
    val liveWater: Double? get() = stroke?.lanes?.firstOrNull()?.wet?.water

    val inStroke: Boolean get() = stroke != null

    /**
     * "Keeps its water" (P035), set by the screen for the brush in hand; off by default (every stroke starts at its Water
     * step). Not in the brush file: brush files write every field, so a new one would change every saved watercolour brush.
     */
    @Volatile var keepsWater: Boolean = false

    private val waterCarry = WaterCarry()
    private var carryKey = ""

    /** The water a brush that keeps its water holds between strokes (the gauge at rest), or null when it starts full. */
    val restingWater: Double? get() = waterCarry.resting(carryKey, keepsWater)

    /** Dip in the jar: a brush that keeps its water starts its next stroke full. */
    fun refillWater() = waterCarry.refill()

    /** A watercolour stroke ended: what its brush has left, kept for the next stroke when it keeps its water. */
    private fun keepWater(st: Stroke) {
        val left = st.lanes.firstOrNull()?.wet?.water ?: return
        waterCarry.ended(carryKey, left, keepsWater)
        if (keepsWater) android.util.Log.i("JoyBrushWatercolour", "keeps its water: the next stroke starts with ${"%.3f".format(restingWater ?: left)} (this one ended with ${"%.3f".format(left)})")
    }

    /**
     * What the window holds now, for a refusal made before anything is made (the UI thread reads it; a stale read only
     * makes the check a little stricter or looser for one stroke, and the GL-thread check in [begin] still runs).
     */
    @Volatile var heldBytes: Long = 0L
        private set
    private fun noteHeld() {
        val e = engine
        heldBytes = when {
            e == null || e.asleep -> 0L
            e.hasWater -> LayerBudget.MEDIA_WINDOW_WET_BYTES
            else -> LayerBudget.MEDIA_WINDOW_DRY_BYTES
        }
    }
    /** Water is running somewhere in the window: keep drawing frames. */
    val running: Boolean get() = engine?.wetActive == true || sheet?.wet == true

    /**
     * The refusal a frame made, waiting to be said (the view reads it and shows it): a frame that
     * would not fit the pinned window is REFUSED, and the words come from the GL thread.
     */
    @Volatile var pendingRefusal: String? = null
        private set

    /** Takes the refusal, if one is waiting: the view shows it, and it is not shown twice. */
    fun takeRefusal(): String? {
        val why = pendingRefusal
        pendingRefusal = null
        return why
    }

    /**
     * Begins a media stroke of [preset] on [layerId] at document ([x], [y]). [argb] is the paint colour; [bellyArgb] the
     * second colour of a hair paste brush (or null). Returns the sentence to show when the stroke cannot be painted.
     *
     * [symmetry] is the guide the stroke is copied across, read ONCE at pen-down and frozen for the whole stroke (null:
     * the ordinary stroke, and the window follows the pen). Under a guide the window is PINNED on the symmetry centre,
     * so that every copy's wet paint lives in one water field; when the brush reaches further than the window can
     * safely hold, the stroke is refused in words and NOTHING is painted.
     */
    fun begin(
        layerId: String,
        preset: BrushPreset,
        argb: Int,
        bellyArgb: Int?,
        x: Double,
        y: Double,
        nowMs: Long,
        symmetry: Guide.Symmetry? = null,
    ): String? {
        val spec = preset.media ?: return "This brush has no pencil, watercolour or oil settings."
        paint.reopenRoomRefusal()?.let { return it }   // ATL-j: a drawing the phone could not open again takes no more paint
        carryKey = WaterCarry.keyOf(preset.id, spec.wetness)
        // Watercolour on the wet sheet (WET_SHEET_20261110), on the shared plane or on the animation frame under the pen
        // (2026-11-13: the wash is drawn and printed only where that plane owns the pixels). A blank frame keeps the atlas's
        // water. A layer with editable lines takes the sheet too (2026-11-16): the wash is printed among its lines as a
        // slab, so they stay editable (GlPaintEngine.overlaySlabs).
        if (spec.medium == MEDIUM_WET && WetSheet.enabled &&!paint.mediaPlaneBlankAt(layerId, x, y) &&
            paint.localHistory && (!paint.layerHasLines(layerId) || paint.linesTakeSheet))
            return beginOnSheet(layerId, paint.mediaPlaneAt(layerId, x, y), preset, spec, argb, x, y, nowMs, symmetry)
        // Watercolour that the sheet does not take (a blank frame, a recorded scene) must not reach the atlas on a layer that
        // still holds editable lines: the canvas no longer turns them into paint first for watercolour (2026-11-16), and the
        // atlas's water has no place among lines.
        if (spec.medium == MEDIUM_WET && paint.layerHasLines(layerId))
            return "Watercolour can't go here while this layer holds editable lines. Turn its lines into paint first (Layers, Freeze), then paint."
        // Any other realistic paint on the sheet's layer goes over the wash: it is printed first.
        settleSheet(layerId)
        val thinned = spec.medium == MEDIUM_PASTE && spec.thinner > 0 && spec.paste?.let { it.shape < 2 && !it.clean } == true
        val needsWater = spec.medium == MEDIUM_WET || thinned
        val e = ensure(needsWater) ?: return unsupported ?: LayerBudget.windowRefusal(needsWater)
        val w = window!!
        return try {
            // The last stroke's dabs the water had not taken in yet go into its own stores first (water jobs; its layer).
            (w as? MediaAtlas)?.payOwedStores(paint.mediaPaper(), DOC_PX_PER_MM, water())
            if (preset.mediaScale() <= 0.0) error("a media brush needs a size")
            val scaled = spec.scaled(preset.mediaScale())
            val reach = reachPx(scaled)
            // The symmetry: the centre, the pin and the zone the pen may paint in. A guide that
            // cannot make a centre (a line with no middle) makes no copies: the ordinary stroke.
            val guide = symmetry?.takeIf { it.count >= 2 }
            val centre = guide?.let { SymmetryMath.centre(it) }
            // Only the window has an edge to keep the copies inside: it is pinned on the centre and the pen kept to a safe
            // zone. The atlas paints the whole layer, so there every copy is simply its own lane, as on the wet sheet
            // (2026-11-11; before, pencil and oil refused symmetry in the atlas).
            val pin = if (centre != null && w is MediaWindow) {
                val (tx, ty) = MediaSafety.pinnedTile(centre.x, centre.y)
                Pin(centre.x, centre.y, tx, ty, MediaSafety.safeRadius(tx, ty, centre.x, centre.y, reach))
            } else null
            if (pin != null && pin.radius <= 0.0) {
                // No safe zone: the brush reaches further than the window can hold, so every copy of
                // every sample would fall off it. Refused in words, and NOTHING is painted.
                android.util.Log.i("JoyBrushMedia", "symmetry refused: no safe zone (radius=${pin.radius})")
                return MediaSafety.REFUSAL
            }
            // JB-2.40 slice 3: the stroke paints the plane under its first touch (an animation frame, or the shared plane).
            val plane = paint.mediaPlaneAt(layerId, x, y)
            if (pin != null) (w as MediaWindow).pin(layerId, plane, pin.cx, pin.cy)
            else w.place(layerId, plane, x, y)
            // K26: a line edit since these tiles were loaded recomposed them without telling the window: load them again.
            val reloaded = when (w) { is MediaAtlas -> w.reloadChangedLooks(); is MediaWindow -> w.reloadChangedLooks(); else -> 0 }
            if (reloaded > 0) android.util.Log.i("JoyBrushMedia", "reloaded $reloaded tile(s) a line edit changed")
            takeClip(e, w)?.let { return it }
            w.wakeWater()
            waterStoppedByUndo = false
            waterAsleep = false
            quiet.reset(nowMs)
            e.slope = slope
            look = MediaLook(rgb(paint.paperArgb).map { it.toFloat() }.toFloatArray(), lamp = look.lamp)
            paint.beginMediaStroke()
            e.beginStroke()
            val seed = (nowMs and 0x7FFFFFFF).toInt()
            val family = SymmetryLanes.familyFor(preset.engine, spec.medium)
            val lanes = buildLanes(guide, family, scaled, argb, bellyArgb, thinned, seed)
            stroke = Stroke(
                layerId = layerId,
                seed = seed,
                first = lanes.lanes,
                brush = lanes.brush,
                mat = lanes.mat,
                pin = pin,
                symmetric = guide?.symmetric ?: true,
                reachDeg = preset.media?.stick?.tuning?.tiltReachDeg ?: MediaInput.REACH_DEG,
                // The window follows ONE pen; the atlas holds the whole layer, so fingers may paint far apart.
                more = if (w is MediaWindow) null else { finger ->
                    lanes.lanes.map { makeLane(it.map, scaled, rgb(argb), paint.mediaPaper().stats.toothMm, fingerSeed(seed, finger), thinned) }
                },
                laneCap = SymmetryLanes.laneCapFor(family),
            ).also {
                it.penX = x; it.penY = y; it.reachPx = reach
            }
            w.touched(nowMs)
            noteHeld()
            null
        } catch (r: MediaRoomException) {
            if (paint.mediaStrokeInProgress) paint.endMediaStroke()
            stroke = null
            r.message
        }
    }

    /**
     * SEL-i: the paint selection this stroke keeps to ([GlPaintEngine.paintClip], set by the canvas at pen-down), handed to
     * the atlas. Water still running from the last stroke ran under ITS selection (or none): it dries where it lies first and
     * goes into its stores as it was, so no water ever runs under a selection it was not painted in. Words when refused.
     */
    private fun takeClip(e: MediaLayerEngine, w: MediaPlace): String? {
        val clip = paint.paintClip?.takeUnless { it.isEmpty }
        val atlas = w as? MediaAtlas
        if (atlas == null) return if (clip == null) null else CLIP_WINDOW_REFUSAL
        if (atlas.clip !== clip) {
            if (e.wetActive) { e.dryNow(paint.mediaPaper(), DOC_PX_PER_MM); atlas.flush() }
            atlas.setClip(clip)
        }
        paint.holdMediaClip(clip)
        return null
    }

    /**
     * The water under a selection stopped, or lies still asleep (it dries where it lies now, inside the selection, so nothing
     * of it runs on once the selection is gone), and the wet sheet holds nothing: the selection is let go, and the canvas may
     * lift its paint again ([GlPaintEngine.onMediaClipReleased]).
     */
    private fun releaseClip(e: MediaLayerEngine?, w: MediaPlace?) {
        if (paint.mediaClip == null) return
        val atlas = w as? MediaAtlas
        if (atlas?.clip != null) {
            if (e != null && e.wetActive) { e.dryNow(paint.mediaPaper(), DOC_PX_PER_MM); atlas.flush(); waterAsleep = false }
            atlas.setClip(null)
        }
        paint.holdMediaClip(null)
    }

    // ---- the wet sheet (WetSheet): watercolour while it is wet ----
    private var sheet: WetSheet? = null
    private var sheetFrameAt = 0L
    /** What the painter sees, as the canvas last told it: an empty sheet is laid over it. */
    @Volatile var sheetView = WetSheet.View(1f, 540.0, 1110.0, 1080, 2220)
    /** The sheet printed during the last frame: one more frame is asked for, so the caller reports the new undo step. */
    private var sheetPrinted = false
    private var sheetDryAt = 0L

    /** Bench only ([WetSheet.dryOnly]). */
    fun drySheet() { sheet?.dryOnly(paint.mediaPaper()) }

    /** Bench only (WetSheetFailureProbe): the sheet's next copies and next engines fail as with no graphics memory. */
    internal fun sheetFailures(keeps: Int, engines: Int) { sheet?.let { it.failKeeps = keeps; it.failEngines = engines } }

    /** True while the wet sheet holds watercolour that is not in its layer's tiles yet. */
    val sheetHolding: Boolean get() = sheet?.holding == true

    /** The last stroke's paint state still waits for brush input the water has not taken in ([MediaAtlas.storesOwed]). */
    val storesOwed: Boolean get() = (window as? MediaAtlas)?.storesOwed == true

    /**
     * How long the next frame may wait (ms; 0 = the next one) when [frame] asked for more: only dampness is left on the wet
     * sheet and nothing else runs, so a few frames a second dry it at the clock's pace without redrawing the canvas sixty
     * times a second for minutes.
     */
    val frameDelayMs: Long
        get() = if (stroke == null && sheet?.resting == true && engine?.wetActive != true && WetSheet.printHoldMs == 0L) RESTING_FRAME_MS else 0L

    /**
     * The wet sheet's paint goes into its layer NOW, wet or dry ([WetSheet.settle]): before anything else writes
     * [layerId]'s pixels (null: whichever layer the sheet is on), before a save, before the layers change.
     * True when it printed something. Never during a stroke on the sheet.
     */
    fun settleSheet(layerId: String? = null): Boolean {
        val s = sheet ?: return false
        if (!s.holding || stroke?.sheet == true) return false
        if (layerId != null && layerId != s.layerId) return false
        val done = s.settle(paint.mediaPaper(), look)
        paint.layerOverlays = listOfNotNull(s.overlay())
        if (done) sheetPrinted = true
        return done
    }

    /** Bench: water in the layer's own tiles (no wet sheet) dries where it lies, as before a new selection; by itself it takes minutes. */
    fun benchDryInLayer() {
        val e = engine ?: return
        if (stroke != null || !e.wetActive) return
        e.dryNow(paint.mediaPaper(), DOC_PX_PER_MM); (window as? MediaAtlas)?.flush(); waterAsleep = false
    }

    /**
     * A save's readback with the wet sheet's wash in it and the wash left wet ([WetSheet.stamped]): [body] sees the layer
     * as a print this instant would leave it, and the layer is put back after. With no sheet in use it is just [body].
     */
    fun <T> withSheetStamped(body: () -> T): T {
        val s = sheet
        if (s == null || !s.holding) return body()
        return s.stamped(paint.mediaPaper(), look, body)
    }

    private fun beginOnSheet(layerId: String, plane: String?, preset: BrushPreset, spec: MediaSpec, argb: Int, x: Double, y: Double, nowMs: Long,
                             symmetry: Guide.Symmetry?): String? {
        if (preset.mediaScale() <= 0.0) return "This brush has no size."
        // SEL-i: the sheet holds one selection for all it holds: a wash laid under another (or none) is printed first.
        val clip = paint.paintClip?.takeUnless { it.isEmpty }
        sheet?.let { if (it.holding && it.clip !== clip) settleSheet() }
        val (avail, threshold) = memory()
        val s = sheet ?: WetSheet(paint, shaders).also { sheet = it; it.ownLongCells = sheetLongCells }
        look = MediaLook(rgb(paint.paperArgb).map { it.toFloat() }.toFloatArray(), lamp = look.lamp)
        s.begin(layerId, plane, x, y, sheetView, paint.mediaPaper(), look, avail, threshold)?.let { return it }
        s.clip = clip
        paint.holdMediaClip(clip)
        val scaled = spec.scaled(preset.mediaScale())
        // The sheet has no edge to pin a symmetry on: every copy is its own lane, its dabs land wherever they fall.
        val guide = symmetry?.takeIf { it.count >= 2 }
        val seed = (nowMs and 0x7FFFFFFF).toInt()
        val family = SymmetryLanes.familyFor(preset.engine, spec.medium)
        val maps = guide?.let { SymmetryLanes.buildMedia(it, family, seed.toLong()) }?.lanes?.map { it.copy } ?: listOf(null)
        val toothMm = paint.mediaPaper().stats.toothMm
        val lanes = maps.map { map -> makeLane(map, scaled, rgb(argb), toothMm, seed, thinned = false) }
        s.setGranulation(scaled.wet!!.gran)
        stroke = Stroke(layerId, seed, lanes, symmetric = guide?.symmetric ?: true,
            reachDeg = preset.media?.stick?.tuning?.tiltReachDeg ?: MediaInput.REACH_DEG, sheet = true,
            more = { finger -> maps.map { map -> makeLane(map, scaled, rgb(argb), toothMm, fingerSeed(seed, finger), thinned = false) } },
            laneCap = SymmetryLanes.laneCapFor(family)).also {
            it.penX = x; it.penY = y; it.reachPx = reachPx(scaled)
        }
        return null
    }

    /** When [sheetFrame] was last asked, whether its water ran then, and how long the frame after a run took to come round (ms). */
    private var sheetCalledAt = 0L
    private var sheetRan = false
    private var sheetGapMs = 0L

    /** One drawn frame of the sheet: the stroke's dabs if one paints on it, and the water's steps. True while it wants frames. */
    private fun sheetFrame(nowMs: Long): Boolean {
        val s = sheet ?: return false
        val st = stroke?.takeIf { it.sheet }
        val printed = sheetPrinted
        sheetPrinted = false
        if (!s.holding) {
            sheetFrameAt = 0L
            if (paint.layerOverlays.isNotEmpty()) paint.layerOverlays = emptyList()
            if (stroke == null) s.releaseIfIdle(nowMs)
            return printed
        }
        // Another brush is painting: the water runs a few times a second, not in every one of its frames.
        if (sheetRan) sheetGapMs = nowMs - sheetCalledAt
        sheetCalledAt = nowMs; sheetRan = false
        if (sheetYields && st == null && (stroke != null || paint.strokeInProgress) && !printed && sheetFrameAt > 0L &&
            nowMs - sheetFrameAt < cc.joycreator.joybrush.core.media.WetSheetMath.besideWaitMs(s.resting, sheetGapMs)) return true
        sheetRan = true
        // While there is something to redo the water stands, so redo finds what undo left; the next stroke lets it run.
        val still = st == null && paint.undo.canRedo
        val real = if (sheetFrameAt > 0L) (nowMs - sheetFrameAt).coerceIn(0L, 1000L).toFloat() else 0f
        sheetFrameAt = nowMs
        val batch = st?.let { DabBatch.merge(it.lanes.mapNotNull { l -> l.wet?.take() }) }
        var more = s.frame(batch, paint.mediaPaper(), water(), slope, look, real, still)
        // All of it dry, the pen up, nothing to redo and no other stroke open: it goes into the layer.
        if (stroke == null && s.dry && !still && !paint.strokeInProgress && !paint.mediaStrokeInProgress && paint.localHistory) {
            if (sheetDryAt == 0L) sheetDryAt = nowMs
            if (nowMs - sheetDryAt >= WetSheet.printHoldMs) {
                s.print(paint.mediaPaper(), look)
                sheetPrinted = true
                sheetDryAt = 0L
            }
            more = true
        } else sheetDryAt = 0L
        if (!more && st == null) sheetFrameAt = 0L
        paint.layerOverlays = listOfNotNull(s.overlay())
        return more || st != null || printed
    }

    private fun endOnSheet(st: Stroke) {
        for (lane in st.lanes) lane.finish()
        keepWater(st)
        val batch = DabBatch.merge(st.lanes.mapNotNull { it.wet?.take() })
        stroke = null
        val s = sheet ?: return
        try { s.frame(batch, paint.mediaPaper(), water(), slope, look, 0f, still = false) } finally { s.strokeEnded() }
        paint.layerOverlays = listOfNotNull(s.overlay())
    }

    /** An eraser stroke on a media layer: the canvas places the dabs as for any eraser, and they take the state away. */
    fun beginErase(layerId: String, x: Double, y: Double, nowMs: Long): String? {
        settleSheet(layerId)
        val e = ensure(false) ?: return unsupported ?: LayerBudget.windowRefusal(false)
        val w = window!!
        (w as? MediaAtlas)?.payOwedStores(paint.mediaPaper(), DOC_PX_PER_MM, water())
        w.place(layerId, paint.mediaPlaneAt(layerId, x, y), x, y)
        paint.beginMediaStroke()
        e.beginStroke()
        val spline = MediaSpline { }
        stroke = Stroke(layerId, 0, listOf(Lane(null, spline)), erase = true).also { it.penX = x; it.penY = y }
        w.touched(nowMs)
        noteHeld()
        return null
    }

    /**
     * Pen samples for the stroke in progress (document px; the media input reads them). Painted at the next [frame].
     *
     * Returns the sentence when the stroke is REFUSED: a sample outside the safe zone is never
     * painted — no partial copies, no clipped dabs — and the refusal is said once, in words. The
     * sentence is RETURNED and never thrown: this runs on the GL thread, outside the draw frame's
     * try/catch, and a refusal must not be able to take the render thread down.
     */
    fun add(samples: List<PenSample>, finger: Int = 0): String? {
        val st = stroke ?: return null
        if (st.refused) return null
        val lanes = st.fingers[finger]?.takeIf { it.isEmpty() || it[0].live } ?: return null
        val pin = st.pin
        for (s in samples) {
            // Every lane's own copy of the sample, transformed into the copy's own frame. The
            // transform is applied to the PEN SAMPLE, before the media input reads the azimuth.
            val moved = lanes.map { lane ->
                lane.map?.let { SymmetryMath.apply(s, it, st.symmetric) } ?: s
            }
            if (pin != null && moved.any { m ->
                    !MediaSafety.insideZone(pin.cx, pin.cy, pin.radius, m.x.toDouble(), m.y.toDouble())
                }) {
                // Outside the zone: the sample is not painted at all, and neither is any copy of it.
                st.refused = true
                android.util.Log.i("JoyBrushMedia", "symmetry refused: a sample left the safe zone")
                return MediaSafety.REFUSAL
            }
            for (i in lanes.indices) lanes[i].spline.add(MediaInput.sample(moved[i], st.reachDeg))
            st.penX = s.x.toDouble(); st.penY = s.y.toDouble()
        }
        return null
    }

    /**
     * Kids mode: finger number [finger] (1 and up) joins the stroke with lanes of its own. False when this stroke cannot hold
     * it (no stroke, a window that follows one pen, or as many lanes painting as this phone keeps up with).
     */
    fun addFinger(finger: Int): Boolean {
        val st = stroke ?: return false
        val more = st.more ?: return false
        if (st.refused || st.erase || st.pinned || st.lanes.count { it.live } + st.fingers.getValue(0).size > st.laneCap) return false
        val lanes = more(finger)
        st.lanes.addAll(lanes)
        st.fingers[finger] = lanes
        return true
    }

    /** That finger is up; what it painted runs on with the stroke. */
    fun endFinger(finger: Int) { stroke?.fingers?.get(finger)?.forEach { it.finish() } }

    private fun fingerSeed(seed: Int, finger: Int) = (seed + finger * 7919) and 0x7FFFFFFF

    /**
     * Samples already read by the media input (the bench probes feed these): the ordinary stroke, no symmetry,
     * so the one lane hears them as they are.
     */
    fun addSamples(samples: List<MediaSample>) {
        val st = stroke ?: return
        if (st.refused) return
        for (s in samples) {
            for (lane in st.lanes) lane.spline.add(s)
            st.penX = s.x; st.penY = s.y
        }
    }

    /** The eraser's dabs, placed by the canvas's own placer. */
    fun addErase(dabs: List<Dab>) {
        val st = stroke ?: return
        if (!st.erase) return
        st.eraseDabs.addAll(dabs)
        dabs.lastOrNull()?.let { st.penX = it.x.toDouble(); st.penY = it.y.toDouble() }
        st.reachPx = max(st.reachPx, dabs.maxOfOrNull { it.radius.toDouble() } ?: 0.0)
    }

    /**
     * One drawn frame: the stroke's dabs and steps (or the water running on after it), written back to the stores and
     * the look. Returns true while another frame is wanted (a stroke, or running water). Releases the window when idle.
     * The caller reports the history afterwards: dried water can change the undo stack.
     */
    fun frame(nowMs: Long): Boolean {
        val e = engine
        val w = window
        // Bench only: time every media section of this frame (glFinish brackets) and note what the textures cost.
        val rec = stats?.takeIf { it.recording }
        // The canvas may already time the whole GL frame (JbCanvasView.onDrawFrame): keep its timer, put it back after.
        val outer = MediaPhases.timer
        MediaPhases.timer = rec?.let { s -> { name: String, ms: Double -> s.phase(name, ms) } } ?: outer
        // Diagnosis only (`adb shell setprop log.tag.JoyBrushWaterProf DEBUG` before the app starts): where a frame's time goes
        // when the bench is not recording, above all while water runs with the pen up. The timed sections finish the GPU's
        // work around themselves, so frames are slower while this is on.
        val prof = rec == null && outer == null && profiling
        if (prof) MediaPhases.timer = { name: String, ms: Double -> profSums[name] = (profSums[name] ?: 0.0) + ms }
        val began = if (prof) System.nanoTime() else 0L
        try {
            // The wet sheet first (its own engine), inside the timed part so the profile shows its passes too.
            val sheetRuns = mediaTrace("JB.media.sheet") { sheetFrame(nowMs) }
            if (e == null || w == null) { if (stroke == null && sheet?.holding != true) releaseClip(null, null); return sheetRuns }
            val more = frameInner(e, w, nowMs) || sheetRuns
            if (stroke == null && sheet?.holding != true && (!e.wetActive || waterAsleep)) releaseClip(e, w)
            return more
        } finally {
            if (prof) { android.opengl.GLES30.glFinish(); profTick((System.nanoTime() - began) / 1e6) }
            MediaPhases.timer = outer
            if (e != null && rec != null && (rec.memory == null || (e.hasWaterTextures && !memoryHadWater))) {
                rec.memory = e.memoryReport(); memoryHadWater = e.hasWaterTextures
            }
            if (e != null) paint.collectPaperTextures()
            // A settings preview's atlas says what it holds, by its own count, once made and again once it has water.
            if (e != null && slotGrid != null && (e !== atlasLogged || (e.hasWaterTextures && !atlasLoggedWater))) {
                atlasLogged = e; atlasLoggedWater = e.hasWaterTextures
                val bytes = runCatching { org.json.JSONObject(e.memoryReport()).optLong("totalBytes") }.getOrDefault(0L)
                android.util.Log.i("JoyBrushMediaMemory", "settings preview atlas memory: ${bytes shr 20} MB for ${slotGrid?.first} x ${slotGrid?.second} slots (water ${e.hasWaterTextures})")
            }
        }
    }

    /** The settings preview atlas whose memory was last written to the log, and whether it had water then. */
    private var atlasLogged: MediaLayerEngine? = null
    private var atlasLoggedWater = false

    private var memoryHadWater = false

    private val profiling by lazy { android.util.Log.isLoggable("JoyBrushWaterProf", android.util.Log.DEBUG) }
    private val profSums = HashMap<String, Double>()
    private var profFrames = 0
    private var profMs = 0.0
    private var profAt = 0L
    private fun profTick(frameMs: Double) {
        profFrames++; profMs += frameMs
        val now = System.nanoTime()
        if (profAt == 0L) { profAt = now; profSums.clear(); profFrames = 0; profMs = 0.0; return }
        if (now - profAt < 2_000_000_000L) return
        val n = maxOf(1, profFrames)
        val wall = (now - profAt) / 1e6 / n
        android.util.Log.i("JoyBrushWaterProf", "per frame over $n frames: ${"%.1f".format(wall)} ms apart, media ${"%.1f".format(profMs / n)} ms: " +
            profSums.entries.filter { "(count)" !in it.key }.sortedByDescending { it.value }.take(14).joinToString(", ") { "${it.key.removePrefix("JB.media.")} ${"%.1f".format(it.value / n)}" } +
            " | counts: " + profSums.entries.filter { "(count)" in it.key }.joinToString(", ") { "${it.key.removeSuffix(" (count)")} ${"%.0f".format(it.value / n)}" })
        profAt = now; profSums.clear(); profFrames = 0; profMs = 0.0
    }

    private fun frameInner(e: MediaLayerEngine, w: MediaPlace, nowMs: Long): Boolean {
        // The paper's tilt is read every frame, so running water turns as the pad or the phone turns (it was read only
        // at a stroke's start: owner, 2026-10-12).
        val tilted = !slope.contentEquals(lastSlope)
        if (tilted) {
            lastSlope = slope.copyOf()
            android.util.Log.d("JoyBrushTilt", "slope=${slope[0]},${slope[1]} wetActive=${e.wetActive} wetRect=${e.wetRect?.contentToString()}")
        }
        e.slope = slope
        val st = stroke?.takeIf { !it.sheet }   // a stroke on the wet sheet is the sheet's ([sheetFrame])
        e.frameRealMs = if (lastFrameAt > 0L) (nowMs - lastFrameAt).coerceIn(0L, 1000L).toFloat() else 0f
        lastFrameAt = nowMs
        // Water jobs (WATER_JOBS_20261021): in the atlas the water does what the frame's budget allows and the brush shows at
        // once; the window runs every frame's water whole, as always.
        val budget = if (w is MediaAtlas && waterJobs) jobBudget.next(e.frameRealMs) else Double.POSITIVE_INFINITY
        // The water's steps take most of it, the water's look the rest (its parts drawn into the look texture until it is spent).
        e.waterBudget = budget * WATER_SHARE
        // With the pen up the water catches up (more than one job a frame); while a stroke paints, the brush comes first.
        e.catchUp = st == null
        if (budget.isFinite()) MediaPhases.timer?.invoke("water.budget k (count)", budget / 1000)
        if (w is MediaAtlas) w.lookBudget = budget * (1 - WATER_SHARE)
        // Water left lying in the window (a layer switch, a reopen, a window that was released and reloaded) starts to run
        // again when the paper tilts, not only at the next stroke. Water an undo stopped stays stopped.
        if (tilted && st == null && !e.wetActive && !e.asleep && !waterStoppedByUndo) w.wakeWater()
        if (tilted && st == null && waterAsleep && !waterStoppedByUndo) { waterAsleep = false; quiet.reset(nowMs) }
        if (st != null) {
            stats?.let { if (it.recording) it.mediaFrames++ }
            // A phone behind the pen paints the steps to come further apart (PasteSpacing), instead of falling further behind.
            for (lane in st.lanes) lane.paste?.let { p -> PasteSpacing.fixed?.let { p.spacing = it } ?: run { if (st.lastFrameMs > 0) p.spacing = PasteSpacing.next(p.spacing, nowMs - st.lastFrameMs) } }
            st.lastFrameMs = nowMs
            run(e, w, st)
            w.touched(nowMs)
            quiet.reset(nowMs)
            return true
        }
        if (e.wetActive && waterAsleep) return false   // Option S: the water lies still in the window until it is woken
        waterAsleep = false
        if (e.wetActive) {
            val ab = waterAB
            val wq0 = water()
            val wq = if (ab.brushFirst) wq0.copy(substeps = schedule.whileIdle(true, wq0.substeps)) else wq0
            if (w is MediaAtlas) w.admit(listOfNotNull(e.wetNeed(listOf(null), DOC_PX_PER_MM, wq.substeps)))
            e.wetFrame(null, paint.mediaPaper(), DOC_PX_PER_MM, wq, maxWetSeconds = wetSeconds)
            w.flush()
            w.touched(nowMs)
            val sleepS = ab.sleepAfterQuietSec
            if (sleepS != null && e.wetActive && quietMs(e, w, nowMs) >= sleepS * 1000) {
                android.util.Log.i("JoyBrushWater", "the water stood still ${sleepS}s: asleep until the next stroke, tilt or undo")
                waterAsleep = true
                schedule.reset()
                refreshFlat(w)
                return false
            }
            return true
        }
        schedule.reset()
        refreshFlat(w)
        if (w.releaseIfIdle(nowMs)) noteHeld()
        return false
    }

    /** Lift: the rest of the stroke, then its ONE undo step. Water carries on in [frame]. */
    fun end() {
        val st = stroke ?: return
        if (st.sheet) { endOnSheet(st); return }
        val e = engine!!
        val w = window!!
        // Each lane's own tail: the spline's catch-up, then the water's lift.
        for (lane in st.lanes) lane.finish()
        keepWater(st)
        // The stroke closes whatever its last frame meets: a frame that could not be stored (the drawing's media room full,
        // 2026-10-21 on the owner's Note 9) used to throw out of here with the stroke still open, and the app crashed.
        // Its stores still go into its own step: written by a later frame they made a step of their own, and one stroke took two
        // presses of Undo (paint hunt, 2026-12-25: graphics memory ran short as the pen lifted).
        try { run(e, w, st, last = true) } catch (x: RuntimeException) {
            try { w.flush(stores = true) } catch (y: RuntimeException) { android.util.Log.w("JoyBrushMedia", "stores after a failed last frame: ${y.message}") }
            throw x
        } finally {
            e.endStroke()
            stroke = null
            paint.endMediaStroke()
            // The stroke is over: the window follows the pen again.
            (w as? MediaWindow)?.unpin()
        }
        st.brush?.let(e::strokeLifted)
    }

    /**
     * A stroke given up (a second finger, a cancelled gesture): everything it painted goes back ([GlPaintEngine.cancelMediaStroke],
     * which reloads the window or atlas through [restored]), no step is made, and the water that was there before carries on.
     */
    fun cancel() {
        val st = stroke ?: return
        if (st.sheet) {
            stroke = null
            sheet?.let { it.strokeCancelled(); paint.layerOverlays = listOfNotNull(it.overlay()) }
            return
        }
        val e = engine!!
        e.endStroke()
        stroke = null
        paint.cancelMediaStroke()
        (window as? MediaWindow)?.unpin()
        waterStoppedByUndo = false
        window?.wakeWater()
    }

    /** [GlPaintEngine.onMediaRestored]: undo or redo stops the water and reloads (never restarting it). */
    fun restored(layerId: String, plane: String?, keys: Set<Long>) {
        sheet?.groundChanged(layerId)
        if (window?.restored(layerId, plane, keys) == true) { waterStoppedByUndo = true; waterAsleep = false }
    }

    /** [GlPaintEngine.onLookWritten]: a plain write changed these tiles' pixels; the window reloads them. */
    fun lookWritten(layerId: String, plane: String?, keys: Set<Long>) { sheet?.groundChanged(layerId); window?.lookWritten(layerId, plane, keys) }

    /**
     * The layers or the screen changed: write back and let the window go. [printSheet]: the wet sheet's paint goes into its
     * layer first (a merge, a freeze, a flatten, a new drawing); false when only the layer being painted changed, which
     * leaves the wash on its own layer to dry.
     */
    fun releaseWindow(printSheet: Boolean = true) {
        if (stroke != null) return
        if (printSheet) settleSheet()
        settleOwed(); window?.let(::refreshFlat); window?.release(); noteHeld()
    }

    /** The paint-engine switch (atlas or window): write back and let the engine go, so the next stroke makes the other kind. */
    fun releaseEngine() { if (stroke != null) return; settleSheet(); settleOwed(); window?.let(::refreshFlat); window?.release(); release(); noteHeld() }

    /**
     * Water jobs: the last stroke's dabs the water had not taken in yet go into its own stores now (before an undo or a redo,
     * and before the window is let go), so the history and the saved drawing always hold the whole stroke.
     */
    fun settleOwed() { if (stroke == null) (window as? MediaAtlas)?.payOwedStores(paint.mediaPaper(), DOC_PX_PER_MM, water()) }

    /**
     * A brush settings preview going out of sight (its surface goes: the settings close or the app pauses): its pencil and
     * oil atlas is written back and let go, the wet sheet left as it is. The next pencil or oil stroke there makes it again.
     * ONLY a preview's (a fixed [slotGrid]): the drawing's own atlas is never let go at a pause, which would cost its 5.9 s
     * restore and break the JBX-37 lifecycle gate (the atlas session, 11-16). Called from JbCanvasView for smallMediaPreview only.
     */
    fun releaseAtlas() {
        if (slotGrid == null) return
        if (stroke?.sheet == false) dropStroke()
        if (engine == null && warm == null) return
        settleOwed(); window?.let(::refreshFlat); window?.release()
        engine?.release(); warm?.releasePrograms()
        engine = null; window = null; warm = null
        noteHeld()
        android.util.Log.i("JoyBrushMediaMemory", "settings preview: atlas let go")
    }

    /** GL context lost or the canvas closing. */
    fun release() {
        engine?.release()
        warm?.releasePrograms()
        sheet?.release(); sheet = null; paint.layerOverlays = emptyList()
        engine = null; window = null; stroke = null; warm = null
        heldBytes = 0L
        paint.collectPaperTextures()
    }

    /** The context these GL names came from is gone: forget them without deleting (they died with it). */
    fun forget() { sheet?.forget(); sheet = null; paint.layerOverlays = emptyList(); engine = null; window = null; stroke = null; heldBytes = 0L; warm = null }

    /** The atlas grid last made (see [ensure]). */
    private var lastGrid: Pair<Int, Int>? = null

    /** The most slots an atlas may have for the rest of this session, once the driver has run short ([graphicsFull]). */
    private var gridCap: Int? = null

    /**
     * The graphics driver ran out of memory with an atlas of the last size: the atlases made from now on have half its
     * slots, never fewer than the smallest atlas. True when that lowered anything (false: already at the smallest).
     * An artist is never asked to deal with it; painting goes on in a smaller working area, a little slower over wide strokes.
     */
    fun graphicsFull(): Boolean {
        val had = lastGrid?.let { it.first * it.second } ?: MediaAtlasPlacement.MAX_SLOTS
        val cap = maxOf(MediaAtlasPlacement.MIN_SLOTS, had / 2)
        val lowered = gridCap?.let { cap < it } ?: (cap < had)
        if (lowered) { gridCap = cap; android.util.Log.w("JoyBrushMediaMemory", "graphics memory ran short: atlases of at most $cap slots from now on") }
        lastGrid = null
        return lowered
    }

    /**
     * A frame that was refused ([MediaRoomException], said in words by the caller) or failed: the stroke ends where it got to,
     * as its one undo step (the caller closes it), with what it painted in the layer's stores.
     */
    fun dropStroke() {
        val st = stroke ?: return
        if (st.sheet) { stroke = null; runCatching { sheet?.strokeEnded() }; return }
        engine?.endStroke()
        stroke = null
        try { window?.flush() } catch (x: RuntimeException) { android.util.Log.w("JoyBrushMedia", "flush after a dropped frame: ${x.message}") }
    }

    /**
     * After a failed frame the engine goes, but what it holds goes back to the layer first. The look is written every frame and
     * the stores only at a stroke's end, so dropping them left a line on screen its stores did not hold, and the next stroke
     * across it redrew its boxes empty: a razor-cut eraser (the owner's pink knife lines, 2026-10-31). If even that fails
     * the looks stand and the stores are dropped on load: flat paint, never a hole.
     */
    fun releaseAfterFailure() {
        // The wet sheet's paint goes into its layer before everything is let go.
        try { settleSheet() } catch (x: RuntimeException) { android.util.Log.e("JoyBrushMedia", "the wet sheet could not be printed after a failed frame", x) }
        val w = window
        try { w?.release() } catch (x: RuntimeException) {
            android.util.Log.e("JoyBrushMedia", "paint could not be written back after a failed frame", x)
            w?.layerId?.let { paint.distrustLooks(it, w.heldKeys(), w.plane) }
        }
        release()
    }

    /** Bench only: the next frame throws after its passes and before its stores, as a failure inside it would (MediaFailureProbe). */
    internal var failNextFrame = false

    /** The water's work per frame in the atlas (water jobs), steered by the frame time. */
    private val jobBudget = cc.joycreator.joybrush.core.media.WaterJobBudget()

    /** When the last frame was drawn (ms; the water's wet-age clock, MediaLayerEngine.frameRealMs). */
    private var lastFrameAt = 0L

    /** An engine whose programs are being compiled ahead (no textures yet): the next media stroke's engine takes it over. */
    private var warm: MediaLayerEngine? = null

    /**
     * GL thread, an idle moment after a drawing opens (JbCanvasView.pumpMediaPrewarm, never during a stroke): compiles ONE
     * more media program ahead of the first pencil, watercolour or oil stroke, in the mode the next engine will use (atlas or
     * window). True while there is more to do. Never makes the textures; a phone that can't compile them simply stops trying
     * (the first stroke then says why, as before).
     */
    fun prewarmStep(): Boolean {
        if (unsupported != null) return false
        if (engine == null) {
            val atlas = MediaAtlasGl.enabled
            warm?.let { if (it.atlasMode != atlas || it.coarseWater != wantCoarse) { it.releasePrograms(); warm = null } }
            val more = try {
                val e = warm ?: MediaLayerEngine(shaders, atlasMode = atlas, coarseWater = wantCoarse).also { warm = it }
                e.compileNext() || e.compilePasteSteps()
            } catch (x: RuntimeException) {
                warm?.releasePrograms(); warm = null
                android.util.Log.w("JoyBrushMedia", "prewarm stopped: ${x.message}")
                return false
            }
            if (more) return true
        } else if (engine?.compilePasteSteps() == true) return true   // made before its turn came ([prepare]): the paste steps' programs are left
        // Then the wet sheet's own programs (MED-d: the first wash of a session waited 1.26 s for them on the Note 9).
        return try {
            (sheet ?: WetSheet(paint, shaders).also { sheet = it; it.ownLongCells = sheetLongCells }).prewarmStep()
        } catch (x: RuntimeException) {
            android.util.Log.w("JoyBrushMedia", "sheet prewarm stopped: ${x.message}")
            false
        }
    }

    /**
     * EVD-l: GL thread, between strokes. A pencil or oil brush was just picked (or is in hand when a drawing opens): the
     * atlas its first stroke would make (the programs not yet compiled ahead, about 610 MB of stores made and cleared) is made
     * now, so that stroke starts at once. On the Note 9 that first frame cost 229 ms of queued work (queue 1196). Water is made
     * only for a brush that needs it on the atlas (thinned oil); watercolour goes to the wet sheet, which warms itself. Quiet:
     * when there is no room now, nothing is made and nothing is said; the stroke asks again and says why, as before.
     * True when an engine was made now.
     */
    fun prepare(preset: BrushPreset): Boolean {
        val spec = preset.media ?: return false
        if (!prepareOnPick || stroke != null || unsupported != null) return false
        val water = prepareNeedsWater(spec) ?: return false
        if (engine != null) return false   // made already (a sleeping one wakes at the stroke, as before)
        val t0 = android.os.SystemClock.uptimeMillis()
        val made = ensure(water, quiet = true) != null
        if (made) android.util.Log.i("JoyBrushMedia", "prepared for ${preset.id}: ${android.os.SystemClock.uptimeMillis() - t0} ms (water $water)")
        return made
    }

    /**
     * EVD-l2: GL thread, between strokes, after [prepare]. Loads up to [most] tiles of the visible rectangle ([docRect], doc
     * px: x0, y0, x1, y1) on [layerId] into the atlas ahead of the first touch, middle first, so that touch's frame no longer
     * loads and bakes its whole neighbourhood (Note 9 queue jbpaint-evdl-v2: load 51 + bake 35 ms in one frame). Call once a
     * frame until it returns -1 (done, or nothing to do: a window, no room to wake, a stroke, water running).
     */
    fun warm(layerId: String, docRect: DoubleArray, most: Int, nowMs: Long): Int {
        if (!prepareOnPick || !warmOnPick || stroke != null || unsupported != null) return -1
        val e = engine ?: return -1
        val a = window as? MediaAtlas ?: return -1
        if (e.asleep && (!warmOnLayer || ensure(false, quiet = true) == null)) return -1   // woken for it, if there is room now
        val (x0, y0) = e.toLayerPx(docRect[0], docRect[1])
        val (x1, y1) = e.toLayerPx(docRect[2], docRect[3])
        val cx = (docRect[0] + docRect[2]) / 2; val cy = (docRect[1] + docRect[3]) / 2
        val keys = MediaAtlasPlacement.warmOrder(minOf(x0, x1).toDouble(), minOf(y0, y1).toDouble(),
            maxOf(x0, x1).toDouble(), maxOf(y0, y1).toDouble(), Int.MAX_VALUE)
        val plane = paint.mediaPlaneAt(layerId, cx, cy)
        // EVD-l3: another layer was picked. The atlas moves there now, as that layer's first stroke would move it (Note 9 queue
        // 1363: 230 to 300 ms in the stroke's first frame). Never under running water, which stays on its layer.
        if (a.elsewhere(layerId, plane)) {
            if (!warmOnLayer || e.wetActive || e.waterInBlocks || paint.mediaStrokeInProgress) return -1
            a.payOwedStores(paint.mediaPaper(), DOC_PX_PER_MM, water())
            a.release()
        }
        val n = a.warm(layerId, plane, keys, most)
        if (n > 0) { a.touched(nowMs); noteHeld() }
        return n
    }

    // ---- inside ----

    /** The water park at its most, for an atlas (a window has none). */
    private fun parkMost(atlasMode: Boolean, coarse: Boolean): Long =
        if (atlasMode) MediaAtlasMemory.parkBytes(if (stagePreview) MediaPreviewAtlas.PARK_UNITS else MediaAtlasPark.units, if (coarse) 2 else 1) else 0L

    private fun ensure(needsWater: Boolean, quiet: Boolean = false): MediaLayerEngine? {
        unsupported?.let { return null }
        val e = engine
        var (avail, threshold) = memory()
        // A warm-up asks once and lets it be; a stroke is refused only after what the app has finished with is cleared (PaintRoom).
        fun room(enough: () -> Boolean): Boolean =
            if (quiet) enough() else PaintRoom.find { memory().let { avail = it.first; threshold = it.second }; enough() }
        // What is made is counted at its real size (ATLAS-SOLID, second review E3): the atlas's own dry stores, then its water,
        // bakes and park at their most. The old count was the 1024 window's 132 / 240 MB whatever the atlas's size.
        if (e == null || e.asleep) {
            // A new atlas is at least MIN_SLOTS (slotGrid sizes a bigger one from what is free beyond its reserve, water included).
            val need = when {
                e != null -> e.wakeBytes() + (if (needsWater) e.waterAddBytes() + parkMost(e.atlasMode, e.coarseWater) else 0L)
                // A preview counts its own few slots and its own water (BUI-c), not the drawing's smallest atlas.
                MediaAtlasGl.enabled && stagePreview && slotGrid != null -> slotGrid!!.let { (c, r) -> MediaPreviewAtlas.bytes(c, r, needsWater) }
                MediaAtlasGl.enabled -> MediaAtlasMemory.minAtlasDryBytes() +
                    (if (needsWater) MediaAtlasMemory.minAtlasWaterBytes(MediaLayerEngine.coarseWaterDefault) + parkMost(true, MediaLayerEngine.coarseWaterDefault) else 0L)
                else -> -1L
            }
            if (!room { if (need < 0) LayerBudget.windowFits(avail, threshold, needsWater) else LayerBudget.fits(avail, threshold, need) }) {
                if (quiet) return null
                android.util.Log.w("JoyBrushMediaMemory",
                    "refused stage=gl-cold wet=$needsWater available=$avail threshold=$threshold need=$need asleep=${e?.asleep}")
                return null
            }
        } else if (needsWater && !e.hasWater) {
            val park = parkMost(e.atlasMode, e.coarseWater)
            val need = e.waterAddBytes() + park
            if (!room { LayerBudget.fits(avail, threshold, need) }) {
                if (quiet) return null
                android.util.Log.w("JoyBrushMediaMemory",
                    "refused stage=gl-water available=$avail threshold=$threshold need=$need park=$park held=${e.heldStoreBytes()}")
                return null
            }
        }
        if (e != null) return e
        // Media Atlas v2 B2 (off by default, MediaAtlasGl.enabled): the same textures as the window, tiles placed freely.
        val atlas = MediaAtlasGl.enabled
        var made = warm?.takeIf { it.atlasMode == atlas && it.coarseWater == wantCoarse } ?: MediaLayerEngine(shaders, atlasMode = atlas, coarseWater = wantCoarse)
        if (warm !== made) warm?.releasePrograms()
        warm = null
        var tries = 0
        while (true) try {
            if (atlas) {
                // Slot scaling (MediaAtlasPlacement.slotGrid: what is free beyond a reserve for the phone, 24 to 48, near square). An atlas made again
                // keeps at least the size it had while the phone still has room for it: sized afresh each time, it shrank as the
                // app's own memory grew (30 -> 25 slots on the Note 9, 2026-10-20) and refused more.
                val perSlot = if (wantCoarse) MediaAtlasPlacement.BYTES_PER_SLOT_COARSE else MediaAtlasPlacement.BYTES_PER_SLOT
                val fresh = MediaAtlasPlacement.slotGrid(avail, perSlot)
                val kept = lastGrid?.takeIf { (c, r) -> c * r > fresh.first * fresh.second && avail > 2L * c * r * perSlot }
                val roomy = slotGrid ?: kept ?: fresh
                // After the driver ran short once ([graphicsFull]) no atlas of this session is bigger than the cap.
                val (cols, rows) = gridCap?.takeIf { roomy.first * roomy.second > it }
                    ?.let { MediaAtlasPlacement.slotGrid(MediaAtlasPlacement.RESERVE_BYTES + it * perSlot, perSlot) } ?: roomy
                lastGrid = cols to rows
                android.util.Log.i("JoyBrushMediaMemory", "atlas $cols x $rows slots (available=$avail)")
                made.init(cols * Tiles.SIZE, rows * Tiles.SIZE)
            } else made.init(MediaWindowMath.PX, MediaWindowMath.PX)
            break
        } catch (x: cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException) {
            // The driver had no memory for an atlas this size. That is not "this phone cannot": a smaller one is tried, and if
            // none can be made this stroke is refused as a busy phone, to be tried again at the next.
            android.util.Log.e("JoyBrushMediaMemory", "no graphics memory for the atlas (${lastGrid}): ${x.message}")
            runCatching { made.release() }
            paint.freeSpareTextures()
            if (!atlas || !graphicsFull() || ++tries >= 3) return null
            made = MediaLayerEngine(shaders, atlasMode = atlas, coarseWater = wantCoarse)
        } catch (x: IllegalStateException) {
            // Say what actually failed: a program that would not compile is this build's fault, not the phone's (a shader
            // error read "no float colour buffers" on the Note 9, 2026-10-27).
            android.util.Log.e("JoyBrushMedia", "media engine could not start", x)
            unsupported = if (x.message?.contains("compile failed") == true)
                "Pencil, watercolour and oil could not start in this version of the app (a paint program failed to load)."
            else "This phone's graphics cannot paint pencil, watercolour and oil (it has no float colour buffers)."
            return null
        }
        engine = made
        val render = { r: FloatArray ->
            val l = lookNow()
            if (l !== look) flatArea = flatArea?.let { a -> floatArrayOf(minOf(a[0], r[0]), minOf(a[1], r[1]), maxOf(a[2], r[2]), maxOf(a[3], r[3])) } ?: r.copyOf()
            made.renderLook(r, paint.mediaPaper(), l, DOC_PX_PER_MM); Unit
        }
        val renderAll = { rs: List<FloatArray> ->
            val l = lookNow()
            if (l !== look) for (r in rs) flatArea = flatArea?.let { a -> floatArrayOf(minOf(a[0], r[0]), minOf(a[1], r[1]), maxOf(a[2], r[2]), maxOf(a[3], r[3])) } ?: r.copyOf()
            made.renderLook(rs, paint.mediaPaper(), l, DOC_PX_PER_MM); Unit
        }
        val dry = { rects: List<FloatArray> -> made.dryTilesNow(rects, paint.mediaPaper(), DOC_PX_PER_MM, water()) }
        window = (if (atlas) MediaAtlas(paint, made, render, dry, renderAll, preview = stagePreview) else MediaWindow(paint, made, render)).also { it.stats = stats }
        return made
    }

    /** What the lanes of a stroke are made of: the lanes themselves, and the tools they share. */
    private class Lanes(
        val lanes: List<Lane>,
        /** The paste brush (the oil): one brush for the whole stroke — the copies are the same brush. */
        val brush: PasteBrush? = null,
        /** The stick's material (the pencil): one material for the whole stroke. */
        val mat: StickMaterial? = null,
    )

    /**
     * The lanes of the stroke: the ORIGINAL first, then the copies.
     *
     * Every lane gets its OWN spline and its own wet, dry or paste builder, so a copy is drawn from
     * the pen's samples transformed into the copy's own frame — never from the original's dabs moved
     * afterwards. They share the preset, the colour and the seed (the copies are the same brush), and
     * the paste brush's paint lives in the ENGINE, which holds one brush for the whole stroke.
     */
    private fun buildLanes(
        guide: Guide.Symmetry?,
        family: SymmetryFamily,
        spec: MediaSpec,
        argb: Int,
        bellyArgb: Int?,
        thinned: Boolean,
        seed: Int,
    ): Lanes {
        val set = guide?.let { SymmetryLanes.buildMedia(it, family, seed.toLong()) }
        val maps = set?.lanes?.map { it.copy } ?: listOf(null)
        val color = rgb(argb)
        val e = engine!!
        var brush: PasteBrush? = null
        var mat: StickMaterial? = null
        if (spec.medium == MEDIUM_PASTE) {
            val paste = spec.paste!!
            val belly = bellyArgb?.takeIf { spec.isHair }?.let { opaquePaint(rgb(it)) }
            e.reloadBrush(opaquePaint(color), paste, seed, belly)
            brush = paste
        }
        // The pencil takes the chosen colour (the owner, 2026-11-13): black is the stick's own graphite as before.
        if (spec.medium == MEDIUM_DRY) mat = StickMaterial.of(spec.stick!!).inked(color)
        val toothMm = paint.mediaPaper().stats.toothMm
        val lanes = maps.map { map -> makeLane(map, spec, color, toothMm, seed, thinned) }
        if (spec.medium == MEDIUM_WET) e.wetGran = spec.wet!!.gran
        return Lanes(lanes, brush, mat)
    }

    /** ONE lane: its own spline and its own builder, fed the samples it hears. */
    private fun makeLane(
        map: SymmetryCopy?,
        spec: MediaSpec,
        color: DoubleArray,
        toothMm: Double,
        seed: Int,
        thinned: Boolean,
    ): Lane = when (spec.medium) {
        MEDIUM_DRY -> {
            val stick = spec.stick!!
            val dry = DryStroke(stick, toothMm, DOC_PX_PER_MM)
            Lane(map, MediaSpline(sink = dry::add), dry = dry)
        }
        MEDIUM_WET -> {
            val brush = spec.wet!!
            val level = WETNESS[spec.wetness.coerceIn(0, WETNESS.lastIndex)]
            // A clear brush (water, thirsty) carries at least its own load of water whatever the level says (lab).
            val full = if (brush.clear) level.copy(load = max(level.load, brush.load)) else level
            // P035: a brush that keeps its water starts with what its last stroke left (off: full, as before).
            val wetness = full.copy(load = waterCarry.startLoad(carryKey, full.load, keepsWater))
            val wet = WetStroke(brush, paintFromColor(color), DOC_PX_PER_MM, seed, wetness)
            Lane(map, MediaSpline(sink = wet::add), wet = wet)
        }
        else -> {
            val brush = spec.paste!!
            val body = if (thinned) THINNER[spec.thinner.coerceIn(0, THINNER.lastIndex)].body else 1.0
            val ps = PasteStroke(brush, DOC_PX_PER_MM, 1.0, body = body)
            val thin = if (thinned) thinnerStroke(brush, color, DOC_PX_PER_MM, seed, spec.thinner) else null
            Lane(map, MediaSpline { s -> thin?.add(s); ps.add(s) }, paste = ps, thin = thin)
        }
    }

    /**
     * One frame of the stroke: keep the window over what this frame paints, run what the builders made, write the look
     * back ([last]: the stores too). A pencil's window follows the frame's actual dab batch (its rotated footprints plus
     * the smear the apply pass reads), not a worst-case reach: 12 point-widths did not fit the window for most pencils,
     * so it moved and reloaded every frame and clipped dabs outside it (LEAD_PLAN F1, F2).
     *
     * The lanes' dabs are taken here, before any pass runs: the dry family keeps ONE batch per lane (each lane's own
     * travel, so the smear follows the lane's own stroke), and the wet and the paste are MERGED into one frame, so that
     * every copy's paint lives in ONE water field and the water runs once for all of them.
     */
    private fun run(e: MediaLayerEngine, w: MediaPlace, st: Stroke, last: Boolean = false) {
        val dryBatches: List<DabBatch> = st.lanes.mapNotNull { it.dry?.take() }.filter { it.count > 0 }
        w.legacyLook = legacyWindow
        e.legacyRect = legacyWindow   // bench A/B: the old full-square paste rect too
        val followRect: DoubleArray; val fx: Double; val fy: Double
        val dryDirty = unionDirty(dryBatches)
        if (!legacyWindow && dryDirty != null) {
            val pad = st.mat!!.smearMm * DOC_PX_PER_MM + 4
            val d = dryDirty
            followRect = doubleArrayOf(d[0] - pad, d[1] - pad, d[2] + pad, d[3] + pad); fx = (d[0] + d[2]) / 2; fy = (d[1] + d[3]) / 2
        } else {
            val r = st.reachPx + 4
            followRect = doubleArrayOf(st.penX - r, st.penY - r, st.penX + r, st.penY + r); fx = st.penX; fy = st.penY
        }
        // The PINNED window (the symmetry): it does not move for the whole stroke, so a frame either runs WHOLE or is
        // REFUSED. A clipped dab is a lost dab, and a lost dab in one copy is a broken picture.
        if (w is MediaWindow && st.pin != null && !legacyWindow) {
            val wq0 = water()
            val wq = if (waterAB.brushFirst && (st.wet || st.thin || e.wetActive))
                wq0.copy(substeps = schedule.whileDrawing(true, wq0.substeps)) else wq0
            val input = frameInput(st, dryBatches)
            w.lookHalo = haloOf(lookNow())
            val rect = frameRect(st, input, padded = false)
            when (MediaPin.decide(w.tx, w.ty, rect)) {
                MediaPin.Decision.RUN_WHOLE -> runFrame(e, w, st, input, wq, last)
                MediaPin.Decision.REFUSE -> refuse(st, MediaSafety.REFUSAL)
            }
            if (input.erase != null) st.eraseDabs.clear()
            return
        }
        // The window patch: a frame whose paint would fall off the window it is about to follow to is drawn in parts.
        // Every other frame runs exactly as before.
        if (w is MediaWindow && !legacyWindow) {
            val wq0 = water()
            val wq = if (waterAB.brushFirst && (st.wet || st.thin || e.wetActive))
                wq0.copy(substeps = schedule.whileDrawing(true, wq0.substeps)) else wq0
            val input = frameInput(st, dryBatches)
            // Clipped means dabs lost: the dabs' own boxes, not the reach around them (the water's spread and the smear
            // are clamped to the window as they always were; measuring them split most topScribble frames on the Note 9).
            val dabs = frameRect(st, input, padded = false)
            w.lookHalo = haloOf(lookNow())
            when {
                dabs == null || !w.wouldClip(followRect, fx, fy, dabs) -> { w.follow(followRect, fx, fy); runFrame(e, w, st, input, wq, last) }
                // Most frames the usual follow would clip fit one window placed on their dabs: one move, the frame whole.
                w.holdWhole(dabs) -> runFrame(e, w, st, input, wq, last)
                else -> {
                    val parts = ArrayList<Pair<FrameInput, DoubleArray?>>()
                    windowParts(st, input, parts)
                    if (parts.size <= MAX_WINDOW_PARTS) runWindowParts(e, w, st, parts, wq, last)
                    else {
                        // Never let a brush's shape freeze a frame (the palette knife made 604 parts, 45 s on the Note 9,
                        // when its steps were measured by their old full square): past the cap, the frame runs as before.
                        android.util.Log.w("JoyBrushMedia", "a frame would need ${parts.size} parts: drawn as before, clipped")
                        w.follow(followRect, fx, fy); runFrame(e, w, st, input, wq, last)
                    }
                }
            }
            if (input.erase != null) st.eraseDabs.clear()
            return
        }
        w.follow(followRect, fx, fy)
        w.lookHalo = haloOf(lookNow())
        // Every input of this frame, taken before any pass runs, so the atlas can admit the whole frame first (B3).
        // Option A (brush first): while the pen is down the water runs one step a frame; the rest is paid back after.
        val wq0 = water()
        val wq = if (waterAB.brushFirst && (st.wet || st.thin || e.wetActive))
            wq0.copy(substeps = schedule.whileDrawing(true, wq0.substeps)) else wq0
        val input = frameInput(st, dryBatches)
        runFrame(e, w, st, input, wq, last)
        if (input.erase != null) st.eraseDabs.clear()
    }

    /** One frame's inputs: the lanes' dabs, merged where the water runs and kept apart where it does not. */
    private fun frameInput(st: Stroke, dryBatches: List<DabBatch>): FrameInput = FrameInput(
        dry = dryBatches,
        thin = DabBatch.merge(st.lanes.mapNotNull { it.thin?.take() }),
        paste = st.lanes.flatMap { it.paste?.take() ?: emptyList<PasteStep>() }.ifEmpty { null },
        wet = DabBatch.merge(st.lanes.mapNotNull { it.wet?.take() }),
        erase = if (st.erase && st.eraseDabs.isNotEmpty()) eraseBatch(st.eraseDabs) else null,
    )

    /** The dirty boxes of every batch, as one box: null when there is nothing. */
    private fun unionDirty(batches: List<DabBatch>): DoubleArray? {
        var out: DoubleArray? = null
        for (b in batches) {
            val d = b.dirty ?: continue
            out = if (out == null) d.copyOf() else doubleArrayOf(
                minOf(out[0], d[0]), minOf(out[1], d[1]), maxOf(out[2], d[2]), maxOf(out[3], d[3]))
        }
        return out
    }

    /** The stroke is REFUSED, once, in words: nothing more of it is painted. */
    private fun refuse(st: Stroke, why: String) {
        if (st.refused) return
        st.refused = true
        pendingRefusal = why
    }

    /**
     * The window patch (2026-10-19): one frame of a stroke in the window, every dab drawn. A frame whose dabs reach wider
     * than the window holds (MediaWindowMath.SPAN; a slow first frame after an install batches a whole stroke) is drawn in
     * parts, its dabs in order, the window moving to each, exactly as a faster phone would have drawn them; the window
     * clipped such dabs before, and lost the stroke's far end. The parts share the frame's water steps: one each, the
     * rest with the last (each part runs its own water for its own dabs, and N parts with every step made one frame N
     * times as long: 4.7 s on the Note 9).
     */
    private fun runWindowParts(e: MediaLayerEngine, w: MediaWindow, st: Stroke, parts: List<Pair<FrameInput, DoubleArray?>>,
                               wq: WetConstants, last: Boolean) {
        android.util.Log.i("JoyBrushMedia", "a frame wider than the window, drawn in ${parts.size} parts")
        for ((i, p) in parts.withIndex()) {
            val (part, r) = p
            if (r != null) w.followCentred(r)
            val final = i == parts.lastIndex
            val steps = if (final) maxOf(1, wq.substeps - (parts.size - 1)) else 1
            runFrame(e, w, st, part, if (steps == wq.substeps) wq else wq.copy(substeps = steps), last && final)
        }
    }

    /** [input] cut in halves, in dab order, until each part fits the window (MediaWindowMath.SPAN), with what it reaches. */
    private fun windowParts(st: Stroke, input: FrameInput, out: MutableList<Pair<FrameInput, DoubleArray?>>) {
        val r = frameRect(st, input)
        if (r != null && (r[2] - r[0] > MediaWindowMath.SPAN || r[3] - r[1] > MediaWindowMath.SPAN)) {
            val halves = input.halves()
            if (halves != null) { windowParts(st, halves.first, out); windowParts(st, halves.second, out); return }
            android.util.Log.w("JoyBrushMedia", "one dab wider than the window holds (${(r[2] - r[0]).toInt()} px)")
        }
        out += input to r
    }

    /**
     * Everything [input] paints and reads, in document px (what the window must hold for it); null: nothing to paint.
     * [padded] false: the dabs' (and paste steps') own extent only.
     */
    private fun frameRect(st: Stroke, input: FrameInput, padded: Boolean = true): DoubleArray? {
        var r: DoubleArray? = null
        fun add(d: DoubleArray?, pad0: Double) {
            if (d == null) return
            val pad = if (padded) pad0 else 0.0
            val a = r
            r = if (a == null) doubleArrayOf(d[0] - pad, d[1] - pad, d[2] + pad, d[3] + pad)
            else doubleArrayOf(minOf(a[0], d[0] - pad), minOf(a[1], d[1] - pad), maxOf(a[2], d[2] + pad), maxOf(a[3], d[3] + pad))
        }
        for (b in input.dry) if (b.count > 0) add(b.dirty, st.mat!!.smearMm * DOC_PX_PER_MM + 4)
        // The water's input: dabs + 48 (MediaLayerEngine.wetFrame), and the brush's own reach as the window always kept it.
        val wetPad = maxOf(48.0, st.reachPx) + 4
        input.thin?.takeIf { it.count > 0 }?.let { add(it.dirty, wetPad) }
        input.wet?.takeIf { it.count > 0 }?.let { add(it.dirty, wetPad) }
        input.erase?.takeIf { it.count > 0 }?.let { add(it.dirty, 4.0) }
        // A paste step's own footprint (the oriented box the paste pass draws), not its old full square: for the palette
        // knife the square was wider than any window, so every frame split down to single steps.
        input.paste?.forEach { step -> add(cc.joycreator.joybrush.core.media.PasteFootprint.docBounds(step, st.brush!!, 1.0, DOC_PX_PER_MM),
            MediaAtlasPlacement.PASTE_REACH + 4.0) }
        return r
    }

    /**
     * One frame's inputs, in pen order within each medium.
     *
     * The dry family keeps ONE batch per lane (each lane's own travel, so the smear follows the
     * lane's own stroke); the wet family and the thinner are MERGED into one batch, so that every
     * copy's water is one water field and the water runs once a frame.
     */
    private class FrameInput(val dry: List<DabBatch>, val thin: DabBatch?, val paste: List<PasteStep>?, val wet: DabBatch?, val erase: DabBatch?) {
        private fun n(b: DabBatch?) = b?.count ?: 0
        val units get() = maxOf(dry.sumOf { it.count }, n(thin), paste?.size ?: 0, n(wet), n(erase))

        /**
         * The first and second halves of every input, in pen order (Media Atlas v2 B3 step 6, the Lead's D3): what a faster
         * phone would have drawn as two frames. Null when it cannot be split (one dab, or dabs without their boxes).
         */
        fun halves(): Pair<FrameInput, FrameInput>? {
            if (units < 2) return null
            val nothing = null to null
            fun cut(b: DabBatch?): Pair<DabBatch?, DabBatch?>? {
                if (b == null) return nothing
                val m = (b.count + 1) / 2
                val first = b.slice(0, m) ?: return null
                val second = b.slice(m, b.count) ?: return null
                return first to second
            }
            val d = dry.map { cut(it) ?: return null }
            val t = cut(thin) ?: return null; val w = cut(wet) ?: return null; val r = cut(erase) ?: return null
            val pm = ((paste?.size ?: 0) + 1) / 2
            return FrameInput(d.map { it.first!! }, t.first, paste?.subList(0, pm), w.first, r.first) to
                FrameInput(d.map { it.second!! }, t.second, paste?.subList(pm, paste.size), w.second, r.second)
        }
    }

    /**
     * The passes of one frame. In the atlas the frame is admitted first; one that the atlas cannot hold even after the
     * water made room (D1/D2) is split in time, its dabs in order, into frames that fit, each drawn, looked at and let go
     * in turn, exactly as a faster phone would have batched the same dabs; only a single dab that cannot fit is refused.
     */
    private fun runFrame(e: MediaLayerEngine, w: MediaPlace, st: Stroke, input: FrameInput, wq: WetConstants, last: Boolean) {
        val paper = paint.mediaPaper()
        val batch = input.dry; val thin = input.thin; val steps = input.paste; val wetIn = input.wet; val eraseIn = input.erase
        if (w is MediaAtlas) {
            if (st.wet) w.roomForInput(wetIn, paper, DOC_PX_PER_MM, wq)
            try { w.admit(frameNeeds(e, st, batch, thin, steps, wetIn, eraseIn, wq)) } catch (r: MediaRoomException) {
                val (a, b) = input.halves() ?: throw r
                android.util.Log.i("JoyBrushMediaAtlas", "a frame too big for the atlas, split in time (${input.units} dabs)")
                // The two share the frame's water steps: each with all of them ran the water twice as far (as runWindowParts).
                val first = maxOf(1, wq.substeps / 2)
                runFrame(e, w, st, a, wq.copy(substeps = first), last = false)
                runFrame(e, w, st, b, wq.copy(substeps = maxOf(1, wq.substeps - first)), last)
                return
            }
        }
        // Bench only: split the frame's media cost into the simulation (dabs, steps, water) and the write-back (look
        // render, tile copies), each finished on the GPU so the split is real time, not command submission.
        if (MediaLayerEngine.stepCostWanted) {
            MediaLayerEngine.stepCostWanted = false
            android.util.Log.i("JoyBrushPerf", "step cost: " + runCatching { PasteCostProbe.measure().toString() }.getOrElse { "failed $it" })
        }
        val timing = stats?.takeIf { it.recording }
        if (timing != null) android.opengl.GLES30.glFinish()
        val t0 = System.nanoTime()
        // The dry family: one pass per lane, each with its OWN travel, so the smear follows the
        // lane's own stroke and not the original's.
        for (b in batch) {
            if (b.count <= 0) continue
            val lastDab = (b.count - 1) * DabBatch.FLOATS
            e.dryFrame(b, b.dabs[lastDab + 16].toDouble(), b.dabs[lastDab + 17].toDouble(), paper, st.mat!!, DOC_PX_PER_MM)
        }
        if (st.thin) e.wetFrame(thin, paper, DOC_PX_PER_MM, wq, maxWetSeconds = wetSeconds)
        if (steps != null && steps.isNotEmpty()) {
            mediaTrace("JB.media.paste.frame") {
                val h0 = System.nanoTime(); val scissored = e.scissoredPx
                e.pasteSteps(steps, st.brush!!, paper, DOC_PX_PER_MM, st.seed)
                // How much of the steps' time is the processor handing them over, and how much atlas their passes load and store.
                MediaPhases.timer?.let {
                    it("paste.hand over", (System.nanoTime() - h0) / 1e6)
                    if (e.scissoredPx >= scissored) it("paste.scissor px a step (count)", (e.scissoredPx - scissored).toDouble() / steps.size)
                }
            }
            MediaPhases.timer?.invoke("paste.steps (count)", steps.size.toDouble())
            MediaPhases.timer?.invoke("paste.nbr us (count)", e.pasteNbrNs / 1000.0)
            e.pasteNbrNs = 0L
        }
        if (failNextFrame) { failNextFrame = false; error("failed by the probe") }
        if (st.wet) e.wetFrame(wetIn, paper, DOC_PX_PER_MM, wq, maxWetSeconds = wetSeconds)
        if (eraseIn != null) e.eraseFrame(eraseIn, existingStores(st.layerId, w))
        // Water that is already running in the window keeps running under a dry or paste stroke.
        if (!st.wet && !st.thin && e.wetActive) e.wetFrame(null, paper, DOC_PX_PER_MM, wq, maxWetSeconds = wetSeconds)
        if (timing != null) android.opengl.GLES30.glFinish()
        val t1 = System.nanoTime()
        w.flush(stores = last || legacyWindow)
        if (timing != null) {
            android.opengl.GLES30.glFinish()
            timing.simAcc += (t1 - t0) / 1e6
            timing.flushAcc += (System.nanoTime() - t1) / 1e6
        }
    }

    /**
     * Media Atlas v2 B3: what this frame's passes will ask the atlas for, computed by the passes' own code
     * ([MediaLayerEngine.dryNeed] and the rest), so [MediaAtlas.admit] can hold all of it before the first one draws.
     */
    private fun frameNeeds(e: MediaLayerEngine, st: Stroke, dry: List<DabBatch>, thin: DabBatch?, steps: List<PasteStep>?, wetIn: DabBatch?,
                           eraseIn: DabBatch?, wq: WetConstants): List<MediaLayerEngine.Need> {
        val out = ArrayList<MediaLayerEngine.Need>()
        for (b in dry) if (b.count > 0) e.dryNeed(b, st.mat!!, DOC_PX_PER_MM)?.let(out::add)
        steps?.forEach { step -> e.pasteNeed(step, st.brush!!, DOC_PX_PER_MM)?.let(out::add) }
        if (eraseIn != null) e.eraseNeed(eraseIn)?.let(out::add)
        // The water frames in the order run() makes them (the same batches, or none while water already runs).
        val water = ArrayList<DabBatch?>()
        if (st.thin) water += thin
        if (st.wet) water += wetIn
        if (!st.wet && !st.thin && e.wetActive) water += null
        if (water.isNotEmpty()) e.wetNeed(water, DOC_PX_PER_MM, wq.substeps)?.let(out::add)
        out += e.wetInputNeeds(water)
        return out
    }

    private fun eraseBatch(dabs: List<Dab>): DabBatch {
        val out = FloatArray(dabs.size * DabBatch.FLOATS)
        val boxes = DoubleArray(dabs.size * 4)
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        dabs.forEachIndexed { i, d ->
            val o = i * DabBatch.FLOATS
            out[o] = d.x; out[o + 1] = d.y; out[o + 2] = d.radius
            out[o + 3] = (d.cap * d.flow.coerceAtMost(1f)).coerceIn(0f, 1f)
            x0 = minOf(x0, (d.x - d.radius).toDouble()); y0 = minOf(y0, (d.y - d.radius).toDouble())
            x1 = maxOf(x1, (d.x + d.radius).toDouble()); y1 = maxOf(y1, (d.y + d.radius).toDouble())
            boxes[i * 4] = (d.x - d.radius - 2).toDouble(); boxes[i * 4 + 1] = (d.y - d.radius - 2).toDouble()
            boxes[i * 4 + 2] = (d.x + d.radius + 2).toDouble(); boxes[i * 4 + 3] = (d.y + d.radius + 2).toDouble()
        }
        return DabBatch(out, dabs.size, doubleArrayOf(x0 - 2, y0 - 2, x1 + 2, y1 + 2), boxes)
    }

    /** The stores this layer has inside the window: the eraser writes only those (stores stay lazy). */
    private fun existingStores(layerId: String, w: MediaPlace): Set<String> {
        val keys = w.heldKeys()
        return MediaStores.ALL.filter { st -> keys.any { paint.mediaTile(layerId, st, it, w.plane) != null } }.toSet()
    }

    private fun rgb(argb: Int) = doubleArrayOf(((argb shr 16) and 0xFF) / 255.0, ((argb shr 8) and 0xFF) / 255.0, (argb and 0xFF) / 255.0)

    companion object {
        /** Between frames while only dampness is left on the wet sheet ([frameDelayMs]). */
        const val RESTING_FRAME_MS = cc.joycreator.joybrush.core.media.WetSheetMath.RESTING_FRAME_MS
        /** The wash runs a few times a second while another brush paints ([WetSheetMath.besideWaitMs]); false = in every frame (bench A/B). */
        @Volatile @JvmStatic var sheetYields = true

        /** SEL-i: the old window paint engine (the ⋯ menu) cannot keep realistic paint inside a selection; the Atlas can. */
        const val CLIP_WINDOW_REFUSAL =
            "Pencil, watercolour and oil stay inside a selection only with the Atlas paint engine (the ⋯ menu). Start outside the selection, or switch it back."

        /**
         * How far from the pen the tool reaches, in document px: the window keeps that much room around it, and the
         * symmetry's safe zone keeps it around the symmetry centre.
         *
         * It is the brush's own reach at its own size ([MediaSpec.reachDocPx]): 264 doc px for the media pencils,
         * 90 for the watercolour, 120 for the oil and 440 for the palette knife.
         */
        fun reachPx(spec: MediaSpec): Double = spec.reachDocPx()

        /** EVD-l: [prepare] at brush pick. Off only for a bench's before/after control (jb_bench_media_prepare). */
        @Volatile @JvmStatic var prepareOnPick = true
        /** EVD-l2: [warm] after the pick. Off only for a bench's before/after control (jb_bench_media_warm). */
        @Volatile @JvmStatic var warmOnPick = true
        /** EVD-l3: picking a layer moves the atlas there between strokes; false = its first stroke does (bench A/B). */
        @Volatile @JvmStatic var warmOnLayer = true
        /** EVD-l2: tiles [warm] loads in one frame (each ~1.6 ms load + ~1.1 ms bake on the Note 9). */
        const val WARM_PER_FRAME = 4

        /**
         * EVD-l: what [prepare] makes for a brush: false = the atlas without water (pencil, oil), true = with water (thinned
         * oil, as [begin] decides), null = nothing (watercolour goes to the wet sheet, which warms its own programs).
         */
        fun prepareNeedsWater(spec: MediaSpec): Boolean? = when (spec.medium) {
            MEDIUM_WET -> null
            MEDIUM_PASTE -> spec.thinner > 0 && spec.paste?.let { it.shape < 2 && !it.clean } == true
            else -> false
        }
    }
}

/** Frames between the water measurements Option S reads in a window (the atlas measures every 8 frames for its own rules). */
private const val QUIET_QUERY_FRAMES = 8

/** The most parts a frame is drawn in by the window patch; a frame needing more runs as before (MediaCanvas.run). */
private const val MAX_WINDOW_PARTS = 8

/** The share of a frame's water budget its steps get; the water's look gets the rest (WATER_JOBS_20261021). */
private const val WATER_SHARE = 0.6

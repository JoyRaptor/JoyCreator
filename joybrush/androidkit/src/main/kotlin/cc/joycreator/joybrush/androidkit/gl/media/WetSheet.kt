package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.media.CoarseRun
import cc.joycreator.joybrush.core.media.DOC_PX_PER_MM
import cc.joycreator.joybrush.core.media.DabBatch
import cc.joycreator.joybrush.core.media.WaterCull
import cc.joycreator.joybrush.core.media.WetConstants
import cc.joycreator.joybrush.core.media.WetSheetMath
import cc.joycreator.joybrush.core.paint.Tiles
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The wet sheet (tasks/joybrush/specs/WET_SHEET_20261110.md): watercolour while it is wet.
 *
 * The owner's Note 9, 2026-11-10: eight or nine watercolour marks painted zoomed out left water on 85 to 92 tiles, the
 * atlas holds 62, and everything the atlas does when water does not fit (pools paused, tiles set aside, running tiles
 * parked through their stores, water run block by block) showed as frozen water and tile-shaped squares, at 4 water steps a
 * second. Water in tiles cannot be made to feel like paper there.
 *
 * So wet watercolour lives on ONE continuous grid shaped like the screen and laid over what the screen shows
 * ([WetSheetMath.grid], [WetSheetMath.cellFor]). It is the media engine itself, run as a plain window at a reduced scale
 * (the same shaders, the same physics, no atlas, no page table): nothing in the water knows about tiles, so no seam, no
 * square and no capacity to overflow. Its look, the paint alone lit over the layer's own pixels, is drawn over its layer
 * every frame ([GlPaintEngine.layerOverlays]). When all of it has dried it is PRINTED into the layer's tiles with the very
 * quad the screen showed ([GlPaintEngine.printOverlay]), so nothing moves at that moment, and the sheet is empty again,
 * free to be laid over wherever the painter looks next.
 *
 * Undo: every stroke on the sheet is a step that changes no tile; the sheet keeps what it held before the stroke
 * ([History]). A print is a step of its own that goes back and forth together with the step under it. While there is
 * something to redo the water stands still, so redo finds what undo left.
 *
 * GL thread only.
 */
class WetSheet(private val paint: GlPaintEngine, private val shaders: ShaderLibrary) {
    /** What the painter sees: the zoom (screen px per document px), the document point at the screen's middle, the screen. */
    class View(val zoom: Float, val centreX: Double, val centreY: Double, val screenW: Int, val screenH: Int, val rotation: Float = 0f)

    private var engine: MediaLayerEngine? = null
    // W1-MEDa trial ("coarse while running"): while the wash's water runs down a tilted page the sheet may be held by an engine
    // with coarse water ([coarseEngine]); the full-detail engine waits awake in [fineHeld] and takes the state back ([fineGrid])
    // before the brush, a flat page, calm water, or anything but a frame touches the sheet (history, print, settle, carry).
    private val coarseRun = CoarseRun()
    private var coarseEngine: MediaLayerEngine? = null
    private var fineHeld: MediaLayerEngine? = null
    private var coarseSeq = -1
    private var coarseSeqOf: MediaLayerEngine? = null
    /** The phone had no graphics memory for the coarse engine: the trial rests until the sheet is laid again. */
    private var coarseRefused = false
    private var grid = WetSheetMath.Grid(0, 0)

    /** The layer whose wet watercolour this holds, or null. */
    var layerId: String? = null
        private set

    /** That layer's plane the wash is on: null the shared one, else the cel of an animation frame (the board's frame under the first touch). */
    var plane: String? = null
        private set
    /** What that plane owns of the document, as the layer's frames stood at the last stroke's start; null = all of it. */
    private var region: GlPaintEngine.PlaneRegion? = null

    /** Cells along this sheet's long side instead of the owner's switch ([longCells]): a brush settings preview's small sheet. */
    var ownLongCells: Int? = null

    /** Document px per cell, and the sheet's origin (document px). */
    var cell = 2.0
        private set
    var originX = 0f
        private set
    var originY = 0f
        private set

    /** Holds water or paint that is not printed yet. */
    var holding = false
        private set
    /** SEL-i: the paint selection everything on the sheet keeps to (shown and printed only there); null = none. */
    var clip: cc.joycreator.joybrush.core.select.SelectionMask? = null

    /** Water is on the sheet (it runs unless the caller holds it still). */
    val wet: Boolean get() = holding && engine?.wetActive == true

    /** Everything held lies inside this rectangle (cells): every wet rectangle since the sheet was last empty. */
    private var content: FloatArray? = null
    /** Where the look no longer shows the state (cells): drawn again at the next frame. */
    private var lookStale: FloatArray? = null
    private var lastWet: FloatArray? = null
    private var groundStale = true
    private var idleSince = 0L

    private val pace = WetSheetMath.Pace()
    private val history = History()

    // The engine's look and ground textures, and framebuffers of this sheet's own on them (made again when the engine wakes).
    private var lookFbo = 0; private var lookFboTex = 0
    private var groundFbo = 0; private var groundFboTex = 0

    private val docW: Float get() = (grid.w * cell).toFloat()
    private val docH: Float get() = (grid.h * cell).toFloat()

    private fun covers(docX: Double, docY: Double, margin: Double = EDGE_MARGIN_CELLS * cell): Boolean =
        WetSheetMath.covers(originX, originY, grid, cell, docX, docY, margin)

    // ---- strokes ----

    /**
     * A wet stroke starts on [layer] at document ([docX], [docY]), seen through [view]. An empty sheet is laid over the
     * view. One that still holds another layer's paint, does not reach the pen, or was laid for a view so much further out
     * that its cells would show as blocks, prints what it holds first (as it lies: [settle]) and is laid again.
     * Returns the sentence to show when the phone has no memory for the sheet.
     */
    fun begin(layer: String, plane: String?, docX: Double, docY: Double, view: View, paper: MediaPaperGl, look: MediaLook,
              availBytes: Long, thresholdBytes: Long): String? {
        fineGrid()
        val same = layer == layerId && plane == this.plane
        val turned = abs(sin(view.rotation.toDouble())) > 0.7071
        val long = ownLongCells ?: longCells
        val wantGrid = if (turned) WetSheetMath.grid(view.screenH, view.screenW, long) else WetSheetMath.grid(view.screenW, view.screenH, long)
        val wantCell = forcedCell?.toDouble() ?: WetSheetMath.cellFor(view.zoom, max(view.screenW, view.screenH), long)
        if (holding && (!same || !covers(docX, docY) || (forcedCell == null && !coversView(view)) || WetSheetMath.tooCoarse(cell, wantCell))) {
            // The view moved: when everything the sheet holds still fits on a sheet laid for the new view, it comes along whole,
            // still wet (carry).
            val carried = same && grid == wantGrid && try { carry(view, wantCell, paper, look) } catch (x: RuntimeException) {
                android.util.Log.e(TAG, "the sheet could not be carried over to the new view", x); false
            }
            // It does not fit whole: what lies well inside the new sheet stays wet and the rest sets, the two fading into each
            // other ([cutCarry]); a clean cut, one part kept wet and the other dried, left a line where water later flowed
            // across it (Note 9 film rim1). Only when that leaves the pen on the sheet; otherwise, as before, all of it sets.
            val cut = !carried && same && grid == wantGrid && cutOnMove && try { cutCarry(view, wantCell, paper, look) } catch (x: RuntimeException) {
                android.util.Log.e(TAG, "the wash could not be parted for the new view", x); false
            }
            if ((!carried && !cut) || (holding && !covers(docX, docY))) {
                android.util.Log.i(TAG, "the wash sets: the next stroke is ${if (!same) "on another layer or frame" else "where the sheet cannot follow"}")
                settle(paper, look)
            }
        }
        var before = history.nowOrShed()
        if (before === Was.Lost) {
            // The wash cannot be kept for this stroke's cancel or undo (no graphics memory for the copy, even after the
            // older copies went). Painting on regardless left a cancel nothing to go back to, and it emptied the sheet:
            // the wash was gone (Codex audit ENG-01, 2026-11-15). So the wash goes into the layer first, where it is safe,
            // and the stroke starts on an empty sheet.
            android.util.Log.w(TAG, "the wash sets: the phone has no graphics memory to keep it for an undo of the next stroke")
            try { settle(paper, look) } catch (x: RuntimeException) { android.util.Log.e(TAG, "the wash could not be set before the stroke", x) }
            if (holding) return LayerBudget.windowRefusal(true)
            before = Was.Empty
        }
        if (!holding) {
            // (A sheet is made for the plain water or for the paper's fibres, PaperFibres, and with or without the quick tilt
            // trial, MediaLayerEngine.quickTiltDefault: the switches take hold here.)
            if (engine == null || grid != wantGrid || engine?.fibres != PaperFibres.on || engine?.quickTilt != MediaLayerEngine.quickTiltDefault) {
                if (!LayerBudget.windowFits(availBytes, thresholdBytes, wet = true)) return LayerBudget.windowRefusal(true)
                releaseEngine()
                val madeAt = System.nanoTime()
                val made = newEngine(wantGrid) ?: return LayerBudget.windowRefusal(true)
                engine = made; grid = wantGrid
                android.opengl.GLES30.glFinish()
                android.util.Log.i(TAG, "sheet made: ${grid.w} x ${grid.h} cells in ${(System.nanoTime() - madeAt) / 1_000_000} ms (its programs and textures; the stroke waited for it; programs this run: ${cc.joycreator.joybrush.androidkit.gl.GlProgramBinaries.loaded} loaded from saved binaries, ${cc.joycreator.joybrush.androidkit.gl.GlProgramBinaries.compiled} compiled)")
            }
            val e = engine!!
            if (e.asleep) try { e.wake() } catch (x: GraphicsMemoryException) {
                android.util.Log.e(TAG, "no graphics memory to wake the wet sheet: ${x.message}")
                return LayerBudget.windowRefusal(true)
            }
            cell = wantCell
            // Over the middle of the view; over the pen when that would not reach it (a view turned part way, the bench's cell).
            originX = WetSheetMath.origin(view.centreX, grid.w, cell); originY = WetSheetMath.origin(view.centreY, grid.h, cell)
            if (!covers(docX, docY)) { originX = WetSheetMath.origin(docX, grid.w, cell); originY = WetSheetMath.origin(docY, grid.h, cell) }
            e.moveTo(originX, originY, (1.0 / cell).toFloat())
            e.worldScale = WetSheetMath.worldScale(cell)
            pace.reset()
            content = null; lookStale = null; lastWet = null; groundStale = true
            android.util.Log.i(TAG, "sheet laid: cells of $cell px at ($originX, $originY), zoom ${view.zoom}, world x${e.worldScale}")
        }
        layerId = layer
        this.plane = plane
        region = paint.planeRegion(layer, plane)
        holding = true
        history.strokeBegan(before)
        return null
    }

    /** The corners of what the painter sees, pulled a tenth toward its middle, lie on the sheet. */
    private fun coversView(v: View): Boolean {
        val hw = v.screenW / 2.0 / v.zoom * VIEW_SHARE; val hh = v.screenH / 2.0 / v.zoom * VIEW_SHARE
        val c = cos(v.rotation.toDouble()); val s = sin(v.rotation.toDouble())
        for (corner in 0 until 4) {
            val u = if (corner and 1 == 0) -hw else hw; val w = if (corner and 2 == 0) -hh else hh
            // Screen to document, as ViewTransform.screenToDoc turns it.
            if (!WetSheetMath.covers(originX, originY, grid, cell, v.centreX + c * u + s * w, v.centreY - s * u + c * w, 0.0)) return false
        }
        return true
    }

    /**
     * The view moved while the sheet holds a wash: the sheet is laid over the new view and the wash comes along whole, water
     * and all (a pan moves it by whole cells, exactly; a zoom lays it on other cells). Only when ALL of it fits on the new
     * sheet: false when part would be left behind, or nothing could be done (the caller sets the wash instead).
     */
    private fun carry(view: View, wantCell: Double, paper: MediaPaperGl, look: MediaLook): Boolean {
        val e = engine ?: return false
        if (!paint.localHistory || paint.strokeInProgress || paint.mediaStrokeInProgress) return false
        // Where the paint and the water really are (the rectangle the water's steps keep is grown for where it could run).
        val c = tightContent(e, paper, look) ?: return false
        // The cell it had while that still covers the view and is fine enough: then the move is by whole cells.
        val newCell = if (wantCell <= cell && !WetSheetMath.tooCoarse(cell, wantCell)) cell else wantCell
        val nx = WetSheetMath.origin(view.centreX, grid.w, newCell); val ny = WetSheetMath.origin(view.centreY, grid.h, newCell)
        if (nx == originX && ny == originY && newCell == cell) return true
        // What the sheet holds must lie inside the new sheet's rim, in document px.
        val rim = WetSheetMath.RIM_CELLS * newCell
        val sx0 = nx + rim; val sy0 = ny + rim; val sx1 = nx + grid.w * newCell - rim; val sy1 = ny + grid.h * newCell - rim
        if (originX + c[0] * cell < sx0 || originY + c[1] * cell < sy0 || originX + c[2] * cell > sx1 || originY + c[3] * cell > sy1) return false
        val old = history.now() as? Was.Held ?: return false   // the whole wash, kept: it is read back onto the new sheet
        try {
            loadInto(old.snap, nx, ny, newCell)
            android.util.Log.i(TAG, "sheet carried to cells of $cell px at ($originX, $originY), zoom ${view.zoom}; holds ${if (holding) "the wash" else "nothing"}")
        } finally { history.letGo(old) }
        return true
    }

    /**
     * One side of a feathered cut ([cutCarry]): the rectangle (document px) well inside which the wash stays wet, how wide
     * the fade to its edge is (document px), and whether this is the part left outside it.
     */
    private class Part(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val feather: Double, val outer: Boolean)

    /**
     * The view moved and the wash is too wide to come along whole ([carry] said no). What lies well inside the sheet laid
     * for the new view stays wet and comes along; the rest dries where it lies and is printed into the layer as one undo
     * step; over [FEATHER_CELLS] of the new sheet's cells the two fade into each other (jb_wet_feather.frag), because a
     * clean cut left a line as soon as water flowed across it (Note 9 film rim1, 2026-11-11). False when it could not be
     * done or nothing would stay wet: the caller sets the whole wash, as before.
     */
    private fun cutCarry(view: View, wantCell: Double, paper: MediaPaperGl, look: MediaLook): Boolean {
        val e = engine ?: return false
        if (!paint.localHistory || paint.strokeInProgress || paint.mediaStrokeInProgress || settling) return false
        if (!e.wetActive) return false                       // all dry already: it simply prints
        val c = tightContent(e, paper, look) ?: return false
        val newCell = if (wantCell <= cell && !WetSheetMath.tooCoarse(cell, wantCell)) cell else wantCell
        val nx = WetSheetMath.origin(view.centreX, grid.w, newCell); val ny = WetSheetMath.origin(view.centreY, grid.h, newCell)
        // The new sheet inside its rim (document px): the wash stays fully wet [FEATHER_CELLS] further in.
        val rim = WetSheetMath.RIM_CELLS * newCell
        val feather = FEATHER_CELLS * newCell
        val ix0 = nx + rim; val iy0 = ny + rim; val ix1 = nx + grid.w * newCell - rim; val iy1 = ny + grid.h * newCell - rim
        // Something of the wash must reach the part that stays wet, or nothing is gained by parting it.
        val cx0 = originX + c[0] * cell; val cy0 = originY + c[1] * cell; val cx1 = originX + c[2] * cell; val cy1 = originY + c[3] * cell
        if (cx1 <= ix0 + feather || cx0 >= ix1 - feather || cy1 <= iy0 + feather || cy0 >= iy1 - feather) return false
        val whole = history.now() as? Was.Held ?: return false
        var kept = false   // the print's record took [whole]
        settling = true
        try {
            // 1. What is left behind: the whole wash weighted to nothing inside the new sheet, dried where it lies, printed.
            loadInto(whole.snap, whole.snap.originX, whole.snap.originY, whole.snap.cell, Part(ix0, iy0, ix1, iy1, feather, outer = true))
            if (holding) {
                if (e.wetActive) { e.dryNow(paper, DOC_PX_PER_MM); e.takeDirty(); e.takeDirtyStores() }
                history.changed()
                lookStale = union(lookStale, content)
                refresh(paper, look)
                val o = overlay()
                val keys = if (o == null) emptyList() else coveredTiles(e)
                // As [print]: straight after the stroke that laid it, undoing the print leaves the sheet for that stroke's undo.
                val before: Was = if (history.newestIsStroke()) Was.AsIs else whole.also { kept = true }
                val mark = history.printBegan(before)
                val n = if (o != null) paint.printOverlay(o, keys, mark) else { paint.pushSheetStep(mark); 0 }
                android.util.Log.i(TAG, "the wash is parted: $n tiles of what the new view leaves behind are printed")
            }
            // 2. What stays wet, onto the sheet laid for the new view.
            loadInto(whole.snap, nx, ny, newCell, Part(ix0, iy0, ix1, iy1, feather, outer = false))
            history.prune()
            android.util.Log.i(TAG, "sheet parted and carried to cells of $cell px at ($originX, $originY), zoom ${view.zoom}; holds ${if (holding) "the part in view, still wet" else "nothing"}")
        } finally {
            settling = false
            if (!kept) history.letGo(whole)
        }
        return holding
    }

    /**
     * [s], a copy of the sheet as it lay elsewhere, onto the sheet laid at ([nx], [ny]) with cells of [newCell]: what of it
     * falls there; with [part], only that side of a feathered cut of it.
     */
    private fun loadInto(s: Snap, nx: Float, ny: Float, newCell: Double, part: Part? = null) {
        val e = engine ?: return
        e.stopWater()
        originX = nx; originY = ny; cell = newCell
        e.moveTo(originX, originY, (1.0 / cell).toFloat())
        e.worldScale = WetSheetMath.worldScale(cell)
        // The copy's cells on the new grid: new = at + old x k.
        val k = s.cell / cell
        val atX = (s.originX - originX) / cell; val atY = (s.originY - originY) / cell
        val dx0 = max(0, Math.round(atX + s.rect[0] * k).toInt()); val dy0 = max(0, Math.round(atY + s.rect[1] * k).toInt())
        val dx1 = min(grid.w, Math.round(atX + s.rect[2] * k).toInt()); val dy1 = min(grid.h, Math.round(atY + s.rect[3] * k).toInt())
        holding = false; content = null; lookStale = null; lookParts = null; lastWet = null
        if (dx1 > dx0 && dy1 > dy0) {
            // The part of the copy that lands there, in the copy's own texels.
            val w = s.rect[2] - s.rect[0]; val h = s.rect[3] - s.rect[1]
            val ux0 = (Math.round((dx0 - atX) / k).toInt() - s.rect[0]).coerceIn(0, w); val ux1 = (Math.round((dx1 - atX) / k).toInt() - s.rect[0]).coerceIn(0, w)
            val uy0 = (Math.round((dy0 - atY) / k).toInt() - s.rect[1]).coerceIn(0, h); val uy1 = (Math.round((dy1 - atY) / k).toInt() - s.rect[1]).coerceIn(0, h)
            if (ux1 > ux0 && uy1 > uy0) {
                // The same cells: an exact copy. Other cells: smoothed onto them (the copy is half floats, which filter).
                val filter = if (k == 1.0) GLES30.GL_NEAREST else GLES30.GL_LINEAR
                while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
                if (part == null) for ((store, t) in s.tex) for (dst in e.loadTargets(store)) {
                    e.blit(t, ux0, uy0, ux1, uy1, dst, dx0, dy0, dx1, dy1, filter)
                    if (filter != GLES30.GL_NEAREST && GLES30.glGetError() != GLES30.GL_NO_ERROR) e.blit(t, ux0, uy0, ux1, uy1, dst, dx0, dy0, dx1, dy1)
                } else {
                    // The cut's rectangle and fade in this sheet's cells; amounts are weighted, ratios and ages are kept.
                    val inner = floatArrayOf(((part.x0 - originX) / cell).toFloat(), ((part.y0 - originY) / cell).toFloat(),
                        ((part.x1 - originX) / cell).toFloat(), ((part.y1 - originY) / cell).toFloat())
                    val fade = (part.feather / cell).toFloat()
                    for ((store, t) in s.tex) for (dst in e.loadTargets(store))
                        e.blitWeighted(t, ux0, uy0, ux1, uy1, dst, dx0, dy0, dx1, dy1, inner, fade, CUT_CHANNELS.getValue(store), part.outer,
                            linear = filter != GLES30.GL_NEAREST)
                }
                content = floatArrayOf(dx0.toFloat(), dy0.toFloat(), dx1.toFloat(), dy1.toFloat())
                s.wetRect?.let { wr ->
                    val r = clamp(floatArrayOf((atX + wr[0] * k).toFloat(), (atY + wr[1] * k).toFloat(), (atX + wr[2] * k).toFloat(), (atY + wr[3] * k).toFloat()))
                    if (r[2] > r[0] && r[3] > r[1]) e.resumeWater(r)
                }
                holding = true
            }
        }
        e.takeDirty(); e.takeDirtyStores()
        lookStale = content; lastWet = e.wetRect; groundStale = true
        pace.reset()
        history.changed()
    }

    /** The stroke [begin] started is over: its one undo step. */
    fun strokeEnded() = history.strokeEnded()

    /** The stroke [begin] started is given up: the sheet is as it was before it, and no step is made. */
    fun strokeCancelled() { fineGrid(); history.strokeCancelled() }

    /**
     * One drawn frame: this frame's dabs ([batch], document px, or null), then as many water steps as the clock's pace wants
     * and the phone keeps up with ([WetSheetMath.stepsWanted], [WetSheetMath.Pace]), then the look of what changed.
     * [realMs]: how long the frame took to come round. [still]: the water stands (there is something to redo).
     * Returns true while water runs.
     */
    private var paceFrames = 0
    private var paceMs = 0f
    private var paceSteps = 0
    fun frame(batch: DabBatch?, paper: MediaPaperGl, base: WetConstants, slope: FloatArray, look: MediaLook, realMs: Float, still: Boolean): Boolean {
        engine?.let { cur -> if (holding && !cur.asleep) coarseGate(cur, batch, slope) }
        val e = engine ?: return false
        if (!holding || e.asleep) return false
        val input = batch?.takeIf { it.count > 0 }
        val run = input != null || (e.wetActive && !still)
        var parts: List<FloatArray>? = null
        if (run) {
            val pc = WetSheetMath.physicsCell(cell)
            e.slope = slope
            e.frameRealMs = realMs
            e.worldScale = WetSheetMath.worldScale(cell)
            e.runCapMmPerS = WetSheetMath.runCapMmPerS(flowSpeed)
            e.capSlack = wave
            // ATL-e step 3 trial: the owner's switch, read every frame (a pool sitting out is held exactly, so either way is safe).
            e.poolRates = MediaLayerEngine.poolRatesDefault
            // Only dampness left and the pen up: one long step a frame, frames a few a second ([resting]); the drying keeps
            // the clock's pace by the frame's real time (MediaLayerEngine's wet age).
            if (input != null) lively = 12 else if (lively > 0) lively--
            resting = lively == 0 && e.waterPhase == WaterCull.DAMP
            val steps = if (resting) 1 else pace.next(realMs, WetSheetMath.stepsWanted(realMs, pc, flowSpeed))
            e.wetFrame(input, paper, DOC_PX_PER_MM, WetSheetMath.constants(base, realMs, steps, pc), substeps = steps)
            if (PaperFibres.logPace) {
                paceFrames++; paceMs += realMs; paceSteps += steps
                if (paceFrames >= 60) {
                    android.util.Log.i(TAG, "sheet pace: ${"%.1f".format(paceMs / paceFrames)} ms a frame, ${"%.2f".format(paceSteps.toFloat() / paceFrames)} steps a frame, ${if (e.fibres) "paper fibres" else "plain water"}")
                    paceFrames = 0; paceMs = 0f; paceSteps = 0
                }
            }
            e.takeDirty(); e.takeDirtyStores()
            history.changed()
            parts = e.lastWaterParts
            // The water measured every few frames (which blocks hold any: the engine draws only those), and found dry twice
            // running it has dried: the sheet can go into the layer.
            e.takeWaterActivity()
            if (e.activitySeq != seenReading) {
                seenReading = e.activitySeq
                dryReadings = if (e.waterPhase == WaterCull.DRY && input == null && !e.inputPending) dryReadings + 1 else 0
            }
            if (++sinceReading >= READING_FRAMES && e.requestWaterActivity()) sinceReading = 0
            if (dryReadings >= 2 && e.wetActive && fineHeld == null) {
                dryReadings = 0
                e.dryNow(paper, DOC_PX_PER_MM)
                e.takeDirty(); e.takeDirtyStores()
                parts = null
                lookStale = union(lookStale, content)
                android.util.Log.i(TAG, "the wash has dried")
            }
            if (!memoryLogged && e.hasWaterTextures) {
                memoryLogged = true
                val bytes = runCatching { org.json.JSONObject(e.memoryReport()).optLong("totalBytes") }.getOrDefault(0L)
                android.util.Log.i(TAG, "sheet memory: ${bytes shr 20} MB for ${grid.w} x ${grid.h} cells")
            }
        }
        if (!e.wetActive) resting = false
        val wetNow = e.wetRect
        if (wetNow != null) content = union(content, wetNow)
        // The look where the state changed: the parts the water drew, or (drawn whole) its rectangle, and where the water was
        // a frame ago once more after it has gone: the dry look.
        if (run) { if (parts != null) lookParts = parts else lookStale = union(lookStale, union(wetNow, lastWet)) }
        lastWet = wetNow
        refresh(paper, look)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return e.wetActive && !still
    }

    /** Only dampness is left on the sheet and the pen is up: a few frames a second are enough ([frame]). */
    var resting = false
        private set
    private var lookParts: List<FloatArray>? = null
    private var seenReading = 0
    private var sinceReading = 0
    private var dryReadings = 0
    /** Frames since the brush last put water down, counted down from 12: the water is not treated as resting until 0. */
    private var lively = 0

    /** W1-MEDa: the grid the sheet should be on this frame ([CoarseRun]), and the move when it differs. */
    private fun coarseGate(cur: MediaLayerEngine, batch: DabBatch?, slope: FloatArray) {
        val seq = cur.activitySeq
        val fresh = coarseSeqOf === cur && seq != coarseSeq
        coarseSeq = seq; coarseSeqOf = cur
        val brush = (batch?.count ?: 0) > 0 || lively > 0
        val want = coarseRun.frame(MediaLayerEngine.coarseRunDefault && !coarseRefused, brush, CoarseRun.tilted(slope), fresh, cur.waterFlow)
        if (want && fineHeld == null && cur.wetActive) toCoarse() else if (!want) fineGrid()
    }

    /** The sheet's state onto the coarse engine; the full-detail one waits awake. False (and the trial rests) without memory. */
    private fun toCoarse(): Boolean {
        val e = engine ?: return false
        val madeAt = System.nanoTime(); val flow = e.waterFlow
        val c = coarseEngine ?: run {
            val m = MediaLayerEngine(shaders, atlasMode = false, coarseWater = true, fibres = e.fibres)
            try { m.init(grid.w, grid.h, 0f, 0f, 1f) } catch (x: GraphicsMemoryException) {
                android.util.Log.w(TAG, "coarse water: no graphics memory for its engine (${x.message}); the trial rests")
                runCatching { m.release() }; coarseRefused = true; return false
            }
            m.lookPaintOnly = true; m.cullWater = true; m.capInput = true; m.rimCells = WetSheetMath.RIM_CELLS
            m.prewarmSheet()
            m.also { coarseEngine = it }
        }
        if (c.asleep) try { c.wake() } catch (x: GraphicsMemoryException) {
            android.util.Log.w(TAG, "coarse water: no graphics memory to wake its engine (${x.message}); the trial rests")
            coarseRefused = true; return false
        }
        c.moveTo(originX, originY, (1.0 / cell).toFloat())
        c.worldScale = WetSheetMath.worldScale(cell)
        c.wetGran = gran
        c.takeState(e)
        dropFbos()
        fineHeld = e; engine = c
        history.changed()
        coarseSeqOf = null
        android.util.Log.i(TAG, "coarse water: the running wash moved onto 2 x 2 cells (flow ${"%.2f".format(flow)} mm/s) in ${(System.nanoTime() - madeAt) / 1_000_000} ms")
        return true
    }

    /** Back to full detail when the coarse engine holds the sheet: the full-detail engine takes the state back, the coarse one sleeps. */
    private fun fineGrid() {
        val f = fineHeld ?: return
        val c = engine ?: return
        val flow = c.waterFlow
        f.takeState(c)
        dropFbos()
        engine = f; fineHeld = null
        c.stopWater(); c.sleep()
        history.changed()
        coarseSeqOf = null
        android.util.Log.i(TAG, "coarse water: back to full detail (flow ${"%.2f".format(flow)} mm/s)")
    }

    /** Grid changes so far, both ways (bench). */
    val regrids: Long get() = listOfNotNull(engine, fineHeld, coarseEngine).sumOf { it.regrids }

    /** The ground and the look brought up to date (cheap when nothing is stale). */
    private fun refresh(paper: MediaPaperGl, look: MediaLook) {
        val e = engine ?: return
        if (groundStale) {
            groundStale = false
            val id = layerId
            if (id != null) {
                paint.layerLookInto(id, fboOn(e.groundTexture(), ground = true), grid.w, grid.h, originX, originY, docW, docH, plane)
                lookStale = union(lookStale, content)
            }
        }
        // One rectangle when something asked for it (it covers the parts too), else the parts the water drew this frame.
        val whole = lookStale?.let(::clamp)?.takeIf { it[2] > it[0] && it[3] > it[1] }
        val rects = if (whole != null) listOf(whole) else lookParts?.map(::clamp)?.filter { it[2] > it[0] && it[3] > it[1] }
        lookStale = null; lookParts = null
        if (rects.isNullOrEmpty()) return
        linearLook(e)
        e.bakePaper(paper)
        // No relief on the sheet: watercolour has next to no body, and the shadow march is most of a look's cost.
        val flat = MediaLook(look.paperColor, look.lamp, impasto = 0f, sheen = look.sheen, capMm = look.capMm)
        e.renderLook(rects, paper, flat, DOC_PX_PER_MM)
    }

    /** The newest wet brush's granulation (WetBrush.gran). */
    fun setGranulation(gran: Double) { engine?.wetGran = gran; this.gran = gran }
    private var gran = 1.0

    /** The layer's own pixels changed under the sheet (another step undone, a stroke on it): the paint is lit over them anew. */
    fun groundChanged(layer: String) { if (holding && layer == layerId) groundStale = true }

    /** What the canvas draws over the layer: the sheet's look, or null when it holds nothing. */
    fun overlay(): GlPaintEngine.LayerOverlay? {
        val e = engine ?: return null
        val id = layerId ?: return null
        if (!holding || e.asleep) return null
        return GlPaintEngine.LayerOverlay(id, e.lookTexture(), originX, originY, docW, docH,
            grain = if (debugPlain) 0f else (grainPrint * gran).toFloat(), cell = if (debugPlain) 1f else cell.toFloat(), plane = plane, pieces = pieces()?.map { p ->
                floatArrayOf(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat()) }, clip = clip)
    }

    /** The parts of the sheet's rectangle its plane owns (document px), or null when that is all of it ([region]). */
    private fun pieces(): List<DoubleArray>? {
        val r = region ?: return null
        val rect = doubleArrayOf(originX.toDouble(), originY.toDouble(), docW.toDouble(), docH.toDouble())
        return if (r.inside) WetSheetMath.piecesInside(rect, r.rects) else WetSheetMath.piecesOutside(rect, r.rects)
    }

    // ---- printing ----

    /** Everything on the sheet is dry and can go into the layer ([print]). */
    val dry: Boolean get() = holding && engine?.wetActive == false

    /**
     * Prints what the sheet holds into its layer's tiles, as the screen shows it, as one undo step, and empties the sheet.
     * Only when all of it is dry ([dry]); [settle] dries first. Returns the tiles written (0 when it held nothing to see).
     */
    fun print(paper: MediaPaperGl, look: MediaLook): Int {
        fineGrid()
        val e = engine ?: return 0
        if (!holding || e.wetActive || !paint.localHistory) return 0
        val printBegan = System.nanoTime()
        lookStale = union(lookStale, content)   // the dry look, whatever was drawn last
        refresh(paper, look)
        val o = overlay()
        val keys = if (o == null) emptyList() else coveredTiles(e)
        // Printed straight after the stroke that laid it: undoing the print leaves the sheet for that stroke's undo to fill.
        val before = if (history.newestIsStroke()) Was.AsIs else history.now()
        val mark = history.printBegan(before)
        val n = if (o != null) paint.printOverlay(o, keys, mark) else { paint.pushSheetStep(mark); 0 }
        empty()
        history.prune()
        // Ledger C8: how long the print took, to tell whether a very large wash needs it spread over several frames.
        android.util.Log.i(TAG, "printed: $n tiles of ${keys.size} under the sheet in ${(System.nanoTime() - printBegan) / 1_000_000} ms")
        return n
    }

    /**
     * Runs [body] with what the sheet holds stamped into its layer as the screen shows it this instant, then puts the
     * layer back: the sheet, its water and the history are untouched (GlPaintEngine.withOverlayStamped). A save taken
     * inside holds the wash, as it would be had it dried where it lies; the wash on the screen keeps running.
     */
    fun <T> stamped(paper: MediaPaperGl, look: MediaLook, body: () -> T): T {
        fineGrid()
        val e = engine
        if (e == null || !holding || e.asleep || settling || !paint.localHistory) return body()
        lookStale = union(lookStale, content)
        refresh(paper, look)
        val o = overlay() ?: return body()
        val keys = coveredTiles(e)
        android.util.Log.i(TAG, "saved as it stands: ${keys.size} tiles under the sheet, still wet")
        return paint.withOverlayStamped(o, keys, body)
    }

    /**
     * Whatever the sheet holds goes into the layer NOW, wet or dry: the water dries where it lies first. Before anything
     * else writes the layer, before a save, when the sheet is needed elsewhere. True when it held something.
     */
    fun settle(paper: MediaPaperGl, look: MediaLook): Boolean {
        fineGrid()
        val e = engine ?: return false
        if (!holding || settling) return false
        if (!paint.localHistory || paint.strokeInProgress || paint.mediaStrokeInProgress) {
            android.util.Log.w(TAG, "the sheet cannot be printed now (a stroke is open, or the history is not this engine's): it stays")
            return false
        }
        settling = true
        try {
            if (e.asleep) e.wake()
            if (e.wetActive) {
                e.dryNow(paper, DOC_PX_PER_MM)
                e.takeDirty(); e.takeDirtyStores()
                history.changed()
            }
            print(paper, look)
        } finally { settling = false }
        return true
    }
    private var settling = false

    /** Bench only: the water dries where it lies and NOTHING is printed, so a screenshot of the dry sheet can be compared with its print. */
    fun dryOnly(paper: MediaPaperGl) {
        fineGrid()
        val e = engine ?: return
        if (!holding || !e.wetActive) return
        e.dryNow(paper, DOC_PX_PER_MM)
        e.takeDirty(); e.takeDirtyStores()
        lookStale = union(lookStale, content)
        history.changed()
    }
    private var memoryLogged = false

    /** The sheet holds nothing: its engine is cleared where it lies. */
    private fun empty() {
        resting = false; lookParts = null; dryReadings = 0
        engine?.let { e -> if (!e.asleep) { e.stopWater(); e.moveTo(originX, originY, (1.0 / cell).toFloat()) } }
        holding = false; content = null; lookStale = null; lastWet = null
        history.changed()
    }

    /**
     * The smallest rectangle (cells) that holds everything on the sheet: the paint its look shows (the alpha, read back) and
     * the water or dampness last measured (clear water shows no paint). Null when it holds nothing to see or to run.
     */
    private fun tightContent(e: MediaLayerEngine, paper: MediaPaperGl, look: MediaLook): FloatArray? {
        val c = content?.let(::clamp) ?: return null
        lookStale = union(lookStale, content)
        refresh(paper, look)
        val x0 = floor(c[0]).toInt(); val y0 = floor(c[1]).toInt(); val x1 = ceil(c[2]).toInt(); val y1 = ceil(c[3]).toInt()
        val w = x1 - x0; val h = y1 - y0
        if (w <= 0 || h <= 0) return null
        val t0 = System.nanoTime()
        val px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboOn(e.lookTexture(), ground = false))
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
        GLES30.glReadPixels(x0, y0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        val t1 = System.nanoTime()
        var bx0 = Int.MAX_VALUE; var by0 = Int.MAX_VALUE; var bx1 = Int.MIN_VALUE; var by1 = Int.MIN_VALUE
        for (y in 0 until h) {
            var i = y * w * 4 + 3
            for (x in 0 until w) {
                if (px.get(i).toInt() != 0) { if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y }
                i += 4
            }
        }
        var out: FloatArray? = if (bx1 < bx0) null else floatArrayOf((x0 + bx0 - 1).toFloat(), (y0 + by0 - 1).toFloat(), (x0 + bx1 + 2).toFloat(), (y0 + by1 + 2).toFloat())
        // Blocks of 16 cells that held water or dampness at the last measurement.
        val a = e.lastActivity
        val bw = grid.w / 16; val bh = grid.h / 16
        if (a != null && a.size >= bw * bh * 4) for (by in 0 until bh) for (bx in 0 until bw) {
            val i = (by * bw + bx) * 4
            if (a[i] > 0f || a[i + 1] > 0f) out = union(out, floatArrayOf(bx * 16f, by * 16f, bx * 16f + 16f, by * 16f + 16f))
        }
        android.util.Log.i(TAG, "tight content: $w x $h cells read back (${w * h * 4 shr 10} KB) in ${"%.1f".format((t1 - t0) / 1e6)} ms, scanned in ${"%.1f".format((System.nanoTime() - t1) / 1e6)} ms")
        return out?.let(::clamp)
    }

    /**
     * The layer tiles the look has any paint over: the look's alpha read back once (it is small: the sheet is a megapixel)
     * and scanned tile by tile, a cell further than each tile's own, because the look is drawn smoothed between cells.
     */
    private fun coveredTiles(e: MediaLayerEngine): List<Long> {
        val c = content?.let(::clamp) ?: return emptyList()
        val x0 = floor(c[0]).toInt(); val y0 = floor(c[1]).toInt(); val x1 = ceil(c[2]).toInt(); val y1 = ceil(c[3]).toInt()
        val w = x1 - x0; val h = y1 - y0
        if (w <= 0 || h <= 0) return emptyList()
        val t0 = System.nanoTime()
        val px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboOn(e.lookTexture(), ground = false))
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
        GLES30.glReadPixels(x0, y0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        val t1 = System.nanoTime()
        val t = Tiles.SIZE
        val own = pieces()
        val out = ArrayList<Long>()
        val tx0 = floor((originX + (x0 - 2) * cell) / t).toInt(); val tx1 = floor((originX + (x1 + 2) * cell) / t).toInt()
        val ty0 = floor((originY + (y0 - 2) * cell) / t).toInt(); val ty1 = floor((originY + (y1 + 2) * cell) / t).toInt()
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            if (own != null && !WetSheetMath.tileTouches(tx, ty, t, own)) continue   // the plane owns nothing of this tile
            val cx0 = max(x0, floor((tx * t - originX) / cell).toInt() - 2); val cx1 = min(x1, ceil(((tx + 1) * t - originX) / cell).toInt() + 2)
            val cy0 = max(y0, floor((ty * t - originY) / cell).toInt() - 2); val cy1 = min(y1, ceil(((ty + 1) * t - originY) / cell).toInt() + 2)
            var hit = false
            var y = cy0
            while (y < cy1 && !hit) {
                var i = ((y - y0) * w + (cx0 - x0)) * 4 + 3
                val end = ((y - y0) * w + (cx1 - x0)) * 4 + 3
                while (i < end) { if (px.get(i).toInt() != 0) { hit = true; break }; i += 4 }
                y++
            }
            if (hit) out.add(Tiles.key(tx, ty))
        }
        android.util.Log.i(TAG, "covered tiles: $w x $h cells read back (${w * h * 4 shr 10} KB) in ${"%.1f".format((t1 - t0) / 1e6)} ms, scanned in ${"%.1f".format((System.nanoTime() - t1) / 1e6)} ms; ${out.size} tiles")
        return out
    }

    // ---- history: what the sheet held, by the undo log's marks ----

    /** The sheet's state at some moment. */
    private sealed class Was {
        /** It held nothing. */
        object Empty : Was()
        /** Leave it as it is (a print straight after its stroke: that stroke's own undo fills the sheet). */
        object AsIs : Was()
        /** What it held is no longer kept (the memory cap, or the graphics restarted): the history ends at this step. */
        object Lost : Was()
        class Held(val snap: Snap) : Was()
    }

    /** A copy of the sheet's state: its paint (and water, while wet) over [rect] (cells), as half floats, with where it lay. */
    private class Snap(val layer: String, val plane: String?, val originX: Float, val originY: Float, val cell: Double, val grid: WetSheetMath.Grid,
                       val rect: IntArray, val tex: Map<String, Int>, val wetRect: FloatArray?, val bytes: Long) { var refs = 0 }

    private class Rec(var before: Was, var after: Was? = null)

    private inner class History {
        private val recs = java.util.TreeMap<Long, Rec>()
        private var serial = 0L
        /** The snapshot the sheet's state equals right now, when one was taken or put back and nothing has changed since. */
        private var live: Snap? = null
        private var pending: Was? = null

        fun changed() { live?.let(::release); live = null }

        /** The sheet's state now, kept (one copy however many steps point at it). */
        fun now(): Was {
            if (!holding) return Was.Empty
            live?.let { return Was.Held(retain(it)) }
            val s = try { capture() } catch (x: GraphicsMemoryException) {
                android.util.Log.e(TAG, "no graphics memory to keep the sheet for undo: ${x.message}"); null
            } ?: return Was.Lost
            live = retain(s)
            return Was.Held(retain(s))
        }

        /**
         * [now]; when the copy cannot be made, once more after every older copy kept for undo is let go (those steps can
         * no longer go back: the history ends there, as at the memory cap). [spare]'s copies stay.
         */
        fun nowOrShed(spare: Rec? = null): Was {
            val first = now()
            if (first !== Was.Lost) return first
            var freed = false
            for (rec in recs.values) {
                if (rec === spare) continue
                val b = rec.before
                if (b is Was.Held) { drop(b); rec.before = Was.Lost; freed = true }
            }
            if (!freed) return Was.Lost
            android.util.Log.w(TAG, "older undo copies of the sheet were let go to keep the sheet as it is now")
            return now()
        }

        fun strokeBegan(before: Was) { pending?.let(::drop); pending = before }

        fun strokeEnded() {
            val before = pending ?: return
            pending = null
            if (!paint.localHistory) { drop(before); return }
            val mark = WetSheetMath.strokeMark(++serial)
            recs[mark] = Rec(before)
            paint.pushSheetStep(mark)
            prune()
        }

        fun strokeCancelled() {
            val before = pending ?: return
            pending = null
            // What cannot be put back stays as painted: a stray mark is the lesser harm, the wash under it is kept.
            if (!put(before)) android.util.Log.e(TAG, "a cancelled stroke could not be taken off the sheet: the sheet stays as painted")
            drop(before)
        }

        fun newestIsStroke(): Boolean = paint.newestSheetMark()?.let { !WetSheetMath.isPrintMark(it) && recs[it] != null } == true

        fun printBegan(before: Was): Long {
            val mark = WetSheetMath.printMark(++serial)
            recs[mark] = Rec(before)
            return mark
        }

        /** The state before the step carrying [mark] again, as a new step (its mark), what is there now kept; null: it could not. */
        fun takeBack(mark: Long): Long? {
            val was = recs[mark]?.before ?: return null
            if (was === Was.AsIs || !ready(mark, forward = false)) return null
            val now = now()
            if (now === Was.Lost) return null
            if (!put(was)) { drop(now); return null }
            return WetSheetMath.strokeMark(++serial).also { recs[it] = Rec(now) }
        }

        /** The undo log undid ([forward] false) or redid the step carrying [mark]. */
        fun moved(mark: Long, forward: Boolean) {
            val rec = recs[mark]
            if (rec == null) { android.util.Log.w(TAG, "a sheet step with nothing kept for it ($mark) was ${if (forward) "redone" else "undone"}"); return }
            if (forward) {
                rec.after?.let { if (!put(it)) android.util.Log.e(TAG, "the sheet could not follow a redo ($mark): it stays as it is") }
                return
            }
            rec.after?.let(::drop)
            rec.after = now()
            if (!put(rec.before)) android.util.Log.e(TAG, "the sheet could not follow an undo ($mark): it stays as it is")
        }

        /**
         * What the history buttons show (LEDGER C2): the step carrying [mark] can no longer go back ([forward] false) or
         * forward, because what it needs was let go ([Was.Lost]: the memory cap, a restart of the graphics) or never kept.
         * Changes nothing: [ready] makes copies and engines, this only looks.
         */
        fun lost(mark: Long, forward: Boolean): Boolean {
            val rec = recs[mark] ?: return !forward
            return (if (forward) rec.after else rec.before) === Was.Lost
        }

        /**
         * Asked BEFORE the undo log undoes ([forward] false) or redoes the step carrying [mark]: true when the sheet can
         * follow, and everything that could fail is done here, while the log has not moved (Codex audit ENG-02,
         * 2026-11-15: the log moved first, the sheet's engine for the other state could not be made, and the wash was
         * gone from the screen with the history a step on). What the sheet holds now is kept (an undo's way forward
         * again), and the sheet's engine is the one the other state needs, awake. False: nothing has changed.
         */
        fun ready(mark: Long, forward: Boolean): Boolean {
            val rec = recs[mark] ?: return forward   // an undo with nothing kept for it cannot go back; a redo has nothing to put
            if ((if (forward) rec.after else rec.before) === Was.Lost) return false
            val cur = nowOrShed(spare = rec)
            if (cur === Was.Lost) return false
            try {
                val target = if (forward) rec.after else rec.before
                // A print made straight after its stroke goes back together with that stroke: both or neither.
                if (!forward && target === Was.AsIs && WetSheetMath.isPrintMark(mark)) {
                    val under = recs.lowerKey(mark)
                    if (under != null && !WetSheetMath.isPrintMark(under) && !ready(under, false)) return false
                }
                val snap = (target as? Was.Held)?.snap ?: return true
                return engineFor(snap.grid, cur)
            } finally { drop(cur) }
        }

        /** The sheet's engine has [g] cells and is awake; when that cannot be, it is as it was (holding [cur]) and false. */
        private fun engineFor(g: WetSheetMath.Grid, cur: Was): Boolean {
            val e = engine
            if (e != null && grid == g) {
                if (!e.asleep) return true
                return try { e.wake(); true } catch (x: GraphicsMemoryException) {
                    android.util.Log.e(TAG, "no graphics memory to wake the wet sheet for the history: ${x.message}"); false
                }
            }
            val oldGrid = grid
            releaseEngine()
            newEngine(g)?.let { engine = it; grid = g; return true }
            // Back to the engine it had, holding what it held (kept in [cur], which the released engine no longer has).
            if (e != null) engine = newEngine(oldGrid)
            if (cur is Was.Held && !restore(cur.snap)) {
                android.util.Log.e(TAG, "the wash could not be shown again after a failed undo or redo")
                holding = false; content = null; lookStale = null; lastWet = null
                changed()
            }
            return false
        }

        private fun put(was: Was): Boolean = when (was) {
            Was.Empty -> { if (holding) empty(); true }
            // Nothing is kept to put back. Never the empty sheet in its place: that erased the wash (ENG-01).
            Was.Lost -> false
            Was.AsIs -> true
            is Was.Held -> if (restore(was.snap)) { changed(); live = retain(was.snap); true } else false
        }

        /** Lets go of what the undo log no longer holds, and of the oldest copies past the memory cap. */
        fun prune() {
            val alive = paint.sheetMarks()
            val it = recs.entries.iterator()
            while (it.hasNext()) { val (mark, rec) = it.next(); if (mark !in alive) { drop(rec.before); rec.after?.let(::drop); it.remove() } }
            var held = bytes()
            for (rec in recs.values) {
                if (held <= SNAPSHOT_CAP_BYTES) break
                val b = rec.before
                if (b is Was.Held) { drop(b); rec.before = Was.Lost; held = bytes(); android.util.Log.i(TAG, "undo copy let go at the cap: that step can no longer be undone") }
            }
        }

        fun heldBytes(): Long = bytes()

        private fun bytes(): Long {
            val seen = HashSet<Snap>()
            for (rec in recs.values) { (rec.before as? Was.Held)?.let { seen.add(it.snap) }; (rec.after as? Was.Held)?.let { seen.add(it.snap) } }
            live?.let { seen.add(it) }
            return seen.sumOf { it.bytes }
        }

        /** A state from [now] that no step took after all. */
        fun letGo(was: Was) = drop(was)

        private fun retain(s: Snap): Snap { s.refs++; return s }
        private fun release(s: Snap) { if (--s.refs <= 0) MediaTex.deleteTex(*s.tex.values.toIntArray()) }
        private fun drop(was: Was) { if (was is Was.Held) release(was.snap) }

        /** Everything goes ([deleteTextures] false: the context they lived in is gone already). */
        fun clear(deleteTextures: Boolean) {
            if (deleteTextures) {
                val seen = HashSet<Snap>()
                for (rec in recs.values) { (rec.before as? Was.Held)?.let { seen.add(it.snap) }; (rec.after as? Was.Held)?.let { seen.add(it.snap) } }
                (pending as? Was.Held)?.let { seen.add(it.snap) }
                live?.let { seen.add(it) }
                for (s in seen) MediaTex.deleteTex(*s.tex.values.toIntArray())
            }
            recs.clear(); live = null; pending = null
        }
    }

    /** A copy of what the sheet holds now. */
    private fun capture(): Snap? {
        val e = engine ?: return null
        val id = layerId ?: return null
        e.finishWaterJob()
        if (e.inputPending) android.util.Log.w(TAG, "the sheet is copied with brush input the water has not taken in yet")
        val c = content?.let(::clamp)
        val r = if (c == null) intArrayOf(0, 0, 1, 1) else intArrayOf(floor(c[0]).toInt(), floor(c[1]).toInt(), ceil(c[2]).toInt(), ceil(c[3]).toInt())
        val w = max(1, r[2] - r[0]); val h = max(1, r[3] - r[1])
        val stores = if (e.wetActive) listOf("p0", "p1", "w0", "w1") else listOf("p0", "p1")
        val tex = LinkedHashMap<String, Int>()
        try {
            if (failKeeps > 0) { failKeeps--; throw GraphicsMemoryException("failed by the probe") }
            for (s in stores) {
                val src = e.current(s) ?: continue
                val t = MediaTex.make(w, h, filter = GLES30.GL_NEAREST)
                tex[s] = t
                e.blit(src, r[0], r[1], r[0] + w, r[1] + h, t, 0, 0, w, h)
            }
        } catch (x: GraphicsMemoryException) {
            MediaTex.deleteTex(*tex.values.toIntArray())
            throw x
        }
        val snap = Snap(id, plane, originX, originY, cell, grid, intArrayOf(r[0], r[1], r[0] + w, r[1] + h), tex, e.wetRect?.copyOf(),
            w.toLong() * h * 8 * tex.size)
        logKeep(e, r, w, h, snap.bytes)
        return snap
    }

    /**
     * Codex audit round 4, WET-UNDO: what one undo copy of the sheet costs, and how much of it the water could have changed
     * since the last copy (the 16-cell blocks its last measurement found water or dampness in: the blocks its passes draw).
     * The rest is what copy-on-write blocks would save. Log only.
     */
    private fun logKeep(e: MediaLayerEngine, r: IntArray, w: Int, h: Int, bytes: Long) {
        val a = e.lastActivity
        val bw = grid.w / 16; val bh = grid.h / 16
        var boxBlocks = 0; var wetBlocks = 0
        for (by in r[1] / 16..(r[1] + h - 1) / 16) for (bx in r[0] / 16..(r[0] + w - 1) / 16) {
            boxBlocks++
            val i = (by * bw + bx) * 4
            if (a != null && bx < bw && by < bh && i + 1 < a.size && (a[i] > 0f || a[i + 1] > 0f)) wetBlocks++
        }
        android.util.Log.i(TAG, "undo copy: $w x $h cells, ${bytes shr 10} KB; water in $wetBlocks of $boxBlocks blocks; " +
            "sheet ${grid.w} x ${grid.h}; history holds ${history.heldBytes() shr 10} KB of ${SNAPSHOT_CAP_BYTES shr 10} KB")
    }

    /** Bench only (WetSheetFailureProbe): the next copies of the sheet, the next sheet engines, fail as with no graphics memory. */
    internal var failKeeps = 0
    internal var failEngines = 0

    /**
     * A sheet engine whose programs are compiled ahead, one an idle moment ([prewarmStep]); the next sheet takes it over. The
     * first wash of a session compiled them all at once: 1.26 s of waiting on the Note 9 (MEDIA-SPEED MED-d, 12-09).
     */
    private var warm: MediaLayerEngine? = null

    /** GL thread, an idle moment (MediaCanvas.prewarmStep, after the atlas's programs): one more program. True while more. */
    fun prewarmStep(): Boolean {
        if (engine != null) return false
        warm?.let { if (it.fibres != PaperFibres.on || it.quickTilt != MediaLayerEngine.quickTiltDefault) { it.releasePrograms(); warm = null } }
        val e = warm ?: MediaLayerEngine(shaders, atlasMode = false, coarseWater = false, fibres = PaperFibres.on).also { warm = it }
        return e.compileNext()
    }

    /** A sheet engine of [g] cells, or null when the phone has no graphics memory for it (said in the log). */
    private fun newEngine(g: WetSheetMath.Grid): MediaLayerEngine? {
        val ahead = warm; warm = null
        val made = ahead?.takeIf { it.fibres == PaperFibres.on && it.quickTilt == MediaLayerEngine.quickTiltDefault }
            ?: MediaLayerEngine(shaders, atlasMode = false, coarseWater = false, fibres = PaperFibres.on).also { ahead?.releasePrograms() }
        try {
            if (failEngines > 0) { failEngines--; throw GraphicsMemoryException("failed by the probe") }
            made.init(g.w, g.h, 0f, 0f, 1f)
        } catch (x: GraphicsMemoryException) {
            android.util.Log.e(TAG, "no graphics memory for a wet sheet of ${g.w} x ${g.h} cells: ${x.message}")
            runCatching { made.release() }
            return null
        }
        made.lookPaintOnly = true; made.cullWater = true; made.capInput = true; made.rimCells = WetSheetMath.RIM_CELLS
        made.prewarmSheet()
        return made
    }

    /**
     * The sheet holds [s] again, where it lay; water that was running may run on. False when it could not be (no graphics
     * memory for its engine): the sheet is then as it was. The history asks [History.ready] first, so that is not met there.
     */
    private fun restore(s: Snap): Boolean {
        if (engine == null || grid != s.grid) {
            // The engine it has stays until the other one exists: a failure here must not cost what the sheet holds.
            val made = newEngine(s.grid) ?: return false
            releaseEngine()
            engine = made; grid = s.grid
        }
        val e = engine!!
        if (e.asleep) try { e.wake() } catch (x: GraphicsMemoryException) {
            android.util.Log.e(TAG, "no graphics memory to wake the wet sheet: ${x.message}")
            return false
        }
        e.stopWater()
        layerId = s.layer; plane = s.plane; region = paint.planeRegion(s.layer, s.plane)
        cell = s.cell; originX = s.originX; originY = s.originY
        e.moveTo(originX, originY, (1.0 / cell).toFloat())
        e.worldScale = WetSheetMath.worldScale(cell)
        val w = s.rect[2] - s.rect[0]; val h = s.rect[3] - s.rect[1]
        for ((store, t) in s.tex) for (dst in e.loadTargets(store)) e.blit(t, 0, 0, w, h, dst, s.rect[0], s.rect[1], s.rect[2], s.rect[3])
        s.wetRect?.let { e.resumeWater(it) }
        e.takeDirty(); e.takeDirtyStores()
        content = floatArrayOf(s.rect[0].toFloat(), s.rect[1].toFloat(), s.rect[2].toFloat(), s.rect[3].toFloat())
        lookStale = content; lastWet = e.wetRect; groundStale = true
        holding = true
        pace.reset()
        return true
    }

    /** The undo log undid or redid a step carrying a sheet mark ([GlPaintEngine.onSheetHistory]). */
    fun historyMoved(mark: Long, forward: Boolean) { fineGrid(); history.moved(mark, forward) }

    /** [GlPaintEngine.takeBackNewest]. */
    fun takeBack(mark: Long): Long? { fineGrid(); return history.takeBack(mark) }

    /** [GlPaintEngine.sheetUndoBlocked]: asked before the log moves; everything that could fail is done in it ([History.ready]). */
    fun undoBlocked(mark: Long): Boolean = !history.ready(mark, forward = false)

    /** [GlPaintEngine.sheetRedoBlocked]. */
    fun redoBlocked(mark: Long): Boolean = !history.ready(mark, forward = true)

    /** [GlPaintEngine.sheetStepLost]: the step carrying [mark] cannot go back ([forward] false) or forward any more. Only looks. */
    fun stepLost(mark: Long, forward: Boolean): Boolean = history.lost(mark, forward)

    // ---- housekeeping ----

    /** Empty and unused for a while: the sheet's textures go (its programs stay; the next stroke wakes it). */
    fun releaseIfIdle(nowMs: Long) {
        val e = engine ?: return
        if (holding || e.asleep) { idleSince = 0L; return }
        if (idleSince == 0L) { idleSince = nowMs; return }
        if (nowMs - idleSince > IDLE_RELEASE_MS) { dropFbos(); e.sleep(); idleSince = 0L }
    }

    /** The paper textures the sheet's engine reads: not to be collected while it does (GlPaintEngine.registerPaperTextureBorrower). */
    fun borrowedPaper(): Set<Int> = listOfNotNull(engine, fineHeld, coarseEngine).flatMap { it.borrowedPaperTextureHandles() }.toSet()

    /** Bytes of graphics memory the sheet's engine holds now, by its own count (bench). */
    fun memoryReport(): String? = engine?.takeIf { !it.asleep }?.memoryReport()

    private fun fboOn(tex: Int, ground: Boolean): Int {
        if (ground) {
            if (groundFboTex != tex) { if (groundFbo != 0) MediaTex.deleteFbo(groundFbo); groundFbo = MediaTex.fbo(tex); groundFboTex = tex }
            return groundFbo
        }
        if (lookFboTex != tex) { if (lookFbo != 0) MediaTex.deleteFbo(lookFbo); lookFbo = MediaTex.fbo(tex); lookFboTex = tex }
        return lookFbo
    }

    private var linearTex = 0
    /** The look is magnified onto the screen and into the tiles: smoothly. */
    private fun linearLook(e: MediaLayerEngine) {
        val t = e.lookTexture()
        if (t == linearTex) return
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        linearTex = t
    }

    private fun dropFbos() {
        if (lookFbo != 0) MediaTex.deleteFbo(lookFbo)
        if (groundFbo != 0) MediaTex.deleteFbo(groundFbo)
        lookFbo = 0; lookFboTex = 0; groundFbo = 0; groundFboTex = 0; linearTex = 0
    }

    private fun releaseEngine() {
        fineGrid()
        dropFbos()
        engine?.release()
        engine = null
        coarseEngine?.release(); coarseEngine = null; coarseRun.reset(); coarseRefused = false
    }

    /** The canvas closing or another drawing opening: everything goes, unprinted paint too (the caller settled first if it wanted it). */
    fun release() {
        history.clear(deleteTextures = true)
        releaseEngine()
        warm?.releasePrograms(); warm = null
        layerId = null; holding = false; content = null; lookStale = null; lastWet = null
    }

    /** The context these GL names came from is gone: forget them without deleting. */
    fun forget() {
        history.clear(deleteTextures = false)
        engine = null; warm = null; coarseEngine = null; fineHeld = null; coarseRun.reset(); coarseSeqOf = null
        lookFbo = 0; lookFboTex = 0; groundFbo = 0; groundFboTex = 0; linearTex = 0
        layerId = null; holding = false; content = null; lookStale = null; lastWet = null
    }

    private fun clamp(r: FloatArray) = floatArrayOf(max(r[0], 0f), max(r[1], 0f), min(r[2], grid.w.toFloat()), min(r[3], grid.h.toFloat()))

    private fun union(a: FloatArray?, b: FloatArray?): FloatArray? = when {
        a == null -> b?.copyOf()
        b == null -> a
        else -> floatArrayOf(min(a[0], b[0]), min(a[1], b[1]), max(a[2], b[2]), max(a[3], b[3]))
    }

    companion object {
        private const val TAG = "JoyBrushSheet"
        /** How much of the view, from its middle outward, must lie on the sheet for it to stay where it is. */
        const val VIEW_SHARE = 0.9
        /** A stroke that starts closer than this many cells to the sheet's edge is off it. */
        const val EDGE_MARGIN_CELLS = 24
        /** The most graphics memory the copies kept for undo may take; past it the oldest go and undo ends there. */
        const val SNAPSHOT_CAP_BYTES = 128L * 1024 * 1024
        private const val IDLE_RELEASE_MS = 20_000L
        /** Frames between the water's measurements. */
        private const val READING_FRAMES = 4

        /** The owner's switch (the ⋯ menu) and the bench's `jb_wet_sheet`: watercolour on the wet sheet. */
        @Volatile @JvmStatic var enabled = false

        /** Cells along the sheet's long side: the owner's Water detail switch (Detailed or Fast). */
        @Volatile @JvmStatic var longCells = WetSheetMath.LONG_DETAILED

        /** The owner's dial: how fast running water may travel, 1 = as approved in the lab (WetSheetMath.runCapMmPerS). */
        @Volatile @JvmStatic var flowSpeed = 1.0

        /**
         * How strongly the paper's fine grain is worked into the sheet's look where a cell is wider than a pixel
         * (GlPaintEngine.LayerOverlay.grain, times the brush's own granulation): 0 = the plain smooth look, 1 = strong.
         * 0.5 reads as paper at 100 % without looking sandy at the zoom it was painted at (Note 9, 2026-11-11; the owner
         * has the comparison). The bench's `jb_sheet_grain`.
         */
        @Volatile @JvmStatic var grainPrint = 0.5

        /**
         * How uneven a quick wash is laid (MediaLayerEngine.capSlack): 0 = perfectly even, [WAVE_LITTLE] = a faint scallop
         * here and there (the default: the owner, 2026-11-11, "a tiny bit ... makes the paper look a little wavy"),
         * [WAVE_MORE] = plainly hand-laid. The ⋯ menu's "Wash" row; the bench's `jb_sheet_wave`.
         */
        @Volatile @JvmStatic var wave = WAVE_LITTLE
        const val WAVE_LITTLE = 0.12
        const val WAVE_MORE = 0.35

        /** Debug bench only (`jb_sheet_print_hold_ms`): a dry sheet waits this long before it is printed (0 in the app). */
        @Volatile @JvmStatic var printHoldMs = 0L

        /**
         * How wide the fade of a feathered cut is, in the new sheet's cells ([cutCarry]): the wash is fully wet this far
         * inside the sheet's rim and fully set at the rim.
         */
        const val FEATHER_CELLS = 48

        /** Which channels of each kept store hold an amount (weighted by a cut) and which a ratio or an age (kept as they are). */
        private val CUT_CHANNELS = mapOf(
            "p0" to floatArrayOf(1f, 1f, 1f, 1f),   // pigment on the paper (K) and its volume
            "p1" to floatArrayOf(1f, 1f, 1f, 0f),   // pigment on the paper (S); how soluble it is
            "w0" to floatArrayOf(1f, 1f, 0f, 0f),   // water, dampness; the wet age
            "w1" to floatArrayOf(1f, 1f, 1f, 1f),   // pigment in the water
        )

        /**
         * The view moved and the wash is too wide to come along whole: true = the part in view stays wet and the rest sets
         * ([cutCarry]); false = all of it sets, as before 2026-11-13. The bench's `jb_sheet_cut`.
         */
        @Volatile @JvmStatic var cutOnMove = true

        /** Debug bench only (`jb_sheet_plain`): the overlay drawn with the plain tile shader (no grain, bilinear), to time what the grain shader costs. */
        @Volatile @JvmStatic var debugPlain = false

        /** Debug bench only (`jb_sheet_cell`): the cell in document px whatever the zoom. */
        @Volatile @JvmStatic var forcedCell: Int? = null
    }
}

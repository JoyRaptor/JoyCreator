package cc.joycreator.joybrush.androidkit.select

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.tools.CanvasTool
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.LineBend
import cc.joycreator.joybrush.core.select.LineDensify
import cc.joycreator.joybrush.core.select.LineGroups
import cc.joycreator.joybrush.core.select.LineLasso
import cc.joycreator.joybrush.core.select.LineTransform
import cc.joycreator.joybrush.core.select.SelectRouter
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.select.SelectionMaskAdmission
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.select.SelectionLine
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeEdit
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.StrokePicker
import kotlin.math.hypot

/**
 * JB-5.20e — the Select tool on the canvas ([CanvasTool]). It turns MotionEvents into [SelectRouter] calls, the
 * router's intents into [SelectionState] changes and [SelectionHost] edits, and keeps the model the overlays draw:
 * the loop being drawn, the glow, the crosshair, the nudge ring, the tip dots. The Studio box (`TransformOverlayView`)
 * owns the handles and the body; it reaches this tool through [beginBox] / [boxTo] / [commitBox] (the box host in
 * joybrush-android). Main thread.
 *
 * Every edit is ONE undo step through the host; picking, cycling, previews and chips are never steps (spec D20).
 */
class SelectTool(
    private val host: SelectionHost,
    /** Screen px per dp. */
    private val density: Float,
    /** JbCanvasView.penHasBeenSeen. */
    private val penSeen: () -> Boolean,
) : CanvasTool {

    /** Detached observation for the cross-module debug bench; no host editing or raw recipes escape. */
    data class BenchLine(val address: LineAddress, val geometry: cc.joycreator.joybrush.core.vector.InkLine)

    fun benchActiveLines(): List<BenchLine> = host.activeLines().map { line ->
        val g = line.geometry
        BenchLine(line.address, g.copy(xs = g.xs.copyOf(), ys = g.ys.copyOf(), halfWidths = g.halfWidths.copyOf()))
    }

    /** What the Select UI listens to (the controller in joybrush-android). */
    interface Listener {
        /** The selection changed, or ended ([selection] is null). */
        fun selectionChanged()
        /** Something only the overlay draws changed (loop, glow, crosshair, ring, tips). */
        fun overlayChanged()
        /** [lookingAtColour] changed. */
        fun lookingChanged() {}
    }

    var listener: Listener? = null

    // ── settings, from the owner's §K picks and Settings (the controller sets them) ──

    /** The Select tool is in the hand. False while a brush is chosen and a selection lives (the pen-button lasso). */
    var selectToolInHand = true
        set(value) {
            if (field && !value) tapSerial++   // another tool was taken: an answer still on its way is for nobody
            field = value
        }
    /** DAY-1: with Select in the hand, a tap on a picture picks it up (off: only lines, as before 12-25). */
    var tapPicksPictures = true
    /** The paint selected is a whole picture (tapped, brought in, or Select all paint), not a loop cut out of one. */
    var wholePicture = false
        private set
    private var nextIsWhole = false
    private var tapSerial = 0
    /** K18: one finger after the pen selects (default: it pans). */
    var fingerSelects = false
    /** JB-FINGERS: what one finger does beside a brush: nudge a line, pick with a tap, lift the crosshair with a hold. */
    var fingerNudges = false
    var fingerTapSelects = false
    var fingerHoldSelects = false
    /** P4 B: a still finger lifts the crosshair (with a brush in hand, only when that is the hold's job). */
    var crosshair = true
    /** Concepts parity: a Select drag makes a rectangle instead of a lasso (Select settings, "Lasso | Box"). */
    var shape: cc.joycreator.joybrush.core.select.SelectShape = cc.joycreator.joybrush.core.select.SelectShape.LASSO
    /** P6 A: the ＋ chip. */
    var addArmed = false
        set(value) { field = value; if (value) cutArmed = false }
    /** DAY-5: the − chip: loops cut out of the paint selected. */
    var cutArmed = false
        set(value) { field = value; if (value) addArmed = false }
    /** DAY-9: a tap selects the paint of the colour under it, as far as it joins up. */
    var tapPicksColour = false
    /** How close a colour counts, as last set. */
    var colourReach = cc.joycreator.joybrush.core.select.ColourPick.REACH
        private set
    private class ColourTap(val x: Float, val y: Float, val base: List<Pt>?, val cut: Boolean, val made: List<Pt>)
    private var colourTap: ColourTap? = null
    /** What is selected came from a tap on a colour, so [reachFor] can still change how much it took. */
    val colourPicked: Boolean get() = colourTap?.made?.let { it === (state.current as? SelectionState.Pixels)?.loop } == true

    /** The last tap again, with a longer or shorter reach. */
    fun reachFor(reach: Float) {
        colourReach = reach.coerceIn(cc.joycreator.joybrush.core.select.ColourPick.REACHES)
        val t = colourTap?.takeIf { colourPicked } ?: return
        tapSerial++
        pickColour(t.x, t.y, t.base, t.cut)
    }

    /** DAY-13: a tap on a colour is being answered; on a large layer that takes a while. */
    var lookingAtColour = false
        private set
    private var looks = 0

    private fun looking(on: Boolean) {
        if (lookingAtColour == on) return
        lookingAtColour = on
        listener?.lookingChanged()
    }

    private fun pickColour(x: Float, y: Float, base: List<Pt>?, cut: Boolean) {
        val had = state.current
        val mine = tapSerial; val epoch = host.selectionEpoch
        releaseLift()   // the paint is read where it lies
        val look = ++looks
        looking(true)
        host.paintLike(x, y, colourReach) { loop, why ->
            if (look == looks) looking(false)   // (a later look says for itself when it is done)
            // the pen is drawing a loop by now: that is what the person wants, not the answer
            if (mine != tapSerial || state.current !== had || lassoScreen != null || why == SelectionHost.DROPPED) return@paintLike
            val here = loop.takeIf { epoch == host.selectionEpoch }
            if (here == null) {
                if (why != null) host.toast(why)
                else if (had == null) host.toast("No paint there on this layer.")
                if (why == null && base == null) state.clear()
                if (had != null) onSelectionChanged()
                return@paintLike
            }
            val made = when {
                base == null -> here
                cut -> cc.joycreator.joybrush.core.select.LoopShapes.cut(base, here)
                else -> cc.joycreator.joybrush.core.select.LoopShapes.add(base, here)
            }
            if (made.size < 3) state.clear() else state.adoptPixels(made)
            colourTap = ColourTap(x, y, base, cut, made)
            onSelectionChanged()
        }
    }

    /** Loops change the paint selected instead of starting a new one, inside its box too. */
    val reshaping: Boolean get() = (addArmed || cutArmed) && state.current is SelectionState.Pixels
    /** JB-FINGERS: what a stroke with the pen's button down does: selects (null), pushes lines (true), nothing (false). */
    var penButtonNudges: Boolean? = null
    /** A finger held still has a job of the person's own (their last tool), so it lifts no crosshair. */
    var fingerHoldTaken = false
    /** D13: nudging instead of moving the box. */
    var nudging = false
    /** D13 / P7: the nudge ring's radius on screen, in dp (the same on screen at any zoom). */
    var nudgeRadiusDp = 48f
    /** D10.6: keep line weights when the box scales (Concepts' Stretch). */
    var keepWeights = false

    // ── the model the overlays draw (screen px) ──

    /** The loop being drawn, x, y pairs; null when none. */
    var lassoScreen: FloatArray? = null
        private set
    /** Lines that glow: the pen's hover target, the loop's preview, the crosshair's target. */
    var glowIds: List<LineAddress> = emptyList()
        private set
    /** Where the crosshair is; null when it is not up. */
    var crosshairAt: FloatArray? = null
        private set
    /** Where the pen hovers (for the nudge ring and the tip dots, K16); null when it is not hovering. */
    var hoverAt: FloatArray? = null
        private set
    /** Where the nudge ring is while a nudge drags (screen px); null otherwise (then it follows [hoverAt]). */
    var ringAt: FloatArray? = null
        private set

    /** The canvas's view, as of the last event (the overlays draw through it). */
    val viewTransform: cc.joycreator.joybrush.core.view.ViewTransform get() = view

    fun updateView(value: cc.joycreator.joybrush.core.view.ViewTransform) { view = value }

    /** The glowing lines in screen px: each a polyline (x, y pairs) and its half-width in px. */
    fun glowScreen(): List<Pair<FloatArray, Float>> {
        if (glowIds.isEmpty()) return emptyList()
        val out = ArrayList<Pair<FloatArray, Float>>(glowIds.size)
        for (l in lines) if (l.address in glowIds) {
            val g = l.geometry
            val pts = FloatArray(g.xs.size * 2)
            var half = 0.0
            for (i in g.xs.indices) {
                val (x, y) = view.docToScreen(g.xs[i].toFloat(), g.ys[i].toFloat())
                pts[i * 2] = x; pts[i * 2 + 1] = y
                half = maxOf(half, g.halfWidths[i])
            }
            out.add(pts to (half * view.zoom).toFloat())
        }
        return out
    }

    /** DAY-5: how many points of [loopScreen] each of its pieces has, with the one that closes it; the steps between are not drawn. */
    fun loopPieces(): List<IntRange> {
        val s = state.current as? SelectionState.Pixels ?: return emptyList()
        if (piecesOf !== s.loop) {
            piecesOf = s.loop
            var at = 0
            pieces = cc.joycreator.joybrush.core.select.LoopShapes.contours(s.loop).mapIndexed { i, c ->
                (at until at + c.size).also { at += c.size + if (i == 0) 1 else 2 } }
        }
        return pieces
    }
    private var piecesOf: List<Pt>? = null
    private var pieces: List<IntRange> = emptyList()

    /** A paint selection's loop in screen px, following the box while it moves (the marching ants); null otherwise. */
    fun loopScreen(): FloatArray? {
        val s = state.current as? SelectionState.Pixels ?: return null
        val h = quad0?.let { q -> boxDoc?.let { homography(q, it) } }
        val out = FloatArray(s.loop.size * 2)
        for ((i, p) in s.loop.withIndex()) {
            val m = h?.apply(p) ?: p
            val (x, y) = view.docToScreen(m.x.toFloat(), m.y.toFloat())
            out[i * 2] = x; out[i * 2 + 1] = y
        }
        return out
    }

    val state = SelectionState(items = object : SelectionState.Items {
        override fun locked(id: LineAddress) = lineById(id)?.locked ?: false
        override fun group(id: LineAddress) = LineGroups.outer(lineById(id)?.groupId)
        override fun groupMates() = lines.map { it.address }
    })

    /** The selection the box works on, or null. */
    val selection: SelectionState.Selection? get() = state.current

    /** The ordinal beside the last tap/crosshair pick; ids remain an internal, current-contract snapshot. */
    data class CountPick(val at: SelectionState.Pick, val index: Int, val total: Int)
    internal data class CountStamp(val address: LineAddress, val locked: Boolean,
                                   val groupId: String?, val record: StrokeRecord)
    class CountSession internal constructor(
        val pick: CountPick,
        internal val order: List<LineAddress>,
        internal val base: Set<LineAddress>,
        internal val stamp: List<CountStamp>,
    )
    var countPick: CountPick? = null
        private set
    private var countOrder: List<LineAddress> = emptyList()
    private var countSession: CountSession? = null

    /** The box's four corners in DOCUMENT px (top-left, top-right, bottom-right, bottom-left), or null. */
    var boxDoc: FloatArray? = null
        private set

    private var view = cc.joycreator.joybrush.core.view.ViewTransform()
    private val picker = StrokePicker()
    private var lines: List<SelectionHost.Line> = emptyList()
        set(value) { if (field !== value) { field = value; byAddress = null } }
    /** [lines] by address, made when first asked: a tap on a page of hundreds asks for each of them. */
    private var byAddress: Map<LineAddress, SelectionHost.Line>? = null
    private var liftedLines: LiftedLines? = null
    private var liftedPixels: LiftedPixels? = null
    private var mask: SelectionMask? = null
    private var startRecords: List<AddressedStroke> = emptyList()
    /** A weight drag starts from current records, never a preceding box/bend gesture. */
    private var weightRecords: List<AddressedStroke>? = null
    /** The selected lines as they were when the selection was made (the ring's Reset). */
    private var selectionStart: List<AddressedStroke> = emptyList()
    private var lastPreviewAt = 0L
    private var deletedForUndo: Set<LineAddress>? = null
    private var selectedEpoch = host.selectionEpoch
    private var beforeNudge: List<SelectionHost.Line> = emptyList()

    data class BeforeLine(val points: FloatArray, val widths: FloatArray, val argb: Int)

    /** The original centreline and weight, held for the duration of one nudge drag. */
    fun nudgeBeforeScreen(): List<BeforeLine> = beforeNudge.map { line ->
        val g = line.geometry
        val points = FloatArray(g.xs.size * 2)
        val widths = FloatArray(g.xs.size)
        for (i in g.xs.indices) {
            val (x, y) = view.docToScreen(g.xs[i].toFloat(), g.ys[i].toFloat())
            points[2 * i] = x; points[2 * i + 1] = y
            widths[i] = (2 * g.halfWidths[i] * view.zoom).toFloat()
        }
        BeforeLine(points, widths, line.record.colorArgb)
    }
    /** The touch that selects, or did last, is a finger's beside a brush: not somebody with Select in the hand. */
    var fingerLoop = false
        private set
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { router.tick() }

    private val routerEnv = object : SelectRouter.Env {
        override val density get() = this@SelectTool.density
        override val selectToolInHand get() = this@SelectTool.selectToolInHand
        override val selection get() = when (state.current) {
            is SelectionState.Lines -> SelectRouter.Selection.LINES
            is SelectionState.Pixels -> SelectRouter.Selection.PIXELS
            null -> SelectRouter.Selection.NONE
        }
        override val nudging get() = this@SelectTool.nudging
        override val penSeen get() = this@SelectTool.penSeen()
        override val fingerSelects get() = this@SelectTool.fingerSelects
        override val fingerNudges get() = this@SelectTool.fingerNudges
        override val fingerTapSelects get() = this@SelectTool.fingerTapSelects
        override val fingerHoldSelects get() = this@SelectTool.fingerHoldSelects
        override val penButtonNudges get() = this@SelectTool.penButtonNudges
        override val crosshair get() = this@SelectTool.crosshair && !this@SelectTool.fingerHoldTaken && (this@SelectTool.selectToolInHand || this@SelectTool.fingerHoldSelects)
        override val addArmed get() = this@SelectTool.addArmed || this@SelectTool.cutArmed
        override fun onTip(x: Float, y: Float) = tipAt(x, y) != null
    }

    private val intents = Intents()
    private val router = SelectRouter(routerEnv, intents, SystemClock::uptimeMillis)

    /**
     * A tap the box took on its BODY and never moved (the box owns body contacts so a drag can move the selection): it
     * picks exactly as a tap anywhere else does, so tapping a selected line again gives the one under it (D3).
     */
    fun tapFromBox(x: Float, y: Float) = intents.tap(x, y, addArmed || cutArmed)

    // ── CanvasTool ──

    override fun down(ev: MotionEvent, pointerIndex: Int, view: cc.joycreator.joybrush.core.view.ViewTransform): Boolean {
        this.view = view
        // Not cleared on a touch: a pan or a zoom after Delete must not stop Undo bringing the lines back SELECTED
        // (D20). A new pick clears it in onSelectionChanged, and the epoch check guards another drawing (11-27).
        val id = ev.getPointerId(pointerIndex)
        val kind = kindOf(ev, pointerIndex)
        if (router.busy) return router.otherDown(id, kind)
        lines = visibleLines()
        fingerLoop = kind == SelectRouter.Kind.FINGER && !selectToolInHand
        val button = kind == SelectRouter.Kind.PEN && (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val owned = router.down(id, ev.getX(pointerIndex), ev.getY(pointerIndex), kind, button)
        if (owned && kind == SelectRouter.Kind.FINGER && routerEnv.crosshair) handler.postDelayed(tick, SelectRouter.CROSSHAIR_HOLD_MS)
        return owned
    }

    override fun event(ev: MotionEvent, view: cc.joycreator.joybrush.core.view.ViewTransform): Boolean {
        this.view = view
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> for (i in 0 until ev.pointerCount) {
                if (!router.move(ev.getPointerId(i), ev.getX(i), ev.getY(i))) { handler.removeCallbacks(tick); return false }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                if (!router.otherDown(ev.getPointerId(i), kindOf(ev, i)) && !router.busy) { handler.removeCallbacks(tick); return false }
            }
            MotionEvent.ACTION_POINTER_UP -> { val i = ev.actionIndex; router.up(ev.getPointerId(i), ev.getX(i), ev.getY(i)) }
            MotionEvent.ACTION_UP -> { handler.removeCallbacks(tick); router.up(ev.getPointerId(0), ev.x, ev.y) }
            MotionEvent.ACTION_CANCEL -> { handler.removeCallbacks(tick); router.cancel() }
        }
        return true
    }

    override fun cancel() { handler.removeCallbacks(tick); router.cancel() }

    override fun hover(ev: MotionEvent, view: cc.joycreator.joybrush.core.view.ViewTransform) {
        this.view = view
        if (ev.actionMasked == MotionEvent.ACTION_HOVER_EXIT) { hoverAt = null; glowIds = emptyList(); listener?.overlayChanged(); return }
        hoverAt = floatArrayOf(ev.x, ev.y)
        glowIds = if (selectToolInHand && !nudging) hoverTarget(ev.x, ev.y) else emptyList()
        listener?.overlayChanged()
    }

    // ── the box (driven by the box host) ──

    private var quad0: FloatArray? = null
    private val movedLines = MovedLines()

    /** A box gesture starts: one snapshot of what it moves. */
    fun beginBox() {
        fingerLoop = false
        countSession = null
        cancelWeight()
        quad0 = if (canTransform) boxDoc?.copyOf() else null
        startRecords = selectedRecords()
    }

    /** The box is now [quadDoc] (document px). Live: the lifted preview follows; nothing is written yet. */
    fun boxTo(quadDoc: FloatArray): Boolean {
        if (!canTransform || quad0 == null) return false
        val h = homographyTo(quadDoc) ?: return false
        val pixels = state.current as? SelectionState.Pixels
        if (pixels != null && refusePixelMask(pixels.loop.map(h::apply))) return false
        boxDoc = quadDoc.copyOf()
        liftedLines?.setTransform(h)
        liftedPixels?.setTransform(h)
        host.invalidate()
        return true
    }

    /** The box gesture ended: ONE step. False (and the box goes back) when the move cannot be made. */
    fun commitBox(): Boolean {
        val q0 = quad0 ?: return false
        val q = boxDoc
        val asked = q?.let { homography(q0, it) }
        if (asked == null) { cancelBox(); return false }
        quad0 = null
        // Paint moves by whole pixels (it would blur); the box goes exactly with it, so many small moves never drift apart.
        val h = if (state.current is SelectionState.Pixels) asked.wholePixels() else asked
        if (h !== asked && !h.m.contentEquals(asked.m)) {
            boxDoc = FloatArray(8) { i -> h.apply(Pt(q0[i / 2 * 2].toDouble(), q0[i / 2 * 2 + 1].toDouble())).let { p -> (if (i % 2 == 0) p.x else p.y).toFloat() } }
            liftedPixels?.setTransform(h)
        }
        val ok = when (state.current) {
            is SelectionState.Lines -> {
                val weight = if (keepWeights) LineTransform.Weight.KEEP else LineTransform.Weight.SCALE
                val after = startRecords.map { movedLines.move(it, h, weight, host.selectionEpoch) }
                if (after.any { it == null }) {
                    host.toast("This move is too large to make.")
                    false
                } else commitLines(after.filterNotNull())
            }
            is SelectionState.Pixels -> {
                val pixels = state.current as SelectionState.Pixels
                if (refusePixelMask(pixels.loop.map(h::apply))) false else liftedPixels?.commit() ?: false
            }
            null -> false
        }
        startRecords = emptyList()
        if (ok) {
            clearCount()
            state.moved(h)
            val pixels = state.current as? SelectionState.Pixels
            if (pixels != null) {
                mask = SelectionMask.polygon(pixels.loop)
                host.paintClip = mask
            }
        } else revertBox(q0)
        listener?.selectionChanged()
        return ok
    }

    fun cancelBox() {
        quad0?.let { revertBox(it) }
        quad0 = null
        startRecords = emptyList()
        cancelWeight()
        listener?.overlayChanged()
    }

    /** The ring's Reset: the selected lines back to how they were when the selection was made, ONE step. */
    fun resetBox(): Boolean {
        if (state.current !is SelectionState.Lines || selectionStart.isEmpty()) return false
        cancelWeight()
        val ok = commitLines(selectionStart)
        refitBox()
        listener?.selectionChanged()
        return ok
    }

    // ── Bend on the ring (G12, JB-5.20e D10.7 / K7): the Studio's 3x3 bend net, for lines ──

    private var bendQuad: FloatArray? = null
    private var bendSource: List<AddressedStroke> = emptyList()
    private val bendNet = DoubleArray(LineBend.HANDLES * 2)

    /** Bend bends lines, and paint (EVD-g: the lifted paint warps through the same net, one undo step). */
    val canBend: Boolean get() = canTransform

    private val bendingPaint: Boolean get() = state.current is SelectionState.Pixels

    /** A bend dot is being dragged (between [beginBend] and [commitBend] / [cancelBend]). */
    val bending: Boolean get() = bendQuad != null

    /** Dot [i] in the box's unit square: where it rests plus how far it has been dragged. */
    fun bendDot(i: Int): Pt = Pt(LineBend.restU(i) + bendNet[i * 2], LineBend.restV(i) + bendNet[i * 2 + 1])

    /** A dot drag starts: one snapshot. The lines are densified once, so a long straight stretch curves. */
    fun beginBend(): Boolean {
        cancelBend()
        if (!canBend) return false
        val q = boxDoc ?: return false
        cancelWeight()
        countSession = null
        if (bendingPaint) {
            startRecords = emptyList(); bendSource = emptyList()
        } else {
            startRecords = selectedRecords()
            val gap = LineDensify.gapFor(startRecords.map { it.record }, 2f * density / view.zoom)
            bendSource = startRecords.map { it.copy(record = LineDensify.densify(it.record, gap)) }
        }
        bendNet.fill(0.0)
        bendQuad = q.copyOf()
        return true
    }

    /** The bend as a document map through the box as it was when the dot drag began; null = the box has no inside. */
    private fun bendMap(): ((Double, Double) -> Pt?)? {
        val q = bendQuad ?: return null
        return LineBend.mapper((0 until 4).map { Pt(q[it * 2].toDouble(), q[it * 2 + 1].toDouble()) }, bendNet)
    }

    /** Dot [i] dragged to the box's unit point (u, v). Live: the lifted lines follow; nothing is written yet. */
    fun bendTo(i: Int, u: Double, v: Double): Boolean {
        if (bendQuad == null || i !in 0 until LineBend.HANDLES) return false
        bendNet[i * 2] = LineBend.clampNudge(u - LineBend.restU(i))
        bendNet[i * 2 + 1] = LineBend.clampNudge(v - LineBend.restV(i))
        if (bendingPaint) {
            liftedPixels?.previewBend(if (LineBend.isFlat(bendNet)) null else bendMap() ?: return false)
            host.invalidate()
            listener?.overlayChanged()
            return true
        }
        val bent = bentRecords() ?: return false
        liftedLines?.preview(bent)
        host.invalidate()
        listener?.overlayChanged()
        return true
    }

    /** The dot drag ended: ONE undo step. The bend is written into the lines and the net lies flat again. */
    fun commitBend(): Boolean {
        val q = bendQuad ?: return false
        if (bendingPaint) return commitPaintBend(q)
        val bent = if (LineBend.isFlat(bendNet)) null else bentRecords()
        val ok = if (bent == null) {
            if (!LineBend.isFlat(bendNet)) host.toast("This bend is too large to make.")
            liftedLines?.preview(startRecords)
            false
        } else commitLines(bent)
        bendQuad = null; bendSource = emptyList(); startRecords = emptyList(); bendNet.fill(0.0)
        if (ok) { clearCount(); refitBox() } else boxDoc = q
        host.invalidate()
        listener?.selectionChanged()
        return ok
    }

    /**
     * EVD-g: the paint bend written as ONE undo step; the selection's loop, its clip and the box follow the bent paint.
     * A refused bend (too large, the drawing changed) is said in words and leaves everything as it was.
     */
    private fun commitPaintBend(q: FloatArray): Boolean {
        val map = if (LineBend.isFlat(bendNet)) null else bendMap()
        val pixels = state.current as? SelectionState.Pixels
        var ok = false
        if (map != null && pixels != null) {
            val probe = SelectionState().also { it.adoptPixels(pixels.loop) }
            val bentLoop = if (probe.bent(map)) (probe.current as SelectionState.Pixels).loop else null
            if (bentLoop == null) host.toast("This bend is too large to make.")
            else if (!refusePixelMask(bentLoop) && liftedPixels?.bend(map) == true) {
                state.bent(map)
                val m = SelectionMask.polygon((state.current as SelectionState.Pixels).loop)
                mask = m
                host.paintClip = m
                ok = true
            }
        }
        liftedPixels?.previewBend(null)
        bendQuad = null; bendNet.fill(0.0)
        if (ok) { clearCount(); refitBox() } else boxDoc = q
        host.invalidate()
        listener?.selectionChanged()
        return ok
    }

    /** A dot drag taken away (a cancelled touch): the lines as they were, nothing written. */
    fun cancelBend() {
        if (bendQuad == null) return
        liftedPixels?.previewBend(null)
        liftedLines?.preview(startRecords)
        bendQuad = null; bendSource = emptyList(); startRecords = emptyList(); bendNet.fill(0.0)
        host.invalidate()
        listener?.overlayChanged()
    }

    private fun bentRecords(): List<AddressedStroke>? {
        val q = bendQuad ?: return null
        val quad = (0 until 4).map { Pt(q[it * 2].toDouble(), q[it * 2 + 1].toDouble()) }
        return bendSource.map { entry -> AddressedStroke(entry.address, LineBend.apply(entry.record, quad, bendNet) ?: return null) }
    }

    private fun revertBox(q0: FloatArray) {
        boxDoc = q0.copyOf()
        liftedLines?.setTransform(Homography.IDENTITY)
        liftedPixels?.setTransform(Homography.IDENTITY)
        host.invalidate()
    }

    // ── the row's actions (each ONE step) ──

    fun recolour(argb: Int): Boolean = editRecords { StrokeEdit.recolor(it, argb) }

    fun rebrush(brushId: String): Boolean = editRecords { StrokeEdit.rebrush(it, brushId) }

    fun lockSelection(locked: Boolean): Boolean = editRecords { it.copy(locked = locked) }

    /** The selected lines as one line ([cc.joycreator.joybrush.core.vector.LineJoin]), ONE step, selected afterwards. */
    fun joinSelection(): Boolean {
        if (state.current !is SelectionState.Lines) return false
        cancelWeight()
        val picked = selectedRecords()
        val records = picked.map { it.record }
        val no = cc.joycreator.joybrush.core.vector.LineJoin.refusal(records)
            ?: "These lines are on different layers or frames, so they cannot be joined.".takeIf { picked.distinctBy { it.address.layerId to it.address.celId }.size > 1 }
        if (no != null) { host.toast(no); return false }
        val one = cc.joycreator.joybrush.core.vector.LineJoin.join(records)
        val at = picked.first { it.address.recordId == one.id }.address
        if (!host.eraseParts(listOf(AddressedStroke(at, one)), picked.map { it.address }.toSet() - at)) return false
        return selectAddresses(listOf(at))
    }

    /** The selected lines into the new group [groupId] (groups they are in stay, inside it); null = out of their outermost group. */
    fun groupSelection(groupId: String?): Boolean {
        if (groupId != null && groupId.isBlank()) return false
        return editRecords { it.copy(groupId = if (groupId == null) LineGroups.unwrap(it.groupId) else LineGroups.wrap(groupId, it.groupId)) }
    }

    /** No Fill control is offered when the engine refused this lift. */
    val canFill: Boolean get() = state.current is SelectionState.Pixels && liftedPixels != null

    /** Lines can commit without a preview; paint must have an actual lift before it can move. */
    val canTransform: Boolean get() = when (state.current) {
        is SelectionState.Lines -> selectedRecords().isNotEmpty()
        is SelectionState.Pixels -> liftedPixels != null
        null -> false
    }

    /** Fill the lifted paint through its coverage mask, ONE step, keeping the selection and paint clip. */
    fun fill(argb: Int, shade: cc.joycreator.joybrush.core.fill.PixelColour? = null): Boolean {
        if (state.current !is SelectionState.Pixels) return false
        if (state.paintOnEveryLayer) {   // DAY-8: the same colour on every layer is nobody's wish
            state.paintOnOneLayer()
            reliftPaint()
            host.toast("Filled on one layer.")
        }
        val pixels = liftedPixels ?: return false
        val changed = if (shade == null) pixels.fill(argb) else pixels.fillShaded(argb, shade)
        if (changed) {
            host.invalidate()
            listener?.overlayChanged()
        }
        return changed
    }

    /** Live while the weight chip is dragged; [done] writes the one step. */
    fun reweight(factor: Float, done: Boolean): Boolean {
        if (state.current !is SelectionState.Lines) return false
        val before = weightRecords ?: selectedRecords().also { weightRecords = it }
        if (before.isEmpty()) { weightRecords = null; return false }
        // Back where it began, or called off (a palm on the control): no edit, so nothing to undo.
        if (done && factor == 1f) { cancelWeight(); listener?.selectionChanged(); return true }
        val after = before.map { it.copy(record = StrokeEdit.reweight(it.record, factor)) }
        if (!done) { liftedLines?.preview(after); host.invalidate(); return true }
        weightRecords = null
        val ok = commitLines(after)
        if (!ok) { liftedLines?.preview(before); host.invalidate() }
        // L9: a heavier line is a wider line; the box, the ring and the row's width label follow it.
        refitBox()
        listener?.selectionChanged()
        return ok
    }

    /**
     * L9: how much heavier the selected lines are than when they were selected (1 = unchanged), for the row's
     * width label. Read from the first selected line that was there at the start.
     */
    val weightSinceSelected: Float
        get() {
            for (now in selectedRecords()) {
                val was = selectionStart.firstOrNull { it.address == now.address } ?: continue
                val a = was.record.widthScale.takeIf { it.isFinite() && it > 0f } ?: 1f
                val b = now.record.widthScale.takeIf { it.isFinite() && it > 0f } ?: 1f
                return b / a
            }
            return 1f
        }

    private fun cancelWeight() {
        val before = weightRecords ?: return
        weightRecords = null
        liftedLines?.preview(before)
        host.invalidate()
    }

    /** The last smoothing: the lines before it, as it left them, and how much. The slider goes back as well as on. */
    private var smoothed: Triple<List<AddressedStroke>, List<AddressedStroke>, Float>? = null

    /** How much the selected lines were smoothed by the last [smooth], if nothing has changed them since. */
    val smoothing: Float get() = smoothed?.takeIf { it.second == selectedRecords() }?.third ?: 0f

    /**
     * The selected lines calmer by [amount], 0 to 1 = straight ([cc.joycreator.joybrush.core.vector.LineSmooth]): live while
     * it is dragged, ONE step when [done]. Always from the lines as they were drawn, so dragging back gives them back.
     */
    fun smooth(amount: Float, done: Boolean): Boolean {
        if (state.current !is SelectionState.Lines) return false
        val now = selectedRecords()
        if (now.isEmpty()) return false
        val last = smoothed?.takeIf { it.second == now }
        val drawn = last?.first ?: now
        val after = drawn.map { it.copy(record = cc.joycreator.joybrush.core.vector.LineSmooth.apply(it.record, amount)) }
        weightRecords = now
        if (!done) { liftedLines?.preview(after); host.invalidate(); return true }
        if (after == now) { cancelWeight(); return true }
        weightRecords = null
        val ok = commitLines(after)
        if (ok) smoothed = Triple(drawn, selectedRecords(), amount) else { liftedLines?.preview(now); host.invalidate() }
        refitBox()
        listener?.selectionChanged()
        return ok
    }

    /** The layers the selected lines can move to, top first: id and name. */
    fun layersForSelection(): List<Pair<String, String>> {
        val s = state.current as? SelectionState.Lines ?: return emptyList()
        return host.layersForLines().filter { (id, _) -> s.ids.any { it.layerId != id } }
    }

    /** The selected lines onto another layer, on top there and in the order they had, ONE step; they stay selected. */
    fun moveToLayer(layerId: String): Boolean {
        val s = state.current as? SelectionState.Lines ?: return false
        cancelWeight()
        val there = host.moveLines(s.ids, layerId) ?: return false
        return selectAddresses(there)
    }

    fun deleteSelection(): Boolean {
        cancelWeight()
        val deleted = state.current as? SelectionState.Lines
        val ok = when (val s = state.current) {
            is SelectionState.Lines -> if (selectionSourcesAvailable(s.ids)) host.deleteLines(s.ids) else false
            is SelectionState.Pixels -> liftedPixels?.clear() ?: false
            null -> false
        }
        if (ok && deleted != null) {
            deletedForUndo = deleted.ids.toSet()
            state.clear()
            onSelectionChanged(keepDeletedForUndo = true)
        } else if (ok) end()
        return ok
    }

    /** Duplicate: copies 16 dp right and down, on top, and the copy becomes the selection. */
    fun duplicate(newId: () -> String): Boolean {
        if (state.current is SelectionState.Pixels) return duplicatePaint()
        val s = state.current as? SelectionState.Lines ?: return false
        val o = maxOf(1f, Math.round(16f * density / view.zoom).toFloat())   // whole pixels, so the copy's edges are the original's
        val picked = selectedRecords()
        // As Paste does: a copied group is a group of its own, or picking the copy later picks the original with it.
        val groups = LineGroups.forCopies(picked.mapNotNull { it.record.groupId }) { "group-" + newId() }
        val by = Homography.translate(o.toDouble(), o.toDouble())
        val copies = picked.map { entry ->
            val r = entry.record
            // Moved as the box moves a line, so a watercolour line's wash goes with the copy too.
            val beside = LineTransform.apply(r, by, LineTransform.Weight.KEEP) ?: return false
            val record = beside.copy(id = newId(), seq = 0L, groupId = r.groupId?.let { groups.getValue(it) })
            AddressedStroke(entry.address.copy(recordId = record.id), record)
        }
        if (!host.addLines(copies)) return false
        // Exactly the copies. Choosing them one by one took a copied pair in with its first line and out again with its second.
        selectAddresses(copies.map { it.address })
        return s.ids.isNotEmpty()
    }

    /**
     * G9: the selected paint copied 16 dp right and down on the same layer (the original stays), ONE step; the copy is
     * the selection from then on, as for lines.
     */
    private fun duplicatePaint(): Boolean {
        val s = state.current as? SelectionState.Pixels ?: return false
        if (liftedPixels == null) return false
        val o = maxOf(1.0, (16f * density / view.zoom).toDouble())   // zoomed far in, it rounded to nothing
        val h = Homography.translate(o, o).wholePixels()
        releaseLift()
        val m = SelectionMask.polygon(s.loop)
        val copy = liftPaint(m, keepSource = true) ?: run { onSelectionChanged(); return false }
        copy.setTransform(h)
        if (!copy.commit()) { copy.release(); onSelectionChanged(); return false }
        state.moved(h)
        val moved = state.current as SelectionState.Pixels
        mask = SelectionMask.polygon(moved.loop)
        liftedPixels = copy
        host.paintClip = mask
        clearCount()
        lines = visibleLines()
        selectionStart = selectedRecords()
        refitBox()
        listener?.selectionChanged()
        return true
    }

    /** G9: put a pasted paint selection in hand: [loop] is where it landed, [lift] floats it there. */
    fun adoptPastedPaint(loop: List<Pt>, lift: LiftedPixels, whole: Boolean = false) {
        end()
        wholePicture = whole
        state.adoptPixels(loop)
        releaseLift()
        mask = SelectionMask.polygon(loop)
        liftedPixels = lift
        host.paintClip = mask
        lines = visibleLines()
        selectionStart = selectedRecords()
        refitBox()
        listener?.selectionChanged()
    }

    fun flip(horizontal: Boolean): Boolean {
        if (!canTransform) return false
        val q = boxDoc ?: return false
        beginBox()
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4f
        val cy = (q[1] + q[3] + q[5] + q[7]) / 4f
        val m = q.copyOf()
        for (i in 0 until 4) if (horizontal) m[i * 2] = 2 * cx - q[i * 2] else m[i * 2 + 1] = 2 * cy - q[i * 2 + 1]
        if (!boxTo(m)) { cancelBox(); return false }
        val ok = commitBox()
        // The box keeps its corner order on screen (top-left stays top-left).
        if (ok) boxDoc?.let { b -> boxDoc = if (horizontal) floatArrayOf(b[2], b[3], b[0], b[1], b[6], b[7], b[4], b[5]) else floatArrayOf(b[6], b[7], b[4], b[5], b[2], b[3], b[0], b[1]) }
        return ok
    }

    fun rasterizeDown(): Boolean {
        val s = state.current as? SelectionState.Lines ?: return false
        if (!selectionSourcesAvailable(s.ids)) return false
        val ok = host.bakeLines(s.ids)
        if (ok) end()
        return ok
    }

    /** Re-read the kept loop with new chips (D9, K13). A sentence when it cannot apply. */
    fun reread(reading: SelectionState.Reading): String? {
        lines = visibleLines()
        val said = state.reread(reading, geometries(activeLines()), geometries(lines))
        if (said == null) onSelectionChanged() else host.toast(said)
        return said
    }

    /** Select every pickable line on the active layer. */
    fun selectAllLines(): Boolean {
        host.activeLinesRefusal()?.let { host.toast(it); return false }
        lines = visibleLines()
        val selected = activeLines().filter { state.pickLocked || !it.locked }.map { it.address }
        return selectAddresses(selected)
    }

    /**
     * EVD-c: every bit of paint on the active layer (a picture, the whole layer) as one paint selection, the box round
     * [x0]..[x1], [y0]..[y1] (document px, the layer's painted tiles). Adjust colour, Bend and the box then work on all of it.
     */
    fun selectAllPaint(x0: Double, y0: Double, x1: Double, y1: Double): Boolean {
        if (!(x1 > x0 && y1 > y0)) return false
        nextIsWhole = true
        state.adoptPixels(listOf(Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1)), SelectionState.Reading(take = SelectionState.Take.PIXELS))
        onSelectionChanged()
        return state.current is SelectionState.Pixels
    }

    /** Replace the current selection with the active layer's pickable lines not already selected. */
    fun invertSelection(): Boolean {
        (state.current as? SelectionState.Pixels)?.let { s ->
            // DAY-5: the rest of the page's paint on this layer.
            val page = host.pageBox() ?: return false
            val edge = listOf(Pt(page.x.toDouble(), page.y.toDouble()), Pt((page.x + page.w).toDouble(), page.y.toDouble()),
                Pt((page.x + page.w).toDouble(), (page.y + page.h).toDouble()), Pt(page.x.toDouble(), (page.y + page.h).toDouble()))
            if (refusePixelMask(edge)) return false
            val rest = cc.joycreator.joybrush.core.select.LoopShapes.rest(s.loop, page)
            if (rest.size < 3) { host.toast("All of the page is selected."); return false }
            state.adoptPixels(rest, s.reading)
            onSelectionChanged()
            return state.current is SelectionState.Pixels
        }
        val selected = (state.current as? SelectionState.Lines)?.ids.orEmpty()
        val remaining = activeLines().filter { (state.pickLocked || !it.locked) && it.address !in selected }
            .map { it.address }
        return selectAddresses(remaining)
    }

    /** What [selectAlike] matches on (Concepts' "select by" filters, owner 11-27). */
    enum class Alike { COLOUR, BRUSH }

    /**
     * Select every pickable line on the active layer that shares a colour (or a brush) with the lines selected now: pick
     * one red stroke, then Same colour takes all the red ones. False when nothing is selected or nothing matches.
     */
    fun selectAlike(by: Alike): Boolean {
        val selected = (state.current as? SelectionState.Lines)?.ids ?: return false
        lines = visibleLines()
        val chosen = lines.filter { it.address in selected }.map { it.record }
        if (chosen.isEmpty()) return false
        val colours = chosen.mapTo(HashSet()) { it.colorArgb }
        val brushes = chosen.mapTo(HashSet()) { it.brushId }
        val alike = activeLines().filter { (state.pickLocked || !it.locked) &&
            when (by) { Alike.COLOUR -> it.record.colorArgb in colours; Alike.BRUSH -> it.record.brushId in brushes } }
            .map { it.address }
        return selectAddresses((selected + alike).distinct())
    }

    /** Select an exact set of addresses that are currently visible. Used after Paste and history reconciliation. */
    fun selectAddresses(ids: Collection<LineAddress>): Boolean {
        lines = visibleLines()
        val scope = geometries(lines)
        val available = scope.mapTo(HashSet()) { it.address }
        val kept = host.whereNow(ids.toSet()).filter { it in available }
        state.selectLines(kept, scope, expandGroups = false)
        onSelectionChanged()
        return kept.isNotEmpty()
    }

    /** Refresh a live selection after history or the active frame changes. Missing lines drop out individually. */
    fun reconcileLineSelection(): Boolean {
        if (selectedEpoch != host.selectionEpoch) { end(); return false }
        val selected = state.current as? SelectionState.Lines ?: return false
        val previous = selectedRecords()
        val fresh = visibleLines()
        val wanted = host.whereNow(selected.ids)
        val latest = fresh.filter { it.address in wanted }.map { AddressedStroke(it.address, it.record) }
        lines = fresh
        val available = lines.mapTo(HashSet()) { it.address }
        val kept = wanted.filter { it in available }
        if (kept.isEmpty()) { end(); return false }
        // A delayed reply about our own completed edit must not interrupt the next drag.
        if (kept.toSet() == selected.ids && latest == previous) return true
        state.selectLines(kept, geometries(lines), expandGroups = false)
        onSelectionChanged()
        return true
    }

    /** Undo after Delete can bring the just-deleted selection back, if any of its lines reappeared. */
    fun restoreDeletedSelectionIfPresent(): Boolean {
        if (selectedEpoch != host.selectionEpoch) { deletedForUndo = null; return false }
        if (state.current != null) return false
        val wanted = deletedForUndo ?: return false
        lines = visibleLines()
        val available = lines.mapTo(HashSet()) { it.address }
        val restored = wanted.filter { it in available }
        if (restored.isEmpty()) return false
        state.selectLines(restored, geometries(lines), expandGroups = false)
        onSelectionChanged()
        return true
    }

    /** Publish a completed Add edit and make its new lines the live selection. */
    fun addAndSelect(records: List<AddressedStroke>): Boolean {
        if (records.isEmpty() || !host.addLines(records)) return false
        return selectAddresses(records.map { it.address })
    }

    /** As [addAndSelect], with the paint under [erase] replaced by the new lines in the same ONE step (cloud job 03). */
    fun replacePaintAndSelect(records: List<AddressedStroke>, erase: cc.joycreator.joybrush.core.select.SelectionMask): Boolean {
        if (records.isEmpty() || !host.addLinesReplacingPaint(records, erase)) return false
        return selectAddresses(records.map { it.address })
    }

    /** Step the selection to candidate [i] of the tap's order (the count scrubber, K11), adding when ＋ is on (K12). */
    fun chooseFromOrder(order: List<LineAddress>, i: Int, adding: Boolean, at: SelectionState.Pick) {
        if (i !in order.indices) return
        lines = visibleLines()
        val active = geometries(activeLines())
        if (active.none { it.address == order[i] }) return
        state.choose(order[i], adding, at, active)
        onSelectionChanged(countContext(order, i, at), order)
    }

    /** Capture once per count gesture. A changed drawing/rank must be picked again, never silently reinterpreted. */
    fun beginCountScrub(adding: Boolean, view: cc.joycreator.joybrush.core.view.ViewTransform = this.view): CountSession? {
        val pick = countPick ?: return null
        if (state.current !is SelectionState.Lines || nudging || quad0 != null) return null
        this.view = view
        lines = visibleLines()
        if (rankFor(pick.at) != countOrder) { staleCount(); return null }
        cancelWeight()
        val base = if (adding) state.countBaseWithout(countOrder[pick.index], geometries(activeLines())) else emptySet()
        return CountSession(pick, countOrder.toList(), base.toSet(), countStamp()).also { countSession = it }
    }

    /** One live ordinal choice from a fixed base: passing another candidate does not accumulate selections. */
    fun scrubCount(session: CountSession, index: Int): Boolean {
        if (countSession !== session || index !in session.order.indices || state.current !is SelectionState.Lines ||
            nudging || quad0 != null) return false
        lines = visibleLines()
        if (rankFor(session.pick.at) != session.order || countStamp() != session.stamp) { staleCount(); return false }
        if (countPick?.index == index) return true
        val before = state.current
        if (!state.chooseFromBase(session.order[index], session.base, session.pick.at, geometries(activeLines()))) {
            staleCount(); return false
        }
        val pick = session.pick.copy(index = index)
        if (before != state.current) onSelectionChanged(pick, session.order, session)
        else { countPick = pick; listener?.selectionChanged() }
        return true
    }

    /** Cancellation keeps the last chosen line, as in the approved count mock; it never cycles once more. */
    fun endCountScrub(session: CountSession) { if (countSession === session) countSession = null }

    private fun countContext(order: List<LineAddress>, index: Int, at: SelectionState.Pick): CountPick? =
        if (order.size > 1 && index in order.indices && state.current is SelectionState.Lines)
            CountPick(at, index, order.size) else null

    private fun clearCount() { countPick = null; countOrder = emptyList(); countSession = null }

    private fun staleCount() {
        clearCount()
        host.toast("Those lines changed. Tap again to choose.")
        listener?.selectionChanged()
    }

    private fun rankFor(at: SelectionState.Pick): List<LineAddress> {
        val pickable = activeLines().filter { !it.locked || state.pickLocked }
        return picker.rankIndices(pickable.map { it.geometry }, at.x, at.y, view.zoom.toDouble()).map { pickable[it].address }
    }

    private fun countStamp(): List<CountStamp> = activeLines().map {
        CountStamp(it.address, it.locked, it.groupId, it.record)
    }

    /** The selection ends: lifts go back, the clip and the fade are cleared. */
    fun end() {
        state.clear()
        onSelectionChanged()
    }

    /**
     * DAY-1: nothing of the lines is under the tap, so the picture there is picked up whole. With [letGo] the tap also let
     * go of a picture: then only another one counts, never the photo the page is made of. A dead tap says why.
     */
    private fun pickPicture(x: Float, y: Float, letGo: Boolean) {
        fun dead() { if (!letGo) host.activeLinesRefusal()?.let { host.toast(it) } }
        if (!tapPicksPictures || !selectToolInHand) { dead(); return }
        val mine = tapSerial; val epoch = host.selectionEpoch
        host.paintAt(x, y) { hit ->
            if (mine != tapSerial || epoch != host.selectionEpoch || state.current != null || !selectToolInHand) return@paintAt
            if (hit == null) { dead(); return@paintAt }
            if (letGo && host.isBackdrop(hit) || !host.takePaint(hit)) return@paintAt
            val b = hit.box
            selectAllPaint(b.x.toDouble(), b.y.toDouble(), (b.x + b.w).toDouble(), (b.y + b.h).toDouble())
        }
    }

    // ── the router's intents ──

    private inner class Intents : SelectRouter.Sink {
        override fun tap(x: Float, y: Float, adding: Boolean) {
            lines = visibleLines()
            tapSerial++
            val (dx, dy) = view.screenToDoc(x, y)
            if (tapPicksColour && selectToolInHand) {
                pickColour(dx, dy, (state.current as? SelectionState.Pixels)?.loop?.takeIf { adding }, cutArmed)
                return
            }
            val order = rankAt(x, y)
            val picture = wholePicture
            val changed = state.tap(dx.toDouble(), dy.toDouble(), view.zoom.toDouble(), geometries(activeLines()), adding) { px, py -> insideBox(px, py) }
            if (changed) {
                val s = state.current as? SelectionState.Lines
                val index = if (!adding && s?.ids?.size == 1) order.indexOf(s.ids.first()) else 0
                val at = s?.pick ?: SelectionState.Pick(dx.toDouble(), dy.toDouble())
                onSelectionChanged(countContext(order, index, at), order)
                if (picture && s == null && !adding) pickPicture(dx, dy, letGo = true)
            } else if (state.current == null) pickPicture(dx, dy, letGo = false)
        }

        override fun lassoMoved(drag: FloatArray) {
            val points = shape.loop(drag)
            lassoScreen = points
            val now = SystemClock.uptimeMillis()
            if (now - lastPreviewAt >= PREVIEW_MS && points.size >= 6) {
                lastPreviewAt = now
                val candidates = activeLines()
                glowIds = LineLasso.takeIndices(candidates.map { it.geometry }, toDoc(points), LineLasso.Reach.WHOLE)
                    .map { candidates[it].address }
            }
            listener?.overlayChanged()
        }

        override fun lassoEnded(drag: FloatArray, adding: Boolean) {
            val points = shape.loop(drag)
            lassoScreen = null
            glowIds = emptyList()
            if (state.loop(toDoc(points), geometries(activeLines()), geometries(lines), SelectionState.Reading(), adding, cutArmed)) onSelectionChanged()
            else listener?.overlayChanged()
        }

        override fun crosshairMoved(x: Float, y: Float) {
            crosshairAt = floatArrayOf(x, y)
            glowIds = rankAt(x, y).take(1)
            listener?.overlayChanged()
        }

        override fun crosshairEnded(x: Float, y: Float, adding: Boolean) {
            crosshairAt = null
            glowIds = emptyList()
            val order = rankAt(x, y)
            if (order.isNotEmpty()) {
                val (dx, dy) = view.screenToDoc(x, y)
                state.choose(order[0], adding, SelectionState.Pick(dx.toDouble(), dy.toDouble()), geometries(activeLines()))
                onSelectionChanged(countContext(order, 0, SelectionState.Pick(dx.toDouble(), dy.toDouble())), order)
            } else listener?.overlayChanged()
        }

        override fun penButtonTap(x: Float, y: Float) = host.penButtonTap(x, y)

        override fun endSelection() = end()

        override fun nudge(phase: SelectRouter.Phase, x: Float, y: Float) = bend(phase, x, y, tip = null)

        override fun tip(phase: SelectRouter.Phase, x: Float, y: Float) = bend(phase, x, y, tip = if (phase == SelectRouter.Phase.START) tipAt(x, y) else tipGrab)

        override fun cancelled() {
            beforeNudge = emptyList()
            lassoScreen = null; crosshairAt = null; glowIds = emptyList()
            if (bendGrab != null) { liftedLines?.preview(startRecords); bendGrab = null; host.invalidate() }
            startRecords = emptyList(); tipGrab = null; ringAt = null
            listener?.overlayChanged()
        }
    }

    // ── nudge and tips (D13, D14, K15, K16) ──

    private class Tip(val id: LineAddress, val end: Boolean)
    private var tipGrab: Tip? = null
    private var bendGrab: FloatArray? = null

    private fun bend(phase: SelectRouter.Phase, x: Float, y: Float, tip: Tip?) {
        val (dx, dy) = view.screenToDoc(x, y)
        when (phase) {
            SelectRouter.Phase.START -> {
                cancelWeight()
                startRecords = selectedRecords()
                val ids = startRecords.mapTo(HashSet()) { it.address }
                beforeNudge = if (tip == null) lines.filter { it.address in ids } else emptyList()
                tipGrab = tip
                bendGrab = if (tip != null) tipPoint(tip) else floatArrayOf(dx, dy)
                if (tip == null) ringAt = floatArrayOf(x, y)
            }
            SelectRouter.Phase.MOVE -> {
                if (tipGrab == null) ringAt = floatArrayOf(x, y)
                liftedLines?.preview(bent(dx, dy)); host.invalidate(); listener?.overlayChanged()
            }
            SelectRouter.Phase.END -> {
                ringAt = null
                beforeNudge = emptyList()
                val after = bent(dx, dy)
                val gap = LineDensify.gapFor(after.filterIndexed { i, entry -> entry != startRecords[i] }.map { it.record }, 2f * density / view.zoom)
                commitLines(after.mapIndexed { i, entry ->
                    if (entry == startRecords[i]) entry
                    else entry.copy(record = LineDensify.densify(entry.record, gap))
                })
                bendGrab = null; tipGrab = null; startRecords = emptyList()
                refitBox()
                listener?.overlayChanged()
            }
        }
    }

    private fun bent(dx: Float, dy: Float): List<AddressedStroke> {
        val g = bendGrab ?: return startRecords
        val t = tipGrab
        return startRecords.map { entry ->
            val r = entry.record
            if (t != null && entry.address != t.id) return@map entry
            val radius = if (t != null) maxOf(0.35f * arcLength(r), 24f * density / view.zoom) else nudgeRadiusDp * density / view.zoom
            // D13: only the selected lines the ring reaches bend; the rest stay exactly as they are.
            if (t == null && r.samples.none { hypot(it.x - g[0], it.y - g[1]) <= radius }) return@map entry
            entry.copy(record = StrokeEdit.reshape(r, g[0], g[1], dx - g[0], dy - g[1], radius))
        }
    }

    // ── what changes when the selection does ──

    private fun onSelectionChanged(pick: CountPick? = null, order: List<LineAddress> = emptyList(), session: CountSession? = null,
                                   keepDeletedForUndo: Boolean = false) {
        if (!keepDeletedForUndo) deletedForUndo = null
        if (state.current !is SelectionState.Pixels) cutArmed = false
        wholePicture = nextIsWhole && state.current is SelectionState.Pixels; nextIsWhole = false
        selectedEpoch = host.selectionEpoch
        beforeNudge = emptyList()
        countPick = if (state.current is SelectionState.Lines) pick else null
        countOrder = if (countPick != null) order.toList() else emptyList()
        countSession = if (countPick != null) session else null
        weightRecords = null
        startRecords = emptyList()
        quad0 = null
        // Undo while a bend dot was held: letting go of it wrote the lines it began on over the undo.
        bendQuad = null; bendSource = emptyList(); bendNet.fill(0.0)
        bendGrab = null; tipGrab = null; ringAt = null
        releaseLift()
        when (val s = state.current) {
            is SelectionState.Lines -> liftedLines = host.liftLines(s.ids)
            is SelectionState.Pixels -> {
                if (refusePixelMask(s.loop)) state.clear() else {
                    val m = SelectionMask.polygon(s.loop)
                    mask = m
                    liftedPixels = liftPaint(m, keepSource = false)
                    host.paintClip = m
                    // A refused lift (nothing there, lines on the same tiles, a locked layer) is said by the host in words (G9).
                }
            }
            null -> {}
        }
        lines = visibleLines()
        selectionStart = selectedRecords()
        refitBox()
        listener?.selectionChanged()
    }

    /** The span limit alone permits hundreds of MiB of coverage; refuse before rasterisation. */
    private fun refusePixelMask(loop: List<Pt>): Boolean {
        val refusal = SelectionMaskAdmission.preflightPolygon(loop) as? SelectionMaskAdmission.Result.Refused
            ?: return false
        host.toast(refusal.reason + ".")
        return true
    }

    /**
     * SEL-c: a brush stroke ended while a paint selection is on the canvas. The lift read the paint before the stroke, so
     * it is let go and the paint under the selection is picked up again as it is now: the box still moves it, and the next
     * stroke landing inside is still kept inside. No undo step (selecting is not one, D20).
     */
    /**
     * SEL-c: a brush stroke is starting while a paint selection is on the canvas. The lift shows stand-in tiles (the paint
     * removed from its place and floating above), and a stroke painted on those would be thrown away when the lift is let
     * go. So the lifted paint is put back down, untouched (a brush stroke never comes mid-drag, so it has not moved), and
     * the stroke paints the layer itself; [reliftPaint] picks the paint up again after it. The selection and its clip stay.
     */
    fun putDownPaint() {
        if (state.current !is SelectionState.Pixels) return
        liftedPixels?.release(); liftedPixels = null
    }

    fun reliftPaint() {
        val s = state.current as? SelectionState.Pixels ?: return
        if (refusePixelMask(s.loop)) return
        liftedPixels?.release(); liftedPixels = null
        val m = mask ?: SelectionMask.polygon(s.loop)
        mask = m
        liftedPixels = liftPaint(m, keepSource = false)
        host.paintClip = m
        listener?.selectionChanged()
    }

    private fun liftPaint(m: SelectionMask, keepSource: Boolean): LiftedPixels? =
        if (state.paintOnEveryLayer) host.liftPixelsEverywhere(m, keepSource) else host.liftPixels(m, keepSource)

    private fun releaseLift() {
        liftedLines?.release(); liftedLines = null
        liftedPixels?.release(); liftedPixels = null
        host.paintClip = null
        mask = null
    }

    private fun refitBox() {
        boxDoc = when (val s = state.current) {
            is SelectionState.Lines -> {
                var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
                for (l in lines) if (l.address in s.ids) for (i in l.geometry.xs.indices) {
                    val h = l.geometry.halfWidths[i]
                    x0 = minOf(x0, l.geometry.xs[i] - h); x1 = maxOf(x1, l.geometry.xs[i] + h)
                    y0 = minOf(y0, l.geometry.ys[i] - h); y1 = maxOf(y1, l.geometry.ys[i] + h)
                }
                if (x0 > x1) null else rect(x0, y0, x1, y1)
            }
            is SelectionState.Pixels -> {
                var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
                for (p in s.loop) { x0 = minOf(x0, p.x); x1 = maxOf(x1, p.x); y0 = minOf(y0, p.y); y1 = maxOf(y1, p.y) }
                rect(x0, y0, x1, y1)
            }
            null -> null
        }
    }

    /** A box at least [MIN_BOX_DP] on screen in each direction, so its corners can be told apart. */
    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double): FloatArray {
        val min = MIN_BOX_DP * density / view.zoom
        val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
        val hw = maxOf((x1 - x0) / 2, min / 2.0); val hh = maxOf((y1 - y0) / 2, min / 2.0)
        return floatArrayOf((cx - hw).toFloat(), (cy - hh).toFloat(), (cx + hw).toFloat(), (cy - hh).toFloat(),
            (cx + hw).toFloat(), (cy + hh).toFloat(), (cx - hw).toFloat(), (cy + hh).toFloat())
    }

    // ── helpers ──

    private fun commitLines(after: List<AddressedStroke>): Boolean {
        val l = liftedLines
        val ok = if (l != null) l.commit(after) else host.replaceLines(after)
        lines = visibleLines()
        if (ok) (state.current as? SelectionState.Lines)?.let { s ->
            val now = host.whereNow(s.ids)
            if (now != s.ids) state.readdress(now)
        }
        host.invalidate()
        return ok
    }

    private fun editRecords(edit: (StrokeRecord) -> StrokeRecord): Boolean {
        if (state.current !is SelectionState.Lines) return false
        cancelWeight()
        return commitLines(selectedRecords().map { it.copy(record = edit(it.record)) })
    }

    private fun selectedRecords(): List<AddressedStroke> {
        val s = state.current as? SelectionState.Lines ?: return emptyList()
        return lines.filter { it.address in s.ids }.map { AddressedStroke(it.address, it.record) }
    }

    // Raw centreline geometry cannot describe a clipped/placed source's visible pixels.
    private fun visibleLines(): List<SelectionHost.Line> = host.visibleLines().filter { it.record.capturedPhysicalSource == null }
    /** None on a locked or hidden layer: a line nobody can see was picked by a tap, and nothing in the row worked on it. */
    private fun activeLines(): List<SelectionHost.Line> = if (host.activeLinesRefusal() != null) emptyList() else host.activeLines().filter { it.record.capturedPhysicalSource == null }

    private fun selectionSourcesAvailable(ids: Set<LineAddress>): Boolean {
        val current = host.visibleLines().filter { it.record.capturedPhysicalSource == null }.map { it.address }.toSet()
        return ids.all { it in current }
    }

    private fun geometries(ls: List<SelectionHost.Line>): List<SelectionLine> = ls.map { SelectionLine(it.address, it.geometry) }

    private fun lineById(id: LineAddress): SelectionHost.Line? =
        (byAddress ?: lines.associateBy { it.address }.also { byAddress = it })[id]

    private fun toDoc(points: FloatArray): List<Pt> = (0 until points.size / 2).map {
        val (x, y) = view.screenToDoc(points[it * 2], points[it * 2 + 1]); Pt(x.toDouble(), y.toDouble())
    }

    private fun rankAt(x: Float, y: Float): List<LineAddress> {
        val (dx, dy) = view.screenToDoc(x, y)
        val pickable = activeLines().filter { !it.locked || state.pickLocked }
        return picker.rankIndices(pickable.map { it.geometry }, dx.toDouble(), dy.toDouble(), view.zoom.toDouble()).map { pickable[it].address }
    }

    /** D5: the line a tap would take, or the NEXT one when hovering the spot just picked. */
    private fun hoverTarget(x: Float, y: Float): List<LineAddress> {
        val order = rankAt(x, y)
        if (order.isEmpty()) return emptyList()
        val s = state.current as? SelectionState.Lines
        val pick = s?.pick
        if (s != null && pick != null && s.ids.size == 1 && order.size > 1) {
            val (px, py) = view.docToScreen(pick.x.toFloat(), pick.y.toFloat())
            if (hypot(px - x, py - y) <= SelectionState.CYCLE_REACH_SCREEN_PX * density) {
                val at = order.indexOf(s.ids.first())
                return listOf(order[(at + 1).mod(order.size)])
            }
        }
        return if (s != null && order[0] in s.ids && !addArmed) emptyList() else order.take(1)
    }

    private fun insideBox(dx: Double, dy: Double): Boolean {
        val q = boxDoc ?: return false
        val poly = (0 until 4).map { Pt(q[it * 2].toDouble(), q[it * 2 + 1].toDouble()) }
        var inside = false
        var j = 3
        for (i in 0 until 4) {
            if ((poly[i].y > dy) != (poly[j].y > dy) && dx < (poly[j].x - poly[i].x) * (dy - poly[i].y) / (poly[j].y - poly[i].y) + poly[i].x) inside = !inside
            j = i
        }
        return inside
    }

    /** K16: with a pen seen, a tip's dot is there only while the pen hovers near it; with fingers only, always (1–6 lines). */
    private fun tipAt(x: Float, y: Float): Tip? {
        val s = state.current as? SelectionState.Lines ?: return null
        if (s.ids.size > 6 || nudging) return null
        val reach = TIP_REACH_DP * density
        for (l in lines) if (l.address in s.ids) for (end in listOf(false, true)) {
            val p = tipPoint(Tip(l.address, end)) ?: continue
            val (sx, sy) = view.docToScreen(p[0], p[1])
            if (hypot(sx - x, sy - y) <= reach) return Tip(l.address, end)
        }
        return null
    }

    /** The tip dots the overlay draws, in screen px (K16). */
    fun tipDots(): List<FloatArray> {
        val s = state.current as? SelectionState.Lines ?: return emptyList()
        if (s.ids.size > 6 || nudging) return emptyList()
        val out = ArrayList<FloatArray>()
        val hv = hoverAt
        for (l in lines) if (l.address in s.ids) for (end in listOf(false, true)) {
            val p = tipPoint(Tip(l.address, end)) ?: continue
            val (sx, sy) = view.docToScreen(p[0], p[1])
            if (penSeen() && (hv == null || hypot(hv[0] - sx, hv[1] - sy) > TIP_SHOW_DP * density)) continue
            if (nearCorner(sx, sy)) continue
            out.add(floatArrayOf(sx, sy))
        }
        return out
    }

    private fun nearCorner(sx: Float, sy: Float): Boolean {
        val q = boxDoc ?: return false
        for (i in 0 until 4) {
            val (cx, cy) = view.docToScreen(q[i * 2], q[i * 2 + 1])
            if (hypot(cx - sx, cy - sy) < TIP_CORNER_DP * density) return true
        }
        return false
    }

    private fun tipPoint(t: Tip): FloatArray? {
        val r = lineById(t.id)?.record ?: return null
        if (r.samples.isEmpty()) return null
        val p = if (t.end) r.samples.last() else r.samples.first()
        return floatArrayOf(p.x, p.y)
    }

    private fun arcLength(r: StrokeRecord): Float {
        var a = 0f
        for (i in 1 until r.samples.size) a += hypot(r.samples[i].x - r.samples[i - 1].x, r.samples[i].y - r.samples[i - 1].y)
        return a
    }

    private fun homographyTo(q: FloatArray): Homography? = quad0?.let { homography(it, q) } ?: boxDoc?.let { homography(it, q) }

    private fun homography(a: FloatArray, b: FloatArray): Homography? =
        Homography.fromQuads((0 until 4).map { Pt(a[it * 2].toDouble(), a[it * 2 + 1].toDouble()) }, (0 until 4).map { Pt(b[it * 2].toDouble(), b[it * 2 + 1].toDouble()) })

    private fun kindOf(ev: MotionEvent, i: Int): SelectRouter.Kind {
        val t = ev.getToolType(i)
        return if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) SelectRouter.Kind.PEN else SelectRouter.Kind.FINGER
    }

    companion object {
        /** How often the loop's preview of what it will take is recomputed (D8). */
        const val PREVIEW_MS = 50L
        /** The box is never smaller than this on screen, so its corners can be told apart. */
        const val MIN_BOX_DP = 28f
        /** A tip dot answers a touch this close (K16). */
        const val TIP_REACH_DP = 16f
        /** With a pen, a tip's dot shows while the pen hovers this close (K16). */
        const val TIP_SHOW_DP = 24f
        /** A tip dot never draws this close to a box corner; the corner wins there (K16). */
        const val TIP_CORNER_DP = 16f
    }
}

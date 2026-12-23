package cc.joycreator.joybrush.androidkit

import android.view.MotionEvent
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings
import cc.joycreator.joybrush.core.view.ViewTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Every touch that is NOT laying down a stroke (JB-2.02): two fingers pan, zoom and turn the
 * page; one finger pans when that is its job; and a quick tap of two, three or four fingers does the
 * job the person gave it ([settings], JB-FINGERS): undo, redo and hide-the-UI as shipped. Nothing here knows what a stroke is — [JbCanvasView]
 * decides which events are drawing and hands the rest here, which is what keeps "a pen draws, a
 * finger navigates" (the owner's ruling) in one readable place.
 *
 * A TAP is every finger back up within [TAP_MS] of the first going down, with no finger having
 * wandered more than [TAP_SLOP_PX]. A tap of one finger is a drawing tap when fingers draw.
 *
 * THREE OR FOUR FINGERS dragging have a job each way ([FingerMove]). While any of those jobs is not "move page" the
 * page waits until the fingers have gone [TAP_SLOP_PX] and the way they went decides the job, which then keeps the whole
 * gesture: a finger lifted ends it, and what is left on the glass moves nothing. TWO fingers are always the page's.
 * A HOLD fires once every finger has been still for the hold time, and that gesture is then over. So a gesture is only
 * ever one of tap, hold, drag or page, and never two of them.
 *
 * The two-finger turn has a [ViewTransform.SNAP_DEGREES] dead zone: a pinch that is mostly a pan
 * must not turn the page by the couple of degrees two fingers are never quite still about. Past
 * the dead zone the turn is followed in full, and on the lift the page squares up if it is nearly
 * square already.
 *
 * Cheap enough to sit between two pen samples: the whole gesture is fields, and a move costs a
 * handful of arithmetic and a loop over the pointers.
 */
class CanvasGestures(
    private val view: ViewTransform,
    private val onViewChanged: () -> Unit,
    private val onUndo: () -> Unit,
    private val onRedo: () -> Unit,
    private val onToggleUi: () -> Unit,
) {

    /**
     * Whether ONE finger pans. The view sets this once per gesture, when the first finger lands:
     * false until a pen has been seen (fingers draw then), true afterwards (LEAD_RULINGS R5 — after
     * the first pen, fingers are never dead, they navigate).
     *
     * It does not gate the two-finger pinch, and deliberately so: a second finger always means
     * "navigate, not draw", so zoom and rotation work on a device that has never seen a pen, and a
     * two-finger tap still undoes a stroke the first finger had already started.
     */
    var fingersNavigate: Boolean = false

    /** JB-FINGERS: a one-finger drag moves the page (its job is another one, and nothing took it: false). Per gesture. */
    var onePans: Boolean = true
    /** This one-finger gesture is the host's own (a document under it, a hidden interface): it has no job besides. Per gesture. */
    var oneIsHosts: Boolean = false

    /**
     * DOC-1h: something under a one-finger drag that scrolls before the page pans (a document board: web-page scroll
     * chaining, owner D1). [move] gets the finger's start and this move (screen px) and returns what the page still takes
     * ({dx, dy}); [end] is told when the drag ends. Null: a finger only pans.
     */
    interface FingerScroll {
        fun move(startX: Float, startY: Float, dx: Float, dy: Float): FloatArray
        fun end()
    }
    var fingerScroll: FingerScroll? = null

    /**
     * DOC-1i: a quick one-finger tap (screen px), only while fingers navigate: before a pen has been seen a finger draws
     * and its tap is a dot, so board taps wait for the first pen (owner G1).
     */
    var onFingerTap: ((Float, Float) -> Unit)? = null

    /**
     * DOC-1i (E1, play-while-held): one finger landing (screen px) and that gesture ending, only while fingers navigate.
     * A second finger ends the hold too (it is a pinch, not a hold).
     */
    var onFingerPress: ((Float, Float) -> Unit)? = null
    var onFingerRelease: (() -> Unit)? = null

    /** JB-FINGERS: what each gesture does, and whether the page may be zoomed and turned. UI thread, never mid-gesture. */
    var settings: FingerSettings = FingerSettings()
    /** A tap's or a hold's job that is not undo, redo or hide (those have their own callbacks). Screen px of the first finger. */
    var onJob: ((FingerJob, Float, Float) -> Unit)? = null
    enum class Phase { START, MOVE, END }
    /** A drag job: [travel] is screen px since it began, up or right counting as more. */
    var onDragJob: ((FingerJob, Phase, travel: Float) -> Unit)? = null
    /** The fingers pinched or twisted a page whose zoom or turning is locked: told once per gesture, true = turning. */
    var onLocked: ((turning: Boolean) -> Unit)? = null
    /** Runs the second argument after the first, ms, and returns the way to call it off. Null: no holds (a plain JVM test). */
    var later: ((Long, () -> Unit) -> () -> Unit)? = null

    private var callOffHold: (() -> Unit)? = null
    /** The rest of this gesture does nothing: its hold fired, or its drag job is over. */
    private var spent = false
    private var dragJob: FingerJob? = null
    private var dragFingers = 0
    private var dragSideways = false
    private var dragX0 = 0f
    private var dragY0 = 0f
    /** The page has really been moved by this gesture, so fingers that join it later do not make it another one. */
    private var pageHas = false
    private var lockedTurn = 0f
    private var lockedZoom = 1f
    private var lockTold = false

    private var pressed = false
    private var tapX = 0f
    private var tapY = 0f
    private var startX = 0f
    private var startY = 0f
    private var scrolled = false

    private var active = false
    private var handedOver = false
    private var downTimeMs = 0L
    private var maxPointers = 0
    private var wandered = false
    private var navigated = false

    // Where each pointer went down, so the tap test can ask how far it strayed.
    private val downX = HashMap<Int, Float>()
    private val downY = HashMap<Int, Float>()

    // The previous frame of a pan or a pinch.
    private var prevCx = 0f
    private var prevCy = 0f
    private var prevDist = 0f
    private var prevAngle = 0f
    private var turnBase = 0f
    private var turnArmed = false

    /**
     * Feeds one event. Returns true — the machine always consumes what it is given, because a
     * gesture that started in a drawing stroke still has to be seen through to its last finger.
     */
    fun onEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> down(ev)
            MotionEvent.ACTION_POINTER_DOWN -> pointerDown(ev)
            MotionEvent.ACTION_MOVE -> move(ev)
            MotionEvent.ACTION_POINTER_UP -> pointerUp(ev)
            MotionEvent.ACTION_UP -> up(ev)
            MotionEvent.ACTION_CANCEL -> reset()
        }
        return true
    }

    /**
     * Forgets the gesture in progress without undoing anything — what the view calls when a pen
     * takes over mid-gesture, so a stroke is never half-pan and half-navigate.
     */
    fun reset() {
        if (scrolled) { scrolled = false; fingerScroll?.end() }
        if (pressed) { pressed = false; onFingerRelease?.invoke() }
        endDragJob()
        clearJobs()
        active = false
        handedOver = false
        wandered = false
        navigated = false
        maxPointers = 0
        downX.clear()
        downY.clear()
    }

    /**
     * The view just cancelled a one-finger stroke because a second finger landed: the gesture is
     * this machine's from the NEXT event on, even though it never saw the first finger go down.
     * A tool that lets go of a finger says it too (a drag that is not a pick): that finger moves on from where it is.
     * Only the view can say this — a first touch it swallowed as a palm must NOT be adopted, or a
     * resting palm plus one finger would drag the page.
     */
    fun handOver() {
        handedOver = true
    }

    private fun clearJobs() {
        callOffHold?.invoke(); callOffHold = null
        spent = false
        dragJob = null
        pageHas = false
        lockedTurn = 0f; lockedZoom = 1f; lockTold = false
    }

    private fun endDragJob() {
        val job = dragJob ?: return
        dragJob = null
        if (job != FingerJob.NOTHING) onDragJob?.invoke(job, Phase.END, 0f)
    }

    /** The hold of the fingers now down, watched from the last one landing. */
    private fun watchHold(fingers: Int) {
        callOffHold?.invoke(); callOffHold = null
        val job = FingerMove.of(fingers, FingerMove.Kind.HOLD)?.takeIf { fingers >= 2 }?.let { settings.job(it) } ?: return
        if (job == FingerJob.NOTHING || wandered) return
        callOffHold = later?.invoke(maxOf(settings.holdMs.toLong(), TAP_MS + 50)) {
            callOffHold = null
            if (active && !wandered && !spent && dragJob == null && maxPointers == fingers) { spent = true; run(job) }
        }
    }

    private fun run(job: FingerJob) {
        when (job) {
            FingerJob.NOTHING -> {}
            FingerJob.UNDO -> onUndo()
            FingerJob.REDO -> onRedo()
            FingerJob.HIDE -> onToggleUi()
            else -> onJob?.invoke(job, tapX, tapY)
        }
    }

    /**
     * Three or four fingers moving: true when this is a drag job's, or still waiting to see which way it goes; false when
     * the page moves as with two. Fingers that join a page already moving stay with the page.
     */
    private fun dragged(ev: MotionEvent): Boolean {
        if (maxPointers < 3 || maxPointers > 4 || pageHas) return false
        val upDown = FingerMove.of(maxPointers, FingerMove.Kind.UP_DOWN)!!
        val sideways = FingerMove.of(maxPointers, FingerMove.Kind.SIDEWAYS)!!
        if (settings.job(upDown) == FingerJob.MOVE_PAGE && settings.job(sideways) == FingerJob.MOVE_PAGE) return false
        val (cx, cy) = centroid(ev, -1)
        if (dragJob == null) {
            if (ev.pointerCount < maxPointers) return true
            val dx = cx - dragX0; val dy = cy - dragY0
            if (hypot(dx, dy) < TAP_SLOP_PX) return true
            wandered = true
            dragSideways = abs(dx) > abs(dy)
            val job = settings.job(if (dragSideways) sideways else upDown)
            if (job == FingerJob.MOVE_PAGE) { rebase(ev, -1); pageHas = true; return false }
            dragJob = job
            dragFingers = ev.pointerCount
            dragX0 = cx; dragY0 = cy
            if (job != FingerJob.NOTHING) onDragJob?.invoke(job, Phase.START, 0f)
        }
        val job = dragJob ?: return true
        if (job != FingerJob.NOTHING) onDragJob?.invoke(job, Phase.MOVE, if (dragSideways) cx - dragX0 else dragY0 - cy)
        return true
    }

    // ── the gesture ───────────────────────────────────────────────────────────────────────────────

    private fun down(ev: MotionEvent) {
        endDragJob()
        clearJobs()
        active = true
        downTimeMs = ev.eventTime
        maxPointers = 1
        wandered = false
        navigated = false
        turnArmed = false
        turnBase = 0f
        downX.clear()
        downY.clear()
        downX[ev.getPointerId(0)] = ev.getX(0)
        downY[ev.getPointerId(0)] = ev.getY(0)
        prevCx = ev.getX(0)
        prevCy = ev.getY(0)
        startX = prevCx
        startY = prevCy
        tapX = prevCx
        tapY = prevCy
        if (fingersNavigate && onFingerPress != null) { pressed = true; onFingerPress?.invoke(prevCx, prevCy) }
        scrolled = false
        prevDist = 0f
        prevAngle = 0f
    }

    private fun pointerDown(ev: MotionEvent) {
        if (!active) {
            if (handedOver) adopt(ev)
            return
        }
        if (ev.pointerCount > maxPointers) maxPointers = ev.pointerCount
        if (pressed) { pressed = false; onFingerRelease?.invoke() }
        val i = ev.actionIndex
        downX[ev.getPointerId(i)] = ev.getX(i)
        downY[ev.getPointerId(i)] = ev.getY(i)
        // One more finger is another gesture, unless the page is moving or a job has it already.
        if (dragJob != null) { endDragJob(); spent = true }
        landed(ev)
    }

    /** The fingers now down are where the next move is measured from, and a hold's clock starts again. */
    private fun landed(ev: MotionEvent) {
        rebase(ev, -1)
        dragX0 = prevCx; dragY0 = prevCy
        if (!spent) watchHold(ev.pointerCount)
    }

    /**
     * A second finger landed on a gesture this machine never saw start: the first finger was
     * drawing, so the view kept its ACTION_DOWN, then cancelled the stroke and handed over. Take the
     * gesture over from here — every finger's CURRENT position counts as where it went down, and the
     * tap clock runs from the first finger's real down time — so the pinch works at once and a quick
     * two-finger tap still undoes.
     */
    private fun adopt(ev: MotionEvent) {
        clearJobs()
        active = true
        handedOver = false
        downTimeMs = ev.downTime
        maxPointers = ev.pointerCount
        wandered = false
        navigated = false
        turnArmed = false
        turnBase = 0f
        downX.clear()
        downY.clear()
        for (i in 0 until ev.pointerCount) {
            downX[ev.getPointerId(i)] = ev.getX(i)
            downY[ev.getPointerId(i)] = ev.getY(i)
        }
        tapX = ev.getX(0); tapY = ev.getY(0)
        landed(ev)
    }

    private fun move(ev: MotionEvent) {
        if (!active) { if (!handedOver) return; adopt(ev); wandered = true }   // a drag a tool let go of, never a tap
        checkWander(ev)
        if (wandered) { callOffHold?.invoke(); callOffHold = null }
        if (spent || dragged(ev)) return
        if (ev.pointerCount >= 2) {
            pinch(ev)
            if (wandered) pageHas = true
            return
        }
        if (!fingersNavigate || !onePans) return
        val x = ev.getX(0)
        val y = ev.getY(0)
        if (x != prevCx || y != prevCy) {
            var dx = x - prevCx
            var dy = y - prevCy
            val f = fingerScroll
            if (f != null && maxPointers == 1) {
                val rest = f.move(startX, startY, dx, dy)
                if (rest[0] != dx || rest[1] != dy) scrolled = true
                dx = rest[0]; dy = rest[1]
            }
            if (dx != 0f || dy != 0f) {
                view.panX += dx
                view.panY += dy
                onViewChanged()
            }
            navigated = true
        }
        prevCx = x
        prevCy = y
    }

    private fun pointerUp(ev: MotionEvent) {
        if (!active) return
        checkWander(ev)
        val i = ev.actionIndex
        downX.remove(ev.getPointerId(i))
        downY.remove(ev.getPointerId(i))
        // The finger that left is not in the next frame, so the baseline is taken without it and
        // the page does not jump once when it goes.
        rebase(ev, i)
        callOffHold?.invoke(); callOffHold = null
        if (dragJob != null) { endDragJob(); spent = true }
    }

    private fun up(ev: MotionEvent) {
        if (!active) return
        checkWander(ev)
        val isTap = !spent && !wandered && ev.eventTime - downTimeMs <= TAP_MS
        if (navigated && maxPointers >= 2 && settings.turn) {
            val c = centroid(ev, -1)
            view.snapRotation(c.first, c.second)
            onViewChanged()
        }
        if (isTap) tap(maxPointers)
        reset()
    }

    /** The pinch: the centroid moves the page, the spread zooms, the angle turns. */
    private fun pinch(ev: MotionEvent) {
        val c = centroid(ev, -1)
        val two = firstTwo(ev, -1)
        if (two == null) return
        val cx = c.first
        val cy = c.second
        val dist = two.first
        val angle = two.second
        // Closer together than this the angle is noise, so such a move only translates.
        val usable = prevDist > MIN_SPREAD_PX && dist > MIN_SPREAD_PX
        val spread = if (usable) dist / prevDist else 1f
        val twist = if (usable) wrapTurn(angle - prevAngle) else 0f
        val scale = if (settings.zoom) spread else 1f
        val step = if (settings.turn) twist else 0f
        if (!lockTold) {
            if (!settings.zoom) lockedZoom *= spread
            if (!settings.turn) lockedTurn += twist
            // Plainly a twist or a pinch, not two fingers that are never quite still about.
            if (abs(lockedTurn) > LOCKED_TURN) { lockTold = true; onLocked?.invoke(true) }
            else if (lockedZoom > LOCKED_ZOOM || lockedZoom < 1f / LOCKED_ZOOM) { lockTold = true; onLocked?.invoke(false) }
        }
        turnBase += step
        // The arming frame applies nothing, so the page does not jump by the dead zone the moment
        // the turn starts counting; every frame after it is followed in full.
        val turn = if (turnArmed) step else 0f
        if (!turnArmed && abs(turnBase) > ViewTransform.SNAP_TOLERANCE) turnArmed = true
        if (cx != prevCx || cy != prevCy || scale != 1f || turn != 0f) {
            view.applyPinch(prevCx, prevCy, cx, cy, scale, turn)
            navigated = true
            onViewChanged()
        }
        prevCx = cx
        prevCy = cy
        prevDist = dist
        prevAngle = angle
    }

    private fun tap(fingers: Int) {
        if (fingers == 1) {
            if (!fingersNavigate) return
            onFingerTap?.invoke(tapX, tapY)
            if (!oneIsHosts && settings.oneTapIsFree) settings.job(FingerMove.ONE_TAP).let { if (it != FingerJob.SELECT) run(it) }
        } else FingerMove.of(fingers, FingerMove.Kind.TAP)?.let { run(settings.job(it)) }
    }

    // ── measuring ────────────────────────────────────────────────────────────────────────────────

    /**
     * Marks the gesture as a drag if any pointer is further than [TAP_SLOP_PX] from where it went
     * down. The batched history is read too, so a fast flick that comes back inside one frame
     * cannot pass itself off as a tap and undo a stroke.
     *
     * A pointer with no recorded down position — one whose ACTION_DOWN the view swallowed as a
     * palm — counts as strayed: the safe direction, because the alternative is letting a finger
     * that has plainly moved pass the tap test and fire an undo.
     */
    private fun checkWander(ev: MotionEvent) {
        for (i in 0 until ev.pointerCount) {
            val id = ev.getPointerId(i)
            val sx = downX[id]
            val sy = downY[id]
            if (sx == null || sy == null) {
                wandered = true
                continue
            }
            for (h in 0 until ev.historySize) {
                if (strayed(ev.getHistoricalX(i, h) - sx, ev.getHistoricalY(i, h) - sy)) wandered = true
            }
            if (strayed(ev.getX(i) - sx, ev.getY(i) - sy)) wandered = true
        }
    }

    private fun strayed(dx: Float, dy: Float): Boolean = hypot(dx, dy) > TAP_SLOP_PX

    /** Mean of every pointer but [skip] (-1 for all of them), in screen px. */
    private fun centroid(ev: MotionEvent, skip: Int): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        var n = 0
        for (i in 0 until ev.pointerCount) {
            if (i == skip) continue
            x += ev.getX(i)
            y += ev.getY(i)
            n++
        }
        if (n == 0) return Pair(ev.getX(0), ev.getY(0))
        return Pair(x / n, y / n)
    }

    /** Distance and direction between the first two pointers but [skip], or null if only one is left. */
    private fun firstTwo(ev: MotionEvent, skip: Int): Pair<Float, Float>? {
        var a = -1
        var b = -1
        var seen = 0
        for (i in 0 until ev.pointerCount) {
            if (i == skip) continue
            if (seen == 0) a = i else if (seen == 1) b = i
            seen++
        }
        if (a < 0 || b < 0) return null
        val dx = ev.getX(b) - ev.getX(a)
        val dy = ev.getY(b) - ev.getY(a)
        return Pair(hypot(dx, dy), atan2(dy.toDouble(), dx.toDouble()).toFloat())
    }

    /** Re-reads the baseline without applying anything: the set of pointers has changed. */
    private fun rebase(ev: MotionEvent, skip: Int) {
        val c = centroid(ev, skip)
        prevCx = c.first
        prevCy = c.second
        val two = firstTwo(ev, skip)
        prevDist = if (two == null) 0f else two.first
        prevAngle = if (two == null) 0f else two.second
    }

    /** A turn between two frames is always the SHORT way round, or 179° → -179° spins the page. */
    private fun wrapTurn(a: Float): Float {
        val twoPi = 2.0 * PI
        var r = (a + PI) % twoPi
        if (r < 0.0) r += twoPi
        return (r - PI).toFloat()
    }

    companion object {
        /** Every finger has to be back up within this long of the first going down, ms. */
        const val TAP_MS = 250L

        /** …and none of them may wander further than this, screen px. */
        const val TAP_SLOP_PX = 20f

        /** Below this separation the two-finger angle is noise, so a move only translates, screen px. */
        const val MIN_SPREAD_PX = 12f

        /** A twist (radians) or pinch this plain on a page that is locked says it is locked. */
        const val LOCKED_TURN = 0.26f
        const val LOCKED_ZOOM = 1.25f
    }
}

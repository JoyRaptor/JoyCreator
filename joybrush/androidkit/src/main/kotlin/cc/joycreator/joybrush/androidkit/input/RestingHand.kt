package cc.joycreator.joybrush.androidkit.input

import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.hypot

/**
 * The hand that holds the pen rests on the glass (12-23). This stands before everything that takes touches and lets through
 * only the pen and the fingers that mean something, so no tool, gesture or button has to know what a palm is: with a hand down
 * they get the very events they would have got without it.
 *
 * A finger is a RESTING hand, for as long as it stays down, when
 * - it lands while the pen touches the glass,
 * - it is still down when the pen lands (it was there first, as a palm is): whoever had it is told ACTION_CANCEL before the
 *   pen's ACTION_DOWN, and [onHand] may put back what it had begun,
 * and on the page ([page]; not over buttons, which the other hand may press while the pen hovers) also when
 * - it lands while the pen hovers or has just lifted ([isHandNow]),
 * - it lands beside a resting hand shortly after the pen was used (a hand rolls, and puts down a knuckle),
 * - it has lain still at the edge of the glass, holding the tablet, when another finger lands.
 *
 * The phone's glass and its pen may be two devices, each with a stream of its own, so contacts are kept by device and id.
 */
class RestingHand(
    /** Screen px in a millimetre. */
    private val pxPerMm: Float,
    private val page: Boolean,
    private val penHovers: () -> Boolean = { false },
    /** How wide the glass is, for its edges; 0 = not known. */
    private val width: () -> Int = { 0 },
) {
    private class Contact(val finger: Boolean, val x0: Float, val y0: Float, val landedAt: Long) {
        var x = x0
        var y = y0
        var stray = 0f
        var resting = false
        private var felt = Float.NaN
        /** Whether the contact did anything in [ev]: with a hand beside it a still pen is told of again each time the hand rolls. */
        fun news(ev: MotionEvent, i: Int): Boolean {
            val now = ev.getPressure(i) + 7 * ev.getAxisValue(MotionEvent.AXIS_TILT, i) + 31 * ev.getOrientation(i)
            val same = now == felt && (0 until ev.historySize).all { ev.getHistoricalX(i, it) == x && ev.getHistoricalY(i, it) == y } && ev.getX(i) == x && ev.getY(i) == y
            felt = now
            return !same
        }
        fun at(ev: MotionEvent, i: Int) {
            for (h in 0 until ev.historySize) stray = maxOf(stray, hypot(ev.getHistoricalX(i, h) - x0, ev.getHistoricalY(i, h) - y0))
            x = ev.getX(i); y = ev.getY(i)
            stray = maxOf(stray, hypot(x - x0, y - y0))
        }
    }

    private val down = LinkedHashMap<Long, Contact>()
    private var penAt = Long.MIN_VALUE / 2
    private var streamAt = 0L

    /**
     * Fingers that had begun something are a hand after all, or the phone took their touch away, and what they did is nothing
     * a person meant: they have not been down long, or have gone no further than a hand rolls. Called before the cancel.
     * [maybeMeant]: the phone took a touch that had been going on for a while, so what it painted may be a small drawing.
     */
    var onHand: ((maybeMeant: Boolean) -> Unit)? = null
    /** Another watcher that sees more of the screen (the whole window's): the pen and the hands it holds back count here too. */
    var beside: RestingHand? = null

    private fun lastPen() = maxOf(penAt, beside?.penAt ?: penAt)

    /** A finger landing now is the pen's hand: the pen hovers, or was on the glass a moment ago. */
    fun isHandNow(now: Long = SystemClock.uptimeMillis()): Boolean = penHovers() || now - lastPen() < JUST_LIFTED_MS

    /** When the first of the fingers now down, and not resting, landed; null with none. */
    fun fingerSince(): Long? = live().filter { it.finger }.minOfOrNull { it.landedAt }

    private fun key(ev: MotionEvent, i: Int) = (ev.deviceId.toLong() shl 8) or ev.getPointerId(i).toLong()
    private fun live() = down.values.filter { !it.resting }

    /** Passes [ev] on to [to] without the resting hand. What [to] says, or true when there is nothing to pass on. */
    fun filter(ev: MotionEvent, to: (MotionEvent) -> Boolean): Boolean {
        val action = ev.actionMasked
        val now = ev.eventTime
        val device = ev.deviceId.toLong()
        val i = ev.actionIndex
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (action == MotionEvent.ACTION_DOWN) down.keys.removeAll { it shr 8 == device }
                // A pen whose lift never came must not make a palm of every finger from then on.
                if (now - penAt > PEN_AWAY_MS) down.values.removeAll { !it.finger }
                // A touch whose beginning went elsewhere: those already down were nobody's palm.
                for (k in 0 until ev.pointerCount) if (k != i && key(ev, k) !in down) {
                    if (down.isEmpty()) streamAt = ev.downTime
                    down[key(ev, k)] = Contact(isFinger(ev, k), ev.getX(k), ev.getY(k), ev.downTime)
                }
                val c = Contact(isFinger(ev, i), ev.getX(i), ev.getY(i), now)
                if (c.finger) {
                    c.resting = ev.getToolType(i) == TOOL_TYPE_PALM || down.values.any { !it.finger } ||
                        page && (isHandNow(now) || joinsHand(c, now))
                    if (!c.resting && page) letGo(ev, now, to) { holdsTablet(it, now) }
                } else {
                    letGo(ev, now, to) { it.finger }
                    penAt = now
                }
                val first = live().isEmpty()
                down[key(ev, i)] = c
                if (c.resting) return true
                if (first) streamAt = now
                return send(ev, if (first) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, to)
            }
            MotionEvent.ACTION_MOVE -> {
                var news = false
                for (k in 0 until ev.pointerCount) {
                    val c = down[key(ev, k)]
                    if (c == null || c.news(ev, k) && !c.resting) news = true
                    c?.at(ev, k)
                    if (c?.finger == false) penAt = now
                }
                if (!news && down.values.any { it.resting }) return true
                return send(ev, action, to)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val c = down[key(ev, i)]
                // The last of its device to lift: any other still noted has gone without a word.
                if (action == MotionEvent.ACTION_UP) down.keys.removeAll { it shr 8 == device && it != key(ev, i) }
                c?.at(ev, i)
                if (c?.finger == false) penAt = now
                val took = if (c?.resting == true) true
                    else send(ev, if (live().size > 1) MotionEvent.ACTION_POINTER_UP else MotionEvent.ACTION_UP, to)
                down.remove(key(ev, i))
                return took
            }
            MotionEvent.ACTION_CANCEL -> {
                val under = live()
                if (under.isNotEmpty() && under.all { it.finger }) handWas(under, now, taken = true)
                down.keys.removeAll { it shr 8 == device }
                return to(ev)
            }
        }
        return to(ev)
    }

    private fun handWas(hand: List<Contact>, now: Long, taken: Boolean) {
        val soon = now - hand.minOf { it.landedAt } < SOON_MS
        if (soon || hand.maxOf { it.stray } < ROLL_MM * pxPerMm) onHand?.invoke(taken && !soon)
    }

    /** Whether a finger landing at [c] is one more part of a hand that rests by the pen. */
    private fun joinsHand(c: Contact, now: Long): Boolean = now - lastPen() < PEN_AWAY_MS && listOfNotNull(this, beside).any { h ->
        h.down.values.any { it.resting && hypot(it.x - c.x, it.y - c.y) < HAND_MM * pxPerMm }
    }

    private fun holdsTablet(c: Contact, now: Long): Boolean =
        c.finger && atEdge(c.x0) && c.stray < STILL_MM * pxPerMm && now - c.landedAt > HOLDS_MS

    /** So near the side of the glass that it may be the thumb that holds the tablet. */
    fun atEdge(x: Float): Boolean = width().let { w -> w > 0 && (x < EDGE_MM * pxPerMm || x > w - EDGE_MM * pxPerMm) }

    /** The contacts under way, if [hand] is true of every one, were a resting hand all along: what they had begun ends. */
    private fun letGo(ev: MotionEvent, now: Long, to: (MotionEvent) -> Boolean, hand: (Contact) -> Boolean) {
        val under = live()
        if (under.isEmpty() || !under.all(hand)) return
        handWas(under, now, taken = false)
        val e = MotionEvent.obtain(streamAt, now, MotionEvent.ACTION_CANCEL, under[0].x, under[0].y, ev.metaState)
        e.source = ev.source
        try { to(e) } finally { e.recycle() }
        under.forEach { it.resting = true }
    }

    /** [ev] as [action], holding only the contacts that do not rest. */
    private fun send(ev: MotionEvent, action: Int, to: (MotionEvent) -> Boolean): Boolean {
        val n = ev.pointerCount
        val keep = (0 until n).filter { down[key(ev, it)]?.resting != true }
        if (keep.isEmpty()) return true
        if (keep.size == n && action == ev.actionMasked) return to(ev)
        val shown = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)
            action or (keep.indexOf(ev.actionIndex).coerceAtLeast(0) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT) else action
        val props = Array(keep.size) { k -> MotionEvent.PointerProperties().also { ev.getPointerProperties(keep[k], it) } }
        // Made in the screen's own px and then shifted, so rawX and rawY stay true for the views that drag by them.
        val dx = ev.rawX - ev.x
        val dy = ev.rawY - ev.y
        val last = ev.historySize
        fun coords(h: Int) = Array(keep.size) { k ->
            MotionEvent.PointerCoords().also {
                if (h < last) ev.getHistoricalPointerCoords(keep[k], h, it) else ev.getPointerCoords(keep[k], it)
                it.x += dx; it.y += dy
            }
        }
        fun time(h: Int) = if (h < last) ev.getHistoricalEventTime(h) else ev.eventTime
        val e = MotionEvent.obtain(streamAt, time(0), shown, keep.size, props, coords(0), ev.metaState, ev.buttonState,
            ev.xPrecision, ev.yPrecision, ev.deviceId, ev.edgeFlags, ev.source, ev.flags)
        // Every reading the pen batched into this event goes along, or its line would lose its curves beside a palm.
        for (h in 1..last) e.addBatch(time(h), coords(h), ev.metaState)
        e.offsetLocation(-dx, -dy)
        return try { to(e) } finally { e.recycle() }
    }

    private fun isFinger(ev: MotionEvent, i: Int) = ev.getToolType(i).let {
        it != MotionEvent.TOOL_TYPE_STYLUS && it != MotionEvent.TOOL_TYPE_ERASER && it != MotionEvent.TOOL_TYPE_MOUSE
    }

    companion object {
        /** MotionEvent.TOOL_TYPE_PALM, which the SDK hides: a phone that knows a palm says so. */
        private const val TOOL_TYPE_PALM = 5
        const val JUST_LIFTED_MS = 400L
        /** A finger nearer than this to a resting one is part of the same hand. */
        const val HAND_MM = 35f
        /** The pen was last on the glass this long ago: a finger is a finger again, wherever it lands. */
        const val PEN_AWAY_MS = 3000L
        /** What a hand did before the pen came is not meant while it is this new, or went no further than a hand rolls. */
        const val SOON_MS = 400L
        const val ROLL_MM = 12f
        const val EDGE_MM = 5f
        const val STILL_MM = 3f
        const val HOLDS_MS = 600L
    }
}

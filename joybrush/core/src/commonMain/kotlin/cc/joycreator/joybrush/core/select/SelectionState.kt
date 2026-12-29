package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.vector.StrokePicker

/**
 * JB-5.20e — what is selected, and the rules that change it (spec D3, D6, D9, and the owner's pick P6). Pure: no view,
 * no engine, no undo. Selecting, cycling and re-reading a loop are never undo steps (D20); the edits that follow are.
 *
 * Lines are given as [SelectionLine]s (the picker's and the eraser's view of a line: centreline plus half-widths), in drawing
 * order, the most recent last. Coordinates are document px; [screenPerDoc] is the zoom, because every distance a finger
 * aims at is a SCREEN distance.
 */
class SelectionState(
    private val picker: StrokePicker = StrokePicker(),
    private val items: Items = Items.NONE,
) {

    /**
     * What a line is besides its geometry (JB-5.20a: `StrokeRecord.locked`, `StrokeRecord.groupId`). A LOCKED line is
     * skipped by taps, loops and choices unless [pickLocked] is on; a line in a GROUP brings its whole group (within the
     * lines given) into or out of the selection with it.
     */
    interface Items {
        fun locked(id: LineAddress): Boolean = false
        fun group(id: LineAddress): String? = null
        /** Every line a group may bring with it (a group can reach across layers); null = the lines given with the pick. */
        fun groupMates(): Collection<LineAddress>? = null

        companion object {
            val NONE: Items = object : Items {}
        }
    }

    /** The Select menu's "Pick locked lines too". */
    var pickLocked: Boolean = false

    private fun pickable(lines: List<SelectionLine>): List<SelectionLine> = if (pickLocked) lines else lines.filter { !items.locked(it.address) }

    /** [ids] with every member of their groups, on whatever layer the picker can see ([Items.groupMates]), else among [scope]. */
    private fun withGroups(ids: Collection<LineAddress>, scope: List<SelectionLine>): Set<LineAddress> {
        val groups = ids.mapNotNull { items.group(it) }.toSet()
        if (groups.isEmpty()) return ids.toSet()
        val out = ids.toMutableSet()
        for (l in items.groupMates() ?: scope.map { it.address }) if ((pickLocked || !items.locked(l)) && items.group(l) in groups) out.add(l)
        return out
    }

    /** Map geometry ordinals immediately, while ownership remains paired in candidate order. */
    private fun taken(scope: List<SelectionLine>, loop: List<Pt>, reach: LineLasso.Reach): List<LineAddress> {
        val candidates = pickable(scope)
        return LineLasso.takeIndices(candidates.map { it.geometry }, loop, reach).map { candidates[it].address }
    }

    /** How a kept loop is read (D9): the three chips on the bar. */
    data class Reading(
        val take: Take = Take.AUTO,
        val reach: LineLasso.Reach = LineLasso.Reach.WHOLE,
        val allLayers: Boolean = false,
    )

    /** AUTO: the lines a loop encloses, or its paint when it encloses none (JB-5.20 D11). */
    enum class Take { AUTO, LINES, PIXELS }

    /** Where the last pick tapped, so a tap on the same spot can take the next line under it (D3). */
    data class Pick(val x: Double, val y: Double)

    sealed interface Selection

    /** Lines by id. [loop] and [reading] are present when a loop made it (so the chips can re-read it). */
    data class Lines(val ids: Set<LineAddress>, val loop: List<Pt>?, val reading: Reading?, val pick: Pick?) : Selection

    /** Paint inside [loop] on one layer. [linesInLoop] is what the Lines chip would take, for its count. */
    data class Pixels(val loop: List<Pt>, val reading: Reading, val linesInLoop: Int) : Selection

    var current: Selection? = null
        private set

    fun clear() { current = null }

    /** G9: a pasted paint selection, [loop] where it landed (nothing is read from the lines under it). */
    fun adoptPixels(loop: List<Pt>, reading: Reading = Reading(take = Take.PIXELS)) { current = Pixels(loop, reading, 0) }

    /** Select known addresses; callers restoring identities or a layer scope can keep that exact set. */
    fun selectLines(ids: Collection<LineAddress>, scope: List<SelectionLine>, expandGroups: Boolean = true) {
        current = ids.takeIf { it.isNotEmpty() }?.let {
            Lines(if (expandGroups) withGroups(it, scope) else it.toSet(), null, null, null)
        }
    }

    /** The selected lines are the same lines under other addresses (a frame's line moved onto the page). */
    fun readdress(ids: Set<LineAddress>) { (current as? Lines)?.let { if (ids.isNotEmpty()) current = it.copy(ids = ids) } }

    /**
     * A tap at ([x], [y]). [insideBox] says whether the point is inside the live box (D6). [adding] is the owner's
     * add-mode (P6: the ＋ chip or a resting thumb, or "tap adds"). Returns true when the selection changed.
     *
     * - Same spot (within [CYCLE_REACH_SCREEN_PX]) as the pick that made a one-line selection: the next line under it,
     *   wrapping, with NO time window (D3: the owner re-taps when he sees the wrong line, slower than a double-tap).
     * - On a line: that line alone, or with [adding] toggled in or out of a line selection.
     * - On nothing, inside the box: nothing changes (the likeliest mis-tap while working the handles).
     * - On nothing, outside the box: the selection ends.
     */
    fun tap(x: Double, y: Double, screenPerDoc: Double, lines: List<SelectionLine>, adding: Boolean, insideBox: (Double, Double) -> Boolean): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        val zoom = if (screenPerDoc.isFinite() && screenPerDoc > 0.0) screenPerDoc else 1.0
        val candidates = pickable(lines)
        val order = picker.rankIndices(candidates.map { it.geometry }, x, y, zoom).map { candidates[it].address }
        val cur = current
        if (cur is Lines && cur.ids.size == 1 && cur.pick != null && !adding && order.size > 1) {
            val reach = CYCLE_REACH_SCREEN_PX / zoom
            val dx = x - cur.pick.x; val dy = y - cur.pick.y
            if (dx * dx + dy * dy <= reach * reach) {
                val at = order.indexOf(cur.ids.first())
                val next = order[(at + 1).mod(order.size)]
                current = Lines(withGroups(listOf(next), lines), null, null, Pick(cur.pick.x, cur.pick.y))
                return true
            }
        }
        if (order.isNotEmpty()) {
            val id = order[0]
            if (adding && cur is Lines) {
                val unit = withGroups(listOf(id), lines)
                val ids = if (id in cur.ids) cur.ids - unit else cur.ids + unit
                current = if (ids.isEmpty()) null else Lines(ids, null, null, null)
                return true
            }
            val was = current
            current = Lines(withGroups(listOf(id), lines), null, null, Pick(x, y))
            return was != current
        }
        if (cur == null || insideBox(x, y)) return false
        if (adding && cur is Pixels) return false   // a slip while adding or cutting loses no selection
        current = null
        return true
    }

    /**
     * One line chosen some other way than a tap: the finger crosshair, the fan, or a step of the count scrubber (K11).
     * The owner's K12: with [adding], it is added (or taken back out), exactly as a tap would be; without, it is the whole
     * new selection. [at] is where the pick happened, so a later tap on that spot keeps cycling from it.
     */
    fun choose(id: LineAddress, adding: Boolean, at: Pick?, lines: List<SelectionLine> = emptyList()) {
        if (!pickLocked && items.locked(id)) return
        val unit = withGroups(listOf(id), lines)
        val cur = current
        if (adding && cur is Lines) {
            val ids = if (id in cur.ids) cur.ids - unit else cur.ids + unit
            current = if (ids.isEmpty()) null else Lines(ids, null, null, null)
            return
        }
        current = Lines(unit, null, null, at)
    }

    /** The additive count browses one unit while keeping the other selected units unchanged. */
    fun countBaseWithout(id: LineAddress, lines: List<SelectionLine>): Set<LineAddress> =
        ((current as? Lines)?.ids ?: emptySet()) - withGroups(listOf(id), lines)

    /** Atomically choose against the count gesture's fixed base. Picking never writes drawing/history. */
    fun chooseFromBase(id: LineAddress, base: Set<LineAddress>, at: Pick, lines: List<SelectionLine>): Boolean {
        if (lines.none { it.address == id } || (!pickLocked && items.locked(id))) return false
        current = Lines(base.toSet() + withGroups(listOf(id), lines), null, null, at)
        return true
    }

    /**
     * A finished loop (D8, D9). [here] is the active layer's lines, [everywhere] every visible layer's (for the
     * All layers chip). With [adding] and a line selection live, the loop's lines are added, or removed when every one of
     * them is already selected (Concepts' "lasso again to subtract", which here cannot mean "drag inside the box": that
     * moves it). Fewer than three points selects nothing and changes nothing.
     */
    fun loop(loop: List<Pt>, here: List<SelectionLine>, everywhere: List<SelectionLine>, reading: Reading, adding: Boolean, cutting: Boolean = false): Boolean {
        if (loop.size < 3) return false
        val cur = current
        if (adding && cur is Pixels) {
            // DAY-5: a paint selection grows by the loop, or loses it.
            val next = if (cutting) LoopShapes.cut(cur.loop, loop) else LoopShapes.add(cur.loop, loop)
            current = if (next.size < 3) null else Pixels(next, cur.reading, taken(here, next, cur.reading.reach).size)
            return true
        }
        if (adding && cur is Lines) {
            val scope = if (reading.allLayers) everywhere else here
            val taken = withGroups(taken(scope, loop, reading.reach), scope).toList()
            if (taken.isEmpty()) return false
            val ids = if (taken.all { it in cur.ids }) cur.ids - taken.toSet() else cur.ids + taken
            current = if (ids.isEmpty()) null else Lines(ids, null, null, null)
            return true
        }
        current = read(loop, here, everywhere, reading)
        return true
    }

    /**
     * The chips changed (D9, owner's K13): the SAME loop is read again. Returns a sentence, and changes nothing, when the
     * reading cannot apply; null when it applied. A selection without a loop cannot be re-read and is left alone.
     *
     * K13, "line filters imply lines": the Select tool passes [Take.LINES] whenever the owner taps Lines, Whole, Touching
     * or All layers. Asked for lines and none is enclosed whole, this falls back to the lines the loop touches (and the
     * resulting [Lines.reading] says Touching, so the chip follows), "because that's what I was meaning anyway" (owner).
     * Only a loop that touches no line at all stays on paint, with [NO_LINES]; asked for every layer it is then the paint
     * of every layer (DAY-8, 12-25; "Paint can be moved on one layer at a time" was the answer before).
     */
    fun reread(reading: Reading, here: List<SelectionLine>, everywhere: List<SelectionLine>): String? {
        val cur = current
        val loop = when (cur) { is Lines -> cur.loop; is Pixels -> cur.loop; null -> null } ?: return null
        var next = read(loop, here, everywhere, reading)
        if (next is Pixels && reading.take == Take.LINES) {
            if (reading.reach == LineLasso.Reach.WHOLE) next = read(loop, here, everywhere, reading.copy(reach = LineLasso.Reach.TOUCHING))
            if (next is Pixels && !reading.allLayers) return NO_LINES
        }
        // DAY-8: every layer asked for, and no line in the loop on any: the paint of every layer is meant.
        if (next is Pixels && reading.allLayers) next = next.copy(reading = reading.copy(take = Take.PIXELS))
        current = next
        return null
    }

    /** DAY-8: the paint selected is every layer's, not one's. */
    val paintOnEveryLayer: Boolean get() = (current as? Pixels)?.reading?.allLayers == true

    /** DAY-8: the paint selection on one layer again (Fill paints one). */
    fun paintOnOneLayer() { (current as? Pixels)?.let { c -> current = c.copy(reading = c.reading.copy(allLayers = false)) } }

    /** After the box moved the selection through [h], the kept loop moves with it, so a later re-read reads where it is. */
    fun moved(h: Homography) {
        val cur = current ?: return
        fun carry(loop: List<Pt>): List<Pt>? = loop.map { h.apply(it) }.takeIf { m -> m.all { it.x.isFinite() && it.y.isFinite() } }
        current = when (cur) {
            is Lines -> cur.copy(loop = cur.loop?.let { carry(it) }, pick = null)
            is Pixels -> carry(cur.loop)?.let { cur.copy(loop = it) } ?: cur
        }
    }

    /**
     * EVD-g: after a Bend through [map] the kept PAINT loop bends with the paint, so the clip, the box and a later re-read
     * follow it. The loop is densified first (a box's four corners would stay four straight sides). False when a point
     * lands nowhere; the selection is then left as it was.
     */
    fun bent(map: (Double, Double) -> Pt?): Boolean {
        val cur = current as? Pixels ?: return false
        val dense = LoopShapes.strung(LoopShapes.contours(cur.loop).map(::densify))
        val out = ArrayList<Pt>(dense.size)
        for (p in dense) out += map(p.x, p.y)?.takeIf { it.x.isFinite() && it.y.isFinite() } ?: return false
        current = cur.copy(loop = out)
        return true
    }

    private fun densify(loop: List<Pt>): List<Pt> {
        if (loop.size < 2) return loop
        var perimeter = 0.0
        for (i in loop.indices) { val a = loop[i]; val b = loop[(i + 1) % loop.size]; perimeter += kotlin.math.hypot(b.x - a.x, b.y - a.y) }
        val step = maxOf(BEND_LOOP_STEP, perimeter / BEND_LOOP_MAX_POINTS)
        val out = ArrayList<Pt>()
        for (i in loop.indices) {
            val a = loop[i]; val b = loop[(i + 1) % loop.size]
            val n = maxOf(1, kotlin.math.ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / step).toInt())
            for (k in 0 until n) out += Pt(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n)
        }
        return out
    }

    private fun read(loop: List<Pt>, here: List<SelectionLine>, everywhere: List<SelectionLine>, reading: Reading): Selection {
        val scope = if (reading.allLayers) everywhere else here
        val lines = withGroups(taken(scope, loop, reading.reach), scope).toList()
        if (reading.take != Take.PIXELS && lines.isNotEmpty()) return Lines(lines.toSet(), loop, reading, null)
        return Pixels(loop, reading, lines.size)
    }

    companion object {
        /** Two taps this close, in screen px, are "the same spot" (JB-5.02's reach, without its time window). */
        const val CYCLE_REACH_SCREEN_PX = 6.0

        const val NO_LINES = "This loop doesn't touch any lines."

        /** A bent loop gets a point at least every this many document px, and at most [BEND_LOOP_MAX_POINTS] in all. */
        private const val BEND_LOOP_STEP = 4.0
        private const val BEND_LOOP_MAX_POINTS = 4000
    }
}

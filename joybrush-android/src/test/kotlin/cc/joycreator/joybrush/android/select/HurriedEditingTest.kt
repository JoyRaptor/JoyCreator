package cc.joycreator.joybrush.android.select

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LineEditResult
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.select.SelectionLine
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeCodec
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Selecting and editing as a hurried person does (12-24): hundreds of lines at once and across layers, tiny and back,
 * turned and flipped many times, a group inside a group, undo through all of it, saved and opened half way. Whatever is
 * done and undone, the drawing must come back exactly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HurriedEditingTest {
    private val other = LinePlane("other", null)

    /** A drawing with a real history: each edit the tool sends is made, published and answered, and is one undo step. */
    private class Drawing(var planes: Map<LinePlane, List<StrokeRecord>>) {
        val rig = Rig(planes)
        var tool = SelectTool(rig.host, 1f) { true }
        val undo = ArrayList<Map<LinePlane, List<StrokeRecord>>>()
        val redo = ArrayList<Map<LinePlane, List<StrokeRecord>>>()
        private var worked = 0

        init { rig.canvas.visible = planes.keys.toList(); rig.canvas.active = listOf(planeP) }

        /** The engine works through what it was sent. */
        fun settle() {
            while (worked < rig.canvas.submitted.size) {
                val (edit, done) = rig.canvas.submitted[worked++]
                undo += planes; redo.clear()
                planes = planes.mapValues { (plane, list) -> made(edit, plane, list) }
                show(done)
            }
        }

        private fun LineAddress.on(p: LinePlane) = layerId == p.layerId && celId == p.celId

        private fun made(edit: LineEdit, plane: LinePlane, list: List<StrokeRecord>): List<StrokeRecord> = when (edit) {
            is LineEdit.Replace -> {
                val after = edit.after.filter { it.address.on(plane) }.associateBy { it.record.id }
                var top = list.maxOfOrNull { it.seq } ?: 0L
                list.filter { plane.address(it.id) !in edit.left }.map { r -> after[r.id]?.record?.copy(seq = r.seq) ?: r } +
                    edit.arrived.filter { it.address.on(plane) }.map { it.record.copy(seq = ++top) }
            }
            is LineEdit.Add -> {
                var top = list.maxOfOrNull { it.seq } ?: 0L
                list + edit.records.filter { it.address.on(plane) }.map { it.record.copy(seq = ++top) }
            }
            is LineEdit.Delete -> list.filter { plane.address(it.id) !in edit.ids }
            is LineEdit.Split -> {
                val shorter = edit.after.associate { it.address to it.record }
                val left = list.filter { plane.address(it.id) !in edit.removed }.map { r -> shorter[plane.address(r.id)]?.copy(seq = r.seq) ?: r }
                val plan = cc.joycreator.joybrush.androidkit.lines.LineCutPlan.plan(left, emptyList(), edit.cuts.filter { it.address.on(plane) })
                (left.map { r -> plan.first[r.id] ?: plan.moves[r.seq]?.let { r.copy(seq = it) } ?: r } + plan.extra).sortedBy { it.seq }
            }
            else -> error("not used here")
        }

        private fun show(done: ((LineEditResult) -> Unit)? = null) {
            rig.publish(planes)
            done?.invoke(LineEditResult(true))
            SelectionSync.afterLinesChanged(tool, rig.host)
        }

        fun undo() { redo += planes; planes = undo.removeAt(undo.lastIndex); show() }
        fun redo() { undo += planes; planes = redo.removeAt(redo.lastIndex); show() }

        /** Saved, closed and opened again: another drawing to the tool, holding what the file holds. */
        fun saveAndReopen() {
            tool.end()
            planes = planes.mapValues { StrokeCodec.decodeAll(StrokeCodec.encodeAll(it.value)) }
            undo.clear(); redo.clear()
            rig.canvas.epoch++
            rig.publish(planes)
            tool = SelectTool(rig.host, 1f) { true }
        }

        fun box(to: (Float, Float) -> Pair<Float, Float>): Boolean {
            val q = tool.boxDoc!!.copyOf()
            for (i in 0 until 4) { val (x, y) = to(q[i * 2], q[i * 2 + 1]); q[i * 2] = x; q[i * 2 + 1] = y }
            tool.beginBox()
            val ok = tool.boxTo(q) && tool.commitBox()
            settle()
            return ok
        }
        private fun centre(): Pair<Float, Float> = tool.boxDoc!!.let { q -> (q[0] + q[2] + q[4] + q[6]) / 4 to (q[1] + q[3] + q[5] + q[7]) / 4 }
        fun scale(by: Float): Boolean { val (cx, cy) = centre(); return box { x, y -> cx + (x - cx) * by to cy + (y - cy) * by } }
        fun turn(degrees: Double): Boolean {
            val (cx, cy) = centre(); val c = cos(Math.toRadians(degrees)); val s = sin(Math.toRadians(degrees))
            return box { x, y -> (cx + (x - cx) * c - (y - cy) * s).toFloat() to (cy + (x - cx) * s + (y - cy) * c).toFloat() }
        }

        fun tap(x: Float, y: Float) {
            val t = android.os.SystemClock.uptimeMillis()
            for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
                val at = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
                val ev = MotionEvent.obtain(t, t, a, 1, props, at, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
                if (a == MotionEvent.ACTION_DOWN) tool.down(ev, 0, ViewTransform()) else tool.event(ev, ViewTransform())
                ev.recycle()
            }
        }

        /** Nothing in the hand, then a tap. */
        fun pick(x: Float, y: Float) { tool.end(); tap(x, y) }

        fun selected(): Set<LineAddress> = (tool.selection as? SelectionState.Lines)?.ids.orEmpty()
        fun names() = selected().map { it.recordId }.toSet()
        fun select(vararg ids: String) = tool.selectAddresses(planes.flatMap { (p, l) -> l.filter { it.id in ids }.map { p.address(it.id) } })
        fun group(id: String?) { assertTrue(tool.groupSelection(id)); settle() }
        fun duplicate() { var n = 0; assertTrue(tool.duplicate { "copy-${n++}" }); settle() }
        fun line(id: String) = planes.values.flatten().single { it.id == id }
        fun all() = planes.flatMap { (p, l) -> l.map { p.address(it.id) } }
    }

    private fun page() = mapOf(
        planeP to listOf(lineRecord("a", 1, y = 40f), lineRecord("b", 2, y = 80f), lineRecord("c", 3, y = 120f), lineRecord("d", 4, y = 160f)),
        other to listOf(lineRecord("o", 1, y = 200f)),
    )

    private fun same(before: StrokeRecord, now: StrokeRecord, px: Float, said: String) {
        assertEquals("$said: points of ${now.id}", before.samples.size, now.samples.size)
        val off = before.samples.indices.maxOf { maxOf(abs(before.samples[it].x - now.samples[it].x), abs(before.samples[it].y - now.samples[it].y)) }
        assertTrue("$said: ${now.id} came back $off px off", off <= px)
        assertEquals("$said: width of ${now.id}", before.widthScale, now.widthScale, 0.002f * before.widthScale)
        assertEquals("$said: feel of ${now.id}", before.screenPerDoc, now.screenPerDoc, 0.002f * before.screenPerDoc)
    }

    @Test fun shrunkToAlmostNothingAndBackTheLinesAreAsTheyWere() {
        val d = Drawing(page())
        val before = d.planes
        assertTrue(d.select("a", "b", "c", "d", "o"))
        assertTrue(d.scale(0.01f))
        assertEquals("nothing falls out of the selection by being small", 5, d.selected().size)
        assertTrue(d.scale(100f))
        for ((p, l) in before) for (r in l) same(r, d.planes.getValue(p).single { it.id == r.id }, 0.05f, "x0.01 then x100")
    }

    @Test fun shrunkInStepsRecolouredWhileSmallAndGrownAgain() {
        val d = Drawing(page())
        d.select("a", "b")
        repeat(3) { assertTrue(d.scale(0.2f)) }
        assertTrue(d.tool.recolour(0xFF00AA00.toInt())); d.settle()
        // Let go and picked up again while small, as a person does who looked away.
        d.tool.end(); d.select("a", "b")
        assertTrue(d.scale(125f))
        for (id in listOf("a", "b")) {
            assertEquals("width of $id", 1f, d.line(id).widthScale, 0.01f)
            assertEquals(0xFF00AA00.toInt(), d.line(id).colorArgb)
        }
    }

    @Test fun grownPastTheWidestAndBackTheLinesAreAsTheyWere() {
        val d = Drawing(page())
        val before = d.planes
        d.select("a", "b")
        assertTrue(d.scale(50f)); assertTrue(d.scale(0.02f))
        for (id in listOf("a", "b")) same(before.getValue(planeP).single { it.id == id }, d.line(id), 0.05f, "x50 then x0.02")
    }

    @Test fun smoothedLinesComeBackByDraggingBackAndByUndo() {
        val page = page().mapValues { (_, l) -> l.map { r -> r.copy(samples = r.samples.mapIndexed { i, s -> s.copy(y = s.y + if (i % 2 == 0) 2f else -2f) }) } }
        val d = Drawing(page)
        d.select("a", "b")
        assertTrue(d.tool.smooth(0.3f, false)); assertTrue(d.tool.smooth(1f, false)); assertTrue(d.tool.smooth(1f, true)); d.settle()
        val y = d.line("a").samples
        for (s in y) assertEquals(y[0].y + (y.last().y - y[0].y) * (s.x - y[0].x) / (y.last().x - y[0].x), s.y, 0.02f)
        assertEquals("one step", 1, d.undo.size)
        assertEquals("the slider opens where it was left", 1f, d.tool.smoothing, 0f)
        assertTrue(d.tool.smooth(0.1f, true)); d.settle()
        assertTrue("less than before is less, not more", d.line("a").samples.zipWithNext().any { (p, q) -> abs(p.y - q.y) > 0.21f })
        assertTrue(d.tool.smooth(0f, true)); d.settle()
        assertEquals("all the way back is as drawn", page, d.planes)
        d.undo(); d.undo(); d.undo()
        assertEquals(page, d.planes)
        assertEquals("another line begins at nothing", 0f, d.tool.smoothing, 0f)
    }

    @Test fun linesMoveToAnotherLayerInOrderAndUndoBringsThemHome() {
        val d = Drawing(mapOf(planeP to listOf(lineRecord("a", 1, y = 40f), lineRecord("b", 2, y = 80f), lineRecord("c", 3, y = 120f)),
            other to listOf(lineRecord("b", 1, y = 200f))))
        val before = d.planes
        assertTrue("no other layer can take them", d.tool.let { d.select("a"); it.layersForSelection().isEmpty() })
        d.rig.canvas.layersForLines = listOf("other", "L")
        d.tool.selectAddresses(listOf("a", "b").map { planeP.address(it) })
        assertEquals(listOf("other" to "Layer other"), d.tool.layersForSelection())
        assertTrue(d.tool.moveToLayer("other")); d.settle()
        assertEquals(listOf("c"), d.planes.getValue(planeP).map { it.id })
        val there = d.planes.getValue(other)
        assertEquals("on top, in the order they had", listOf(200f, 40f, 80f), there.map { it.samples[0].y })
        assertEquals("every name is its own", 3, there.map { it.id }.toSet().size)
        assertEquals("still in the hand", there.drop(1).map { other.address(it.id) }.toSet(), d.selected())
        assertEquals("one step", 1, d.undo.size)
        d.undo()
        assertEquals(before, d.planes)
        assertEquals("and in the hand at home", setOf("a", "b").map { planeP.address(it) }.toSet(), d.selected())
    }

    @Test fun joinedLinesAreOneLineOneUndoAndStaySelected() {
        val d = Drawing(page())
        val before = d.planes
        d.select("b", "c")
        assertTrue(d.tool.joinSelection()); d.settle()
        assertEquals(listOf("a", "b", "d"), d.planes.getValue(planeP).map { it.id })
        assertEquals("the joined line is in the hand", setOf("b"), d.names())
        assertEquals(before.getValue(planeP).filter { it.id in setOf("b", "c") }.sumOf { it.samples.size }, d.line("b").samples.size)
        assertEquals("one step", 1, d.undo.size)
        d.undo()
        assertEquals(before, d.planes)
        d.select("a", "o")
        assertFalse("not across layers", d.tool.joinSelection())
        d.tool.end(); d.select("a")
        assertFalse("not one alone", d.tool.joinSelection())
        assertEquals(before, d.planes)
    }

    /** A weight chosen while the lines are small is a choice of its own: growing them scales from it. */
    @Test fun aWeightChosenWhileSmallIsKept() {
        val d = Drawing(page())
        d.select("a")
        assertTrue(d.scale(0.01f))
        assertTrue(d.tool.reweight(2f, true)); d.settle()
        assertEquals(0.1f, d.line("a").widthScale, 1e-6f)
        assertTrue(d.scale(10f))
        assertEquals(1f, d.line("a").widthScale, 0.001f)
    }

    @Test fun turnedAndFlippedManyTimesTheLinesAreAsTheyWere() {
        val d = Drawing(page())
        val before = d.planes
        d.select("a", "b", "c", "d")
        repeat(90) { assertTrue(d.turn(28.0)) }   // seven times round
        repeat(40) { assertTrue(d.tool.flip(it % 2 == 0)); d.settle() }
        for (r in before.getValue(planeP)) same(r, d.line(r.id), 0.05f, "turned and flipped")
        assertEquals(130, d.undo.size)
        while (d.undo.isNotEmpty()) d.undo()
        assertEquals("undone all the way", before, d.planes)
    }

    /** The tip of a flat nib turns with its line: twice by 30 degrees is 60, not the first turn counted again (12-24). */
    @Test fun aLineTurnedTwiceHasItsTipTurnedTwiceAndNoMore() {
        val d = Drawing(page())
        d.select("a")
        assertTrue(d.turn(30.0)); assertTrue(d.turn(30.0))
        assertEquals(60.0, Math.toDegrees(d.line("a").laneFrame!!.rotation), 0.01)
        assertTrue(d.turn(-60.0))
        assertEquals("and back is as it was", 0.0, d.line("a").laneFrame?.rotation ?: 0.0, 1e-4)
        assertTrue(d.tool.flip(true)); d.settle(); assertTrue(d.tool.flip(true)); d.settle()
        assertFalse("flipped and flipped back", d.line("a").laneFrame?.flipAcross ?: false)
    }

    @Test fun tenLayersSomeHiddenOrLockedInOneSelection() {
        val layers = List(10) { LinePlane("layer$it", null) }
        val d = Drawing(layers.withIndex().associate { (n, p) -> p to List(3) { lineRecord("l$n-$it", it + 1L, x0 = 20f + n * 30f, y = 20f + it * 40f) } })
        val before = d.planes
        val unseen = setOf(layers[2], layers[5], layers[7])   // two hidden, one locked: the canvas offers none of them
        d.rig.canvas.active = listOf(layers[0]); d.rig.canvas.visible = layers - unseen
        assertTrue(d.tool.selectAddresses(d.all()))
        assertEquals(21, d.selected().size)
        d.group("all")
        assertTrue(d.scale(0.001f)); assertTrue(d.scale(1000f))
        for (p in layers - unseen) for (r in before.getValue(p)) same(r, d.planes.getValue(p).single { it.id == r.id }, 0.05f, "x0.001 then x1000")
        assertTrue(d.tool.recolour(0xFF00AA00.toInt())); d.settle()
        d.duplicate()
        assertEquals("the copies, each on its own layer", (layers - unseen).map { it.layerId }.toSet(), d.selected().map { it.layerId }.toSet())
        assertEquals(21, d.selected().size)
        // One more layer is hidden with the copies in the hand: its three let go, and Delete leaves them.
        d.rig.canvas.visible = layers - unseen - layers[3]
        SelectionSync.afterLinesChanged(d.tool, d.rig.host)
        assertEquals(18, d.selected().size)
        assertTrue(d.tool.deleteSelection()); d.settle()
        assertEquals("the hidden copies are still there", 6, d.planes.getValue(layers[3]).size)
        for (p in unseen) assertEquals("nothing touched ${p.layerId}", before.getValue(p), d.planes.getValue(p))
        assertEquals("group, two sizes, colour, duplicate, delete: one step each", 6, d.undo.size)
        while (d.undo.isNotEmpty()) d.undo()
        assertEquals(before, d.planes)
    }

    @Test fun aLineOfThousandsOfPointsCutInAHundredPlacesIsOneStepAndComesBackWhole() {
        val long = lineRecord("long", 1).let { r -> r.copy(samples = List(6000) { i ->
            r.samples[0].copy(x = 20f + i * 0.5f, y = 100f + 30f * sin(i / 20f), timeMs = 1000.0 + i) }) }
        val d = Drawing(mapOf(planeP to listOf(long, lineRecord("over", 2, y = 100f))))
        val before = d.planes
        val eraser = cc.joycreator.joybrush.androidkit.select.StrokeEraserTool(host = { d.rig.host }, inHand = { true }, radiusDoc = { 3f },
            next = { null }, fingersErase = { true }, say = { d.rig.ui.notes += it }, mode = { cc.joycreator.joybrush.core.vector.InkEraseMode.PARTIAL })
        fun ev(a: Int, x: Float) = MotionEvent.obtain(0L, 0L, a, x, 100f, 0)
        eraser.down(ev(MotionEvent.ACTION_DOWN, 60f), 0, ViewTransform())
        for (x in 80..3000 step 40) eraser.event(ev(MotionEvent.ACTION_MOVE, x.toFloat()), ViewTransform())
        eraser.event(ev(MotionEvent.ACTION_UP, 3000f), ViewTransform())
        d.settle()
        assertEquals("one press, one step", 1, d.undo.size)
        val pieces = d.planes.getValue(planeP).filter { it.id != "over" }
        assertTrue("${pieces.size} pieces", pieces.size in 90..100)
        assertEquals("every piece is a line of its own", pieces.size, pieces.map { it.id }.toSet().size)
        assertEquals("the line above them stays above them", "over", d.planes.getValue(planeP).maxByOrNull { it.seq }!!.id)
        // All the pieces taken together: kept as one, made tiny and back, moved.
        assertTrue(d.tool.selectAddresses(pieces.map { planeP.address(it.id) }))
        d.group("one again")
        assertTrue(d.scale(0.01f)); assertTrue(d.scale(100f)); assertTrue(d.box { x, y -> x + 12f to y })
        for (r in pieces) same(r.copy(samples = r.samples.map { it.copy(x = it.x + 12f) }), d.line(r.id), 0.1f, "pieces")
        while (d.undo.isNotEmpty()) d.undo()
        assertEquals("whole again", before, d.planes)
    }

    @Test fun aGroupInsideAGroupComesBackWhenTheOuterOneIsUndone() {
        val d = Drawing(page())
        d.select("a", "b"); d.group("first")
        d.select("a", "b", "c"); d.group("second")
        d.pick(20f, 40f)
        assertEquals("the outer group comes together", setOf("a", "b", "c"), d.names())
        d.saveAndReopen()
        d.pick(20f, 40f)
        assertEquals("and does after the drawing was opened again", setOf("a", "b", "c"), d.names())
        d.group(null)
        d.pick(20f, 80f)
        assertEquals("Ungroup takes the outer group apart and leaves the one inside it", setOf("a", "b"), d.names())
        d.pick(20f, 120f)
        assertEquals(setOf("c"), d.names())
        d.select("a", "b"); d.group(null)
        assertTrue(d.planes.getValue(planeP).all { it.groupId == null })
    }

    @Test fun aCopyOfNestedGroupsSharesNoGroupWithTheOriginalAtAnyDepth() {
        val d = Drawing(page())
        d.select("a", "b"); d.group("first")
        d.select("a", "b", "c"); d.group("second")
        d.duplicate()
        val copies = d.names()
        assertEquals("all of the copy is selected", 3, copies.size)
        assertTrue(copies.none { it in setOf("a", "b", "c") })
        d.group(null)
        d.select("a", "b", "c"); d.group(null)
        d.tool.end()
        d.select("a"); d.tool.selectAllLines()
        d.pick(20f, 40f)
        assertEquals("the original's inner pair, without the copy's", setOf("a", "b"), d.names())
    }

    @Test fun aCopyOfAPairAndASingleLineIsSelectedWhole() {
        val d = Drawing(page())
        d.select("a", "b"); d.group("pair")
        d.select("a", "b", "c")
        d.duplicate()
        assertEquals("every copied line is in the hand", 3, d.selected().size)
        val before = d.planes
        assertTrue(d.box { x, y -> x + 50f to y })
        assertEquals("and moves together", 3, d.planes.getValue(planeP).count { it !in before.getValue(planeP) })
    }

    @Test fun aGroupMadeAcrossLayersMovesTogether() {
        val d = Drawing(page())
        d.select("a", "o"); d.group("both")
        d.pick(20f, 40f)
        assertEquals("a tap on one takes the other, on its own layer", setOf("a", "o"), d.names())
        d.tool.end()
        d.tool.state.loop(listOf(Pt(0.0, 30.0), Pt(80.0, 30.0), Pt(80.0, 50.0), Pt(0.0, 50.0)),
            d.rig.host.activeLines().map { SelectionLine(it.address, it.geometry) },
            d.rig.host.visibleLines().map { SelectionLine(it.address, it.geometry) }, SelectionState.Reading(), false)
        assertEquals("and so does a loop round it", setOf("a", "o"), d.names())
        // Its layer is hidden or locked: that half stays where it is and the rest still works.
        d.tool.end(); d.rig.canvas.visible = listOf(planeP); d.tap(20f, 40f)
        assertEquals(setOf("a"), d.names())
    }

    @Test fun undoWhileABendDotIsHeldCannotBringTheOldLinesBack() {
        val d = Drawing(page())
        val before = d.planes
        d.select("a", "b")
        d.box { x, y -> x + 60f to y }
        assertTrue(d.tool.beginBend()); assertTrue(d.tool.bendTo(4, .6, .8))
        d.undo()
        assertEquals(before, d.planes)
        assertFalse("the drag ended with the lines it began on", d.tool.commitBend())
        d.settle()
        assertEquals("lifting the finger writes nothing over the undo", before, d.planes)
    }

    @Test fun hundredsOfLinesOnTwoLayersThroughEverythingAndUndoneExactly() {
        val many = mapOf(
            planeP to List(220) { lineRecord("p$it", it + 1L, x0 = 10f + it % 10 * 50f, y = 10f + it / 10 * 12f) },
            other to List(180) { lineRecord("q$it", it + 1L, x0 = 30f + it % 10 * 50f, y = 14f + it / 10 * 12f) },
        )
        val d = Drawing(many)
        assertTrue(d.tool.selectAddresses(d.all()))
        assertEquals(400, d.selected().size)
        assertTrue(d.scale(0.01f)); assertTrue(d.turn(40.0)); assertTrue(d.tool.flip(true)); d.settle()
        d.group("g")
        assertTrue(d.scale(60f)); assertTrue(d.tool.reweight(2f, true)); d.settle()
        d.duplicate()
        assertEquals("the copies are in the hand", 400, d.selected().size)
        assertTrue(d.tool.deleteSelection()); d.settle()
        val last = d.planes
        assertEquals("each was one step", 8, d.undo.size)
        while (d.undo.isNotEmpty()) d.undo()
        assertEquals("undone exactly", many, d.planes)
        while (d.redo.isNotEmpty()) d.redo()
        assertEquals("and redone exactly", last, d.planes)
        d.saveAndReopen()
        assertEquals("the file holds the same drawing", last, d.planes)
        assertTrue(d.tool.selectAddresses(d.all()))
    }

    @Test fun aTapOnAHiddenOrLockedLayerSaysWhyAndPicksNothingUnseen() {
        val d = Drawing(page())
        d.rig.canvas.visible = listOf(other)   // the layer in the hand is hidden: its lines are there and cannot be seen
        d.rig.canvas.linesRefusal = "hidden"
        d.pick(20f, 40f)
        assertNull("a line nobody sees is not picked", d.tool.selection)
        assertEquals(listOf("hidden"), d.rig.ui.notes)
        assertFalse(d.tool.selectAllLines())
        assertEquals(listOf("hidden", "hidden"), d.rig.ui.notes)
        // Lines of another layer in the hand: a tap beside them lets go, without a word about the hidden one.
        d.select("o"); d.tap(400f, 400f)
        assertNull(d.tool.selection)
        assertEquals(2, d.rig.ui.notes.size)
    }

    @Test fun aLayerLockedWhileItsLinesAreInTheHandLetsThemGoAndTheRestStillMoves() {
        val d = Drawing(page())
        val before = d.planes
        d.select("a", "o")
        d.rig.canvas.visible = listOf(planeP)
        SelectionSync.afterLinesChanged(d.tool, d.rig.host)
        assertEquals(setOf("a"), d.names())
        assertTrue(d.box { x, y -> x + 10f to y })
        assertEquals("the locked layer's line did not move", before.getValue(other), d.planes.getValue(other))
        assertNotEquals(before.getValue(planeP), d.planes.getValue(planeP))
    }

    @Test fun bendingHundredsOfLinesZoomedFarInDoesNotDrownInPoints() {
        val long = List(300) { i -> lineRecord("l$i", i + 1L).let { r -> r.copy(samples = List(100) { k -> r.samples[0].copy(x = k * 10f, y = i * 4f, timeMs = 1000.0 + k) }) } }
        val d = Drawing(mapOf(planeP to long))
        d.rig.canvas.supportsLineLift = true
        d.tool.selectAddresses(d.all())
        d.tool.updateView(ViewTransform().apply { zoom = 32f })
        assertTrue(d.tool.beginBend()); assertTrue(d.tool.bendTo(4, .5, .6))
        val points = d.rig.canvas.previews.last().sumOf { it.record.samples.size }
        assertTrue("$points points for one frame of a bend", points <= 400_000)
        d.tool.cancelBend()
        // One line at the same zoom is still made as smooth as before.
        d.tool.selectAddresses(listOf(planeP.address("l0")))
        assertTrue(d.tool.beginBend()); assertTrue(d.tool.bendTo(4, .5, .6))
        assertTrue(d.rig.canvas.previews.last().single().record.samples.size > 6_000)
        d.tool.cancelBend()
    }

    @Test fun aCopiedLineKeepsItsWashInItsPlace() {
        val d = Drawing(page())
        d.select("a"); d.box { x, y -> x + 7f to y + 3f }
        d.duplicate()
        val a = d.line("a"); val copy = d.line(d.names().single())
        val at = { r: StrokeRecord -> r.washFrame!!.localOf(Pt(r.samples[5].x.toDouble(), r.samples[5].y.toDouble())) }
        assertEquals("the copy's paper texture sits in the copy as it does in the line", at(a).x, at(copy).x, 0.01)
        assertEquals(at(a).y, at(copy).y, 0.01)
    }

    @Test fun savedAndOpenedHalfWayTheRestOfTheWorkGoesOn() {
        val d = Drawing(page())
        val before = d.planes
        d.select("a", "b", "o"); d.scale(0.5f); d.turn(90.0)
        d.saveAndReopen()
        assertNull(d.tool.selection)
        d.select("a", "b", "o"); assertEquals(3, d.selected().size)
        d.turn(-90.0); d.scale(2f)
        for ((p, l) in before) for (r in l) if (r.id in setOf("a", "b", "o")) {
            val now = d.planes.getValue(p).single { it.id == r.id }
            assertEquals(r.widthScale, now.widthScale, 0.001f)
            assertEquals("length of ${r.id}", r.samples.last().x - r.samples[0].x, now.samples.last().x - now.samples[0].x, 0.05f)
        }
    }
}

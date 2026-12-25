package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LineEditResult
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionFrame
import cc.joycreator.joybrush.core.doc.RegionPaintPlan
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FRM-out: a line dragged over a frame's edge is seen where it was let go, and stays the line in the hand. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LineOutOfFrameTest {
    private val page = LinePlane("L", "page")
    private val frame = LinePlane("L", "frame")

    /** A page with one animation board, 0..100 each way. The canvas makes each edit, and Undo takes the whole of it back. */
    private inner class Drawing(var now: Map<LinePlane, List<StrokeRecord>>) {
        val rig = Rig(now).also {
            it.canvas.active = listOf(page, frame); it.canvas.visible = listOf(page, frame)
            it.canvas.plans = mapOf("L" to RegionPaintPlan("page", listOf(RegionFrame("board", RectPx(0, 0, 100, 100), "f1", "frame"))))
        }
        val tool = SelectTool(rig.host, 1f) { true }
        val undo = ArrayList<Map<LinePlane, List<StrokeRecord>>>()

        fun settle() {
            val (edit, done) = rig.canvas.submitted.last()
            undo += now
            now = listOf(page, frame).associateWith { p -> made(edit, p, now[p].orEmpty()) }
            rig.publish(now)
            done(LineEditResult(true))
            SelectionSync.afterLinesChanged(tool, rig.host)
        }

        private fun made(edit: LineEdit, p: LinePlane, list: List<StrokeRecord>): List<StrokeRecord> {
            val adds = when (edit) { is LineEdit.Replace -> edit.arrived; is LineEdit.Add -> edit.records; else -> error("not used here") }
            val after = (edit as? LineEdit.Replace)?.after.orEmpty().associate { it.address to it.record }
            val left = (edit as? LineEdit.Replace)?.left.orEmpty()
            var top = list.maxOfOrNull { it.seq } ?: 0L
            return list.filter { p.address(it.id) !in left }.map { r -> after[p.address(r.id)]?.copy(seq = r.seq) ?: r } +
                adds.filter { it.address.celId == p.celId }.map { it.record.copy(seq = ++top) }
        }

        fun undo() { now = undo.removeAt(undo.lastIndex); rig.publish(now); SelectionSync.afterLinesChanged(tool, rig.host) }

        fun drag(dx: Float) {
            tool.beginBox()
            val q = tool.boxDoc!!.copyOf()
            for (i in 0 until 4) q[i * 2] += dx
            assertTrue(tool.boxTo(q))
            assertTrue(tool.commitBox())
        }

        fun chosen() = (tool.selection as SelectionState.Lines).ids
        fun ids(p: LinePlane) = now[p].orEmpty().map { it.id }
    }

    private fun one() = Drawing(mapOf(frame to listOf(lineRecord("a", 1, y = 50f)))).also { it.tool.selectAddresses(listOf(frame.address("a"))) }

    @Test fun draggedRightOutItIsOnThePage() {
        val d = one()
        d.drag(150f)
        assertEquals("seen at once", listOf(page.address("a")), d.rig.host.visibleLines().map { it.address })
        d.settle()
        assertEquals("one step", 1, d.rig.canvas.submitted.size)
        assertEquals(emptyList<String>(), d.ids(frame))
        assertEquals(listOf("a"), d.ids(page))
        assertEquals(setOf(page.address("a")), d.chosen())
        assertEquals(160f, d.now.getValue(page).single().samples.first().x, 0.01f)
    }

    @Test fun oneUndoPutsItBackAndItIsStillChosen() {
        val d = one()
        val before = d.now[frame]
        d.drag(150f); d.settle(); d.undo()
        assertEquals(before, d.now[frame])
        assertEquals(emptyList<String>(), d.ids(page))
        assertEquals(setOf(frame.address("a")), d.chosen())
    }

    @Test fun draggedBackItIsInTheFrameAgain() {
        val d = one()
        d.drag(150f); d.settle(); d.drag(-150f); d.settle()
        assertEquals(listOf("a"), d.ids(frame))
        assertEquals(emptyList<String>(), d.ids(page))
        assertEquals(10f, d.now.getValue(frame).single().samples.first().x, 0.01f)
        assertEquals(setOf(frame.address("a")), d.chosen())
    }

    @Test fun acrossTheEdgeItIsKeptOnBothSidesAsOneLine() {
        val d = one()
        d.drag(70f)   // 80 .. 118
        d.settle()
        assertEquals(listOf("a"), d.ids(frame))
        assertEquals(listOf("a"), d.ids(page))
        val group = d.now.getValue(frame).single().groupId
        assertNotNull(group)
        assertEquals(group, d.now.getValue(page).single().groupId)
        assertEquals("both halves are in the hand", setOf(frame.address("a"), page.address("a")), d.chosen())
        d.drag(100f); d.settle()
        assertEquals("one line again, not two on top of each other", listOf("a"), d.ids(page))
        assertEquals(emptyList<String>(), d.ids(frame))
        assertNull(d.now.getValue(page).single().groupId)
        d.undo()
        assertEquals(setOf(frame.address("a"), page.address("a")), d.chosen())
        d.undo()
        assertEquals(setOf(frame.address("a")), d.chosen())
    }

    @Test fun aPageLineDraggedOverTheBoardIsInItsFrame() {
        val d = Drawing(mapOf(page to listOf(lineRecord("p", 1, x0 = 200f, y = 50f))))
        d.tool.selectAddresses(listOf(page.address("p")))
        d.drag(-180f); d.settle()
        assertEquals(listOf("p"), d.ids(frame))
        assertEquals(emptyList<String>(), d.ids(page))
    }

    @Test fun aNameTakenOnTheOtherSideIsNotOverwritten() {
        val d = Drawing(mapOf(frame to listOf(lineRecord("a", 1, y = 50f)), page to listOf(lineRecord("a", 4, x0 = 300f, y = 50f))))
        d.tool.selectAddresses(listOf(frame.address("a")))
        d.drag(150f); d.settle()
        assertEquals(2, d.ids(page).toSet().size)
        assertEquals(emptyList<String>(), d.ids(frame))
        assertEquals(300f, d.now.getValue(page).first { it.id == "a" }.samples.first().x, 0.01f)
        assertEquals(setOf(page.address(d.ids(page).first { it != "a" })), d.chosen())
    }

    @Test fun aNewColourMovesNothing() {
        val d = Drawing(mapOf(frame to listOf(lineRecord("a", 1, x0 = 80f, y = 50f))))
        val a = d.now.getValue(frame).single()
        assertTrue(d.rig.host.replaceLines(listOf(AddressedStroke(frame.address("a"), a.copy(colorArgb = 0xFF112233.toInt())))))
        val edit = d.rig.canvas.submitted.last().first as LineEdit.Replace
        assertTrue(edit.left.isEmpty() && edit.arrived.isEmpty())
    }

    @Test fun aDuplicateBesideTheEdgeIsSeen() {
        val d = Drawing(mapOf(frame to listOf(lineRecord("a", 1, x0 = 55f, y = 50f))))
        d.tool.selectAddresses(listOf(frame.address("a")))
        assertTrue(d.tool.duplicate { "copy" })
        d.settle()
        assertEquals(listOf("a", "copy"), d.ids(frame))
        assertEquals(listOf("copy"), d.ids(page))
        assertEquals(setOf(frame.address("copy"), page.address("copy")), d.chosen())
    }
}

package cc.joycreator.joybrush.android.select

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.androidkit.select.StrokeEraserTool
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkEraseMode
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lines nobody draws on purpose (a tap, a pen held still, no pressure, a very long scribble) take every change like any other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OddLinesTest {
    private fun of(id: String, points: List<PenSample>) = lineRecord(id, 1).copy(samples = points)
    private fun p(x: Float, y: Float, i: Int, pressure: Float = 1f) = PenSample(x = x, y = y, timeMs = 1000.0 + 8.0 * i, pressure = pressure)

    private val odd = listOf(
        of("one-point", listOf(p(30f, 30f, 0))),
        of("held-still", List(40) { p(30f, 30f, it) }),
        of("no-pressure", List(40) { p(10f + it, 30f, it, 0f) }),
        of("one-point-no-pressure", listOf(p(30f, 30f, 0, 0f))),
        of("there-and-back", List(40) { p(if (it < 20) 10f + it * 2 else 88f - it * 2, 30f, it) }),
        of("five-thousand", List(5000) { p(10f + it % 50, 10f + it / 100f, it) }),
        of("same-moment", List(40) { p(10f + it, 30f, 0) }),
    )

    private fun rig(r: StrokeRecord) = Rig(mapOf(planeP to listOf(r), planeQ to emptyList()))
    private fun fine(r: StrokeRecord) = r.samples.isNotEmpty() && r.widthScale.isFinite() && r.screenPerDoc.isFinite() && r.screenPerDoc > 0f &&
        r.samples.all { it.x.isFinite() && it.y.isFinite() && it.pressure.isFinite() }

    @Test fun oddLinesAreSelectedMovedSizedTurnedColouredCopiedAndDeleted() {
        val problems = ArrayList<String>()
        for (r in odd) {
            val changes: List<Pair<String, (SelectTool) -> Boolean>> = listOf(
                "move" to { t -> t.beginBox(); t.boxTo(t.boxDoc!!.map { it + 20f }.toFloatArray()) && t.commitBox() },
                "size" to { t -> t.beginBox(); t.boxTo(t.boxDoc!!.map { it * 3f }.toFloatArray()) && t.commitBox() },
                "flip" to { t -> t.flip(true) },
                "colour" to { t -> t.recolour(0xFF00AA00.toInt()) },
                "weight" to { t -> t.reweight(2f, true) },
                "bend" to { t -> !t.canBend || (t.beginBend() && t.bendTo(4, .6, .6) && t.commitBend()) },
                "copy" to { t -> var n = 0; t.duplicate { "copy-${n++}" } },
                "delete" to { t -> t.deleteSelection() },
            )
            for ((name, change) in changes) try {
                val rig = rig(r)
                val tool = SelectTool(rig.host, 1f) { true }
                val address = rig.host.activeLines().single().address
                if (!tool.selectAddresses(listOf(address)) || tool.boxDoc == null) { problems += "${r.id}: $name: cannot be selected"; continue }
                if (!change(tool)) problems += "${r.id}: $name refused, said ${rig.ui.notes}"
                else if (rig.canvas.submitted.isEmpty() && name != "bend") problems += "${r.id}: $name wrote nothing"
                if (rig.host.activeLines().any { !fine(it.record) }) problems += "${r.id}: $name spoiled the line"
            } catch (e: Throwable) { problems += "${r.id}: $name threw $e" }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test fun oddLinesAreFoundByALoop() {
        val missed = odd.filter { r ->
            val rig = rig(r)
            val tool = SelectTool(rig.host, 1f) { true }
            !tool.selectAllLines() || (tool.selection as? SelectionState.Lines)?.ids?.size != 1
        }.map { it.id }
        assertEquals(emptyList<String>(), missed)
    }

    /** A line that cannot be worked out used to end the cut in silence: the eraser passed over the page and nothing happened. */
    @Test fun anEraserThatCannotCutSaysSo() {
        val rig = rig(odd.first())
        val broken = object : SelectionHost by rig.host { override fun brushPreset(brushId: String) = throw IllegalStateException("no brush") }
        val tool = StrokeEraserTool(host = { broken }, inHand = { true }, radiusDoc = { 4f }, next = { null }, fingersErase = { true },
            say = { rig.ui.notes += it }, mode = { InkEraseMode.PARTIAL })
        fun ev(a: Int, y: Float) = MotionEvent.obtain(0L, 0L, a, 30f, y, 0)
        val view = ViewTransform()
        tool.down(ev(MotionEvent.ACTION_DOWN, 0f), 0, view)
        for (k in 1..8) tool.event(ev(MotionEvent.ACTION_MOVE, k * 8f), view)
        tool.event(ev(MotionEvent.ACTION_UP, 64f), view)
        assertTrue(rig.canvas.submitted.isEmpty())
        assertEquals(listOf("These lines couldn't be cut, so nothing was erased. The whole-line eraser takes them away."), rig.ui.notes)
    }

    @Test fun oddLinesAreErasedWholeInPartToACrossingAndSliced() {
        val problems = ArrayList<String>()
        for (r in odd) for (mode in InkEraseMode.values()) try {
            val rig = rig(r)
            val tool = StrokeEraserTool(host = { rig.host }, inHand = { true }, radiusDoc = { 4f }, next = { null }, fingersErase = { true },
                say = { rig.ui.notes += it }, mode = { mode })
            fun ev(a: Int, y: Float) = MotionEvent.obtain(0L, 0L, a, 30f, y, 0)
            val view = ViewTransform()
            tool.down(ev(MotionEvent.ACTION_DOWN, 0f), 0, view)
            for (k in 1..8) tool.event(ev(MotionEvent.ACTION_MOVE, k * 8f), view)
            tool.event(ev(MotionEvent.ACTION_UP, 64f), view)
            if (rig.canvas.submitted.isEmpty() && mode != InkEraseMode.SLICE) problems += "${r.id}: $mode took nothing, said ${rig.ui.notes}"
            if (rig.host.activeLines().any { !fine(it.record) }) problems += "${r.id}: $mode spoiled the line"
        } catch (e: Throwable) { problems += "${r.id}: $mode threw $e" }
        assertEquals(emptyList<String>(), problems)
    }
}

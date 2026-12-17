package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.*
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.*
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.select.SelectionLine
import cc.joycreator.joybrush.core.vector.InkLine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SelectBendTest {

    private class Pixels : LiftedPixels {
        var commits = 0
        var commitResult = true
        var releases = 0
        var previewTransform: Homography = Homography.IDENTITY
        var coverageLoop: List<Pt> = emptyList()
        var coverage: SelectionMask? = null
        val fills = mutableListOf<SelectionMask>()
        override fun setTransform(h: Homography) { previewTransform = h }
        override fun commit(): Boolean {
            commits++
            if (commitResult) {
                coverageLoop = coverageLoop.map(previewTransform::apply)
                coverage = SelectionMask.polygon(coverageLoop)
                previewTransform = Homography.IDENTITY
            }
            return commitResult
        }
        override fun clear() = false
        override fun fill(argb: Int): Boolean {
            val current = coverage ?: return false
            fills += current
            return true
        }
        override fun release() { releases++ }
        val previews = mutableListOf<Boolean>()
        var bends = 0
        var bendMap: ((Double, Double) -> Pt?)? = null
        override fun previewBend(map: ((Double, Double) -> Pt?)?) { previews += map != null }
        override fun bend(map: (Double, Double) -> Pt?): Boolean { bends++; bendMap = map; return true }
    }

    private class Lines(private val host: Host) : LiftedLines {
        var commits = 0
        var previews = 0
        var releases = 0
        var commitResult = true
        override fun setTransform(h: Homography) {}
        override fun preview(records: List<AddressedStroke>) { previews++ }
        override fun commit(after: List<AddressedStroke>): Boolean {
            commits++
            return commitResult && host.replaceLines(after)
        }
        override fun release() { releases++ }
    }

    private class Host(
        var records: MutableList<StrokeRecord> = mutableListOf(),
        val pixels: Pixels? = null,
    ) : SelectionHost {
        override var paintClip: SelectionMask? = null
        var pixelLifts = 0
        var lineLift: Lines? = null
        var rejectReplacements = false
        var provideLineLift = true
        val notes = mutableListOf<String>()
        private fun lines() = records.map { r ->
            val xs = r.samples.map { it.x.toDouble() }.toDoubleArray()
            val ys = r.samples.map { it.y.toDouble() }.toDoubleArray()
            SelectionHost.Line(LineAddress("layer", null, r.id), InkLine(r.id, xs, ys, DoubleArray(xs.size) { r.widthScale.toDouble() }), r, false, null)
        }
        override fun activeLines() = lines()
        override fun visibleLines() = lines()
        override fun liftLines(ids: Set<LineAddress>): LiftedLines? {
            if (!provideLineLift) return null
            return Lines(this).also { lineLift = it }
        }
        override fun replaceLines(after: List<AddressedStroke>): Boolean {
            if (after.isEmpty() || rejectReplacements) return false
            val changed = after.any { next -> records.firstOrNull { LineAddress("layer", null, it.id) == next.address } != next.record }
            records = records.map { old -> after.firstOrNull { it.address == LineAddress("layer", null, old.id) }?.record ?: old }.toMutableList()
            return changed
        }
        override fun addLines(records: List<AddressedStroke>): Boolean { this.records.addAll(records.map { it.record }); return records.isNotEmpty() }
        override fun deleteLines(ids: Set<LineAddress>): Boolean { val before = records.size; records.removeAll { LineAddress("layer", null, it.id) in ids }; return before != records.size }
        override fun bakeLines(ids: Set<LineAddress>) = false
        override fun liftPixels(mask: SelectionMask, keepSource: Boolean): LiftedPixels? {
            pixelLifts++
            pixels?.let { lifted ->
                val b = mask.bounds()!!
                lifted.coverageLoop = listOf(
                    Pt(b.x.toDouble(), b.y.toDouble()), Pt((b.x + b.w).toDouble(), b.y.toDouble()),
                    Pt((b.x + b.w).toDouble(), (b.y + b.h).toDouble()), Pt(b.x.toDouble(), (b.y + b.h).toDouble()),
                )
                lifted.coverage = mask
            }
            return pixels
        }
        override fun dimRest(alpha: Float) {}
        override fun adjustColour(hueDeg: Float, saturation: Float, brightness: Float, done: Boolean) {}
        override fun penButtonTap(screenX: Float, screenY: Float) {}
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) { notes += text }
        override fun invalidate() {}
    }

    /** One straight line across y 50 from x 0 to 200, and a selection round it. */
    private fun rig(): Triple<Host, SelectTool, SelectBoxHost> {
        val host = Host(mutableListOf(StrokeRecord("a", "brush", 7L, 0f, 1f, listOf(PenSample(0f, 50f, 0.0), PenSample(200f, 50f, 1.0)))))
        val tool = SelectTool(host, 1f) { true }
        val lines = host.activeLines().map { SelectionLine(it.address, it.geometry) }
        tool.state.loop(listOf(Pt(-10.0, 0.0), Pt(210.0, 0.0), Pt(210.0, 100.0), Pt(-10.0, 100.0)),
            lines, lines, SelectionState.Reading(take = SelectionState.Take.LINES), adding = false)
        tool.reread(SelectionState.Reading(take = SelectionState.Take.LINES))
        val box = SelectBoxHost(tool, { cc.joycreator.joybrush.core.view.ViewTransform() }, { android.graphics.RectF(0f, 0f, 400f, 400f) })
        return Triple(host, tool, box)
    }

    /** The box's unit square -> screen (the view is identity here), as the overlay hands it over. */
    private fun unitToScreen(q: FloatArray): FloatArray {
        val h = Homography.fromQuads(listOf(Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(1.0, 1.0), Pt(0.0, 1.0)),
            (0 until 4).map { Pt(q[it * 2].toDouble(), q[it * 2 + 1].toDouble()) })!!
        return FloatArray(9) { h.m[it].toFloat() }
    }

    private fun inv(h: FloatArray): FloatArray {
        val m = Homography(DoubleArray(9) { h[it].toDouble() }).inverse()!!
        return FloatArray(9) { m.m[it].toFloat() }
    }

    /** G12 (JB-5.20e D10.7 / K7): the ring's Bend slot is live for a line selection; the Studio's net has nine dots. */
    @Test fun theRingOffersBendForLines() {
        val (_, tool, box) = rig()
        assertTrue(box.supportsBend())
        assertEquals(9, box.bendHandleCount())
        assertEquals(3, box.bendGridSide())
        assertTrue(tool.canBend)
    }

    /** One dot drag = the middle of the line bends down to where the dot went, as ONE step; the ends stay. */
    @Test fun dragTheMiddleDotAndTheLineBendsInOneStep() {
        val (host, tool, box) = rig()
        val lift = host.lineLift!!
        val h = unitToScreen(tool.boxDoc!!)
        val mid = FloatArray(2)
        assertTrue(box.bendHandlePosition(4, h, mid))
        box.beginBendGesture()
        assertTrue(box.bendDragTo(4, inv(h), mid[0], mid[1] + 30f))
        assertTrue("the lines follow live", lift.previews > 0)
        assertEquals("nothing written while the dot moves", 0, lift.commits)
        box.commitBendGesture("Bend")
        assertEquals("one undo step", 1, lift.commits)
        val r = host.records.single()
        assertTrue("densified so it can curve: ${r.samples.size}", r.samples.size > 10)
        val near = r.samples.minByOrNull { kotlin.math.abs(it.x - mid[0]) }!!
        assertEquals(mid[1] + 30f, near.y, 1.5f)
        assertEquals(0f, r.samples.first().x, 0.01f); assertEquals(50f, r.samples.first().y, 1f)
        assertEquals(200f, r.samples.last().x, 0.01f); assertEquals(50f, r.samples.last().y, 1f)
        assertFalse(tool.bending)
    }

    /** A dot drag taken away (a cancelled touch, or the box taking a new gesture) writes nothing. */
    @Test fun aCancelledBendWritesNothing() {
        val (host, tool, box) = rig()
        val before = host.records.single()
        val h = unitToScreen(tool.boxDoc!!)
        box.beginBendGesture()
        assertTrue(box.bendDragTo(4, inv(h), 100f, 90f))
        box.cancelGesture()
        assertEquals(0, host.lineLift!!.commits)
        assertEquals(before, host.records.single())
        assertFalse(tool.bending)
    }

    /** EVD-g: a paint selection bends too: the dots preview live, the release is ONE bend, the loop and clip follow. */
    @Test fun paintBendsThroughTheSameNet() {
        val pixels = Pixels()
        val host = Host(mutableListOf(), pixels)
        val tool = SelectTool(host, 1f) { true }
        tool.state.loop(listOf(Pt(0.0, 0.0), Pt(200.0, 0.0), Pt(200.0, 200.0), Pt(0.0, 200.0)),
            emptyList(), emptyList(), SelectionState.Reading(), adding = false)
        tool.reread(SelectionState.Reading(take = SelectionState.Take.PIXELS))
        val box = SelectBoxHost(tool, { cc.joycreator.joybrush.core.view.ViewTransform() }, { android.graphics.RectF(0f, 0f, 400f, 400f) })
        assertTrue(tool.canBend)
        assertTrue(box.supportsBend())
        assertEquals(9, box.bendHandleCount())
        val h = unitToScreen(tool.boxDoc!!)
        val mid = FloatArray(2)
        assertTrue(box.bendHandlePosition(5, h, mid))   // the right side's middle dot
        box.beginBendGesture()
        assertTrue(box.bendDragTo(5, inv(h), mid[0] + 40f, mid[1]))
        assertTrue("the paint previews live", pixels.previews.lastOrNull() == true)
        assertEquals("nothing written while the dot moves", 0, pixels.bends)
        box.commitBendGesture("Bend")
        assertEquals("one undo step", 1, pixels.bends)
        assertEquals("the preview is cleared", false, pixels.previews.last())
        val moved = pixels.bendMap!!(mid[0].toDouble(), mid[1].toDouble())!!
        assertEquals(mid[0] + 40.0, moved.x, 1.0)
        val loop = (tool.selection as SelectionState.Pixels).loop
        assertTrue("the loop bent with the paint: ${loop.maxOf { it.x }}", loop.maxOf { it.x } > 230.0)
        assertTrue("the clip follows it", host.paintClip!!.coverage(230, 100) > 0)
        assertFalse(tool.bending)
    }

    /** EVD-c: Select all paint makes one paint selection round the layer's paint; it lifts and can move, bend and recolour. */
    @Test fun selectAllPaintLiftsTheWholeLayer() {
        val pixels = Pixels()
        val host = Host(mutableListOf(), pixels)
        val tool = SelectTool(host, 1f) { true }
        assertTrue(tool.selectAllPaint(0.0, 0.0, 512.0, 256.0))
        assertEquals(1, host.pixelLifts)
        val loop = (tool.selection as SelectionState.Pixels).loop
        assertEquals(512.0, loop.maxOf { it.x }, 0.0)
        assertTrue(tool.canTransform)
        assertTrue(tool.canBend)
        assertFalse("an empty rectangle selects nothing", tool.selectAllPaint(10.0, 10.0, 10.0, 40.0))
    }
}

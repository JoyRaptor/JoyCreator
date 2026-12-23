package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A page of lines: hundreds selected at once are moved, coloured and copied without the screen standing still. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ManyLinesTest {
    private val n = 1200
    private fun page() = Rig(mapOf(planeP to List(n) { i -> lineRecord("line-$i", i + 1L, y = i.toFloat()).let { r ->
        r.copy(samples = r.samples.take(4)) } }, planeQ to emptyList()))

    private fun seconds(run: () -> Unit): Double { val t = System.nanoTime(); run(); return (System.nanoTime() - t) / 1e9 }

    /** The engine has not answered the first move yet when the second is made: the second reads its lines through it. */
    @Test fun aSecondMoveOfAPageOfLinesDoesNotFreezeTheScreen() {
        val rig = page()
        fun all(dx: Float) = rig.host.activeLines().map { AddressedStroke(it.address, shifted(it.record, dx)) }
        assertTrue(rig.host.replaceLines(all(5f)))
        val second = all(5f)
        val took = seconds { assertTrue(rig.host.replaceLines(second)) }
        assertEquals(2, rig.canvas.submitted.size)
        assertEquals("the second move starts where the first left them", 20f, (rig.canvas.submitted[1].first as LineEdit.Replace).after[0].record.samples[0].x, 0f)
        assertTrue("$n lines moved again took $took s on this computer", took < 1.0)
    }

    /** A colour, a lock or a group moves no line: working all of them out again stood the screen still for seconds on a phone. */
    @Test fun recolouringAPageOfLinesDoesNotWorkOutTheirShapesAgain() {
        val rig = page()
        val tool = cc.joycreator.joybrush.androidkit.select.SelectTool(rig.host, 1f) { true }
        assertTrue(tool.selectAllLines())
        val before = rig.host.activeLines().map { it.geometry }
        assertTrue(tool.recolour(0xFF00AA55.toInt())); assertTrue(tool.lockSelection(true)); assertTrue(tool.lockSelection(false)); assertTrue(tool.groupSelection("g"))
        val after = rig.host.activeLines()
        assertTrue(after.all { it.record.colorArgb == 0xFF00AA55.toInt() && it.groupId == "g" })
        assertEquals("shapes worked out again", 0, after.indices.count { after[it].geometry !== before[it] })
        assertTrue(rig.host.replaceLines(after.take(1).map { AddressedStroke(it.address, shifted(it.record, 5f)) }))
        assertFalse("a moved line has a new shape", rig.host.activeLines()[0].geometry === before[0])
    }

    @Test fun aPageOfLinesIsCopiedTwiceWithoutFreezingTheScreen() {
        val rig = page()
        fun copies(k: Int) = rig.canvas.snapshot.lines(planeP).map { r -> r.copy(id = "copy-$k-" + r.id).let { AddressedStroke(planeP.address(it.id), it) } }
        assertTrue(rig.host.addLines(copies(1)))
        val took = seconds { assertTrue(rig.host.addLines(copies(2))) }
        assertEquals(3 * n, rig.host.activeLines().size)
        assertTrue("$n copies took $took s on this computer", took < 1.0)
    }

    /** A lift that could not be taken again (a finger was painting just then) must not leave the selection dead. */
    @Test fun aSelectionStillChangesAfterItsPreviewCouldNotBeLiftedAgain() {
        val rig = Rig()
        rig.canvas.supportsLineLift = true
        val a = rig.host.activeLines().first()
        val lift = rig.host.liftLines(setOf(a.address))!!
        rig.canvas.supportsLineLift = false
        assertTrue(lift.commit(listOf(AddressedStroke(a.address, shifted(a.record, 5f)))))
        assertTrue("the next change was thrown away without a word",
            lift.commit(listOf(AddressedStroke(a.address, shifted(a.record, 9f)))))
        assertEquals(2, rig.canvas.submitted.size)
        lift.release()
        assertFalse("a released lift writes nothing", lift.commit(listOf(AddressedStroke(a.address, a.record))))
    }
}

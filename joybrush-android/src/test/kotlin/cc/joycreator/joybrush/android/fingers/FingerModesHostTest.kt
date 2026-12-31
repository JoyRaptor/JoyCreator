package cc.joycreator.joybrush.android.fingers

import android.content.Context
import android.content.SharedPreferences
import cc.joycreator.joybrush.androidkit.CanvasGestures.Phase
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerModes
import cc.joycreator.joybrush.core.input.FingerMove
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** JB-FINGERS: the modes of the open drawing screen: kept, one step back, the drag jobs, and the copy in the person's folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FingerModesHostTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Screen : FingerModesHost.Screen {
        var applied: FingerModes? = null
        val said = mutableListOf<String>()
        var action: (() -> Unit)? = null
        var undos = 5; var redos = 0
        var size: Float? = 10f; var hard: Float? = 0.5f; var opacity: Float? = 0.5f
        val kept = mutableListOf<String>()
        var hint: String? = null
        override val density = 2f
        override fun apply(modes: FingerModes) { applied = modes }
        override fun say(words: String, action: String?, onAction: (() -> Unit)?) { said += words; this.action = onAction }
        override fun undo() { undos--; redos++ }
        override fun redo() { undos++; redos-- }
        override fun canUndo() = undos > 0
        override fun canRedo() = redos > 0
        override fun lastColour() { said += "colour" }
        override fun lastTool() { said += "tool" }
        override fun size() = size
        override fun sizeTo(px: Float, done: Boolean) { size = px; if (done) kept += "size" }
        override fun hardness() = hard
        override fun hardnessTo(v: Float, done: Boolean) { hard = v; if (done) kept += "hardness" }
        override fun layerOpacity() = opacity
        override fun layerOpacityTo(v: Float, done: Boolean) { opacity = v; if (done) kept += "opacity" }
        override fun hint(words: String?) { hint = words }
    }

    private val screen = Screen()
    private lateinit var prefs: SharedPreferences
    @Before fun fresh() { prefs = prefs("a") }
    private fun prefs(n: String) = RuntimeEnvironment.getApplication().getSharedPreferences("fingers-$n", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
    private fun host(p: SharedPreferences = prefs, s: Screen = screen, file: FingerModesFile? = null, selected: Boolean? = null) =
        FingerModesHost(p, s, file, selectedBefore = selected).also { it.start() }

    @Test fun drawIsOnAtTheStartAndAChangeStaysInItsMode() {
        val h = host()
        assertEquals("Draw", h.modes.current.name)
        h.change { it.with(FingerMove.ONE_DRAG, FingerJob.NUDGE) }
        h.switchTo(FingerModes.PRESENT)
        assertFalse(screen.applied!!.settings.turn)
        val again = host()
        assertEquals("the mode is remembered", FingerModes.PRESENT, again.modes.currentId)
        again.switchTo(FingerModes.DRAW)
        assertEquals("so is its change", FingerJob.NUDGE, again.settings.job(FingerMove.ONE_DRAG))
    }

    @Test fun oneUndoPutsAModeBack() {
        val h = host()
        h.switchTo(FingerModes.KIDS)
        assertTrue(h.inKids)
        assertEquals("Kids is on.", screen.said.last())
        screen.action!!()
        assertEquals(FingerModes.DRAW, h.modes.currentId)
        assertFalse("one press, one step", h.undoChange())
    }

    @Test fun anOldCardNeverUndoesANewerChoice() {
        val h = host()
        assertEquals("nothing to undo", 0L, h.changeId)
        val a = h.hear("lock turning")!!
        assertTrue(a.changed); assertEquals(h.changeId, a.undoId)
        val b = h.hear("lock turning")!!
        assertFalse("so already", b.changed); assertEquals(0L, b.undoId)
        h.change { it.with(FingerMove.FOUR_TAP, FingerJob.UNDO) }   // by hand
        assertFalse(h.undoChange(a.undoId))
        assertFalse("still locked", h.settings.turn)
        val c = h.hear("lock zooming")!!
        assertTrue(h.undoChange(c.undoId)); assertTrue(h.settings.zoom)
        assertFalse("once", h.undoChange(c.undoId))
        assertEquals(FingerJob.UNDO, h.settings.job(FingerMove.FOUR_TAP))
        assertFalse(h.undoChange(0L))
    }

    @Test fun whatItWouldDoIsNotDone() {
        val h = host()
        val was = h.modes
        assertEquals("Turning is locked.", h.hear("lock turning", only = true)!!.said)
        assertEquals(was, h.modes); assertEquals(0L, h.changeId)
        assertTrue(h.hear("finger settings")!!.opens)
        assertEquals(listOf("Up and down", "Sideways"), h.hear("make four fingers change my hardness")!!.choices.map { it.label })
        assertNull(h.hear("draw a hand with four fingers"))
    }

    @Test fun aTapThatPassedForADragPutsEverythingBack() {
        val h = host()
        for ((job, at) in listOf(FingerJob.BRUSH_SIZE to { screen.size }, FingerJob.HARDNESS to { screen.hard }, FingerJob.LAYER_OPACITY to { screen.opacity })) {
            val was = at()
            h.drag(job, Phase.START, 0f); h.drag(job, Phase.MOVE, 60f)
            assertTrue(job.word, at() != was)
            h.drag(job, Phase.CANCEL, 0f)
            assertEquals(job.word, was, at())
        }
        h.drag(FingerJob.HISTORY, Phase.START, 0f); h.drag(FingerJob.HISTORY, Phase.MOVE, -120f); assertEquals(3, screen.undos)
        h.drag(FingerJob.HISTORY, Phase.CANCEL, 0f); assertEquals(5, screen.undos); assertNull(screen.hint)
    }

    @Test fun whatWasSetBeforeModesComesAlong() {
        assertEquals("never set: a finger selects", FingerJob.SELECT, host().settings.job(FingerMove.ONE_DRAG))
        assertEquals("set to move the page: it still does", FingerJob.MOVE_PAGE, host(prefs("b"), selected = false).settings.job(FingerMove.ONE_DRAG))
        assertEquals(FingerJob.SELECT, host(prefs("c"), selected = true).settings.job(FingerMove.ONE_DRAG))
    }

    @Test fun aLockedPageSaysSoOnceWithAWayOut() {
        val h = host()
        h.switchTo(FingerModes.PRESENT); screen.said.clear()
        h.lockedPage(true); h.lockedPage(true); h.lockedPage(false)
        assertEquals(listOf("Present keeps the page from turning."), screen.said)
        screen.action!!()
        assertTrue(h.settings.turn); assertFalse(h.settings.zoom)
    }

    @Test fun aFingerThatDrawsNothingIsToldThreeTimesWithTheWayToDraw() {
        val told = "The pen draws. One finger selects, two move the page."
        assertTrue(host().fingerFoundNothing()); assertTrue(host().fingerFoundNothing())
        assertTrue("counted across starts", host().fingerFoundNothing())
        assertFalse("not a fourth time", host().fingerFoundNothing())
        assertEquals(listOf(told, told, told), screen.said)
    }

    @Test fun lettingAFingerDrawIsToldAsASettingAndNeverOfferedAgain() {
        val h = host()
        assertTrue(h.fingerFoundNothing())
        screen.action!!()
        assertTrue(screen.applied!!.settings.oneFingerPaints(penSeen = true))
        assertEquals("One finger draws now. To change it back, tap Joybot, then Fingers and pen.", screen.said.last())
        h.change { it.with(FingerMove.ONE_DRAG, FingerJob.SELECT) }   // by hand
        assertFalse(h.fingerFoundNothing()); assertFalse(host().fingerFoundNothing())
    }

    @Test fun historyStepsBackAndForwardAndStopsAtTheEnds() {
        val h = host()
        h.drag(FingerJob.HISTORY, Phase.START, 0f)
        h.drag(FingerJob.HISTORY, Phase.MOVE, -3.2f * 26 * 2)
        assertEquals(2, screen.undos); assertEquals("3 back", screen.hint)
        h.drag(FingerJob.HISTORY, Phase.MOVE, -40f * 26 * 2)
        assertEquals(0, screen.undos); assertEquals("This is the start", screen.hint)
        h.drag(FingerJob.HISTORY, Phase.MOVE, 0f)
        assertEquals("back where it began", 5, screen.undos); assertEquals("Where you were", screen.hint)
        h.drag(FingerJob.HISTORY, Phase.MOVE, 300f)
        assertEquals(5, screen.undos); assertEquals("Nothing newer", screen.hint)
        h.drag(FingerJob.HISTORY, Phase.END, 0f)
        assertNull(screen.hint)
    }

    @Test fun aDragShowsItsValueAndKeepsItOnce() {
        val h = host()
        h.drag(FingerJob.BRUSH_SIZE, Phase.START, 0f); h.drag(FingerJob.BRUSH_SIZE, Phase.MOVE, 180f)
        assertEquals("90 dp doubles it", 20f, screen.size!!, 0.01f); assertTrue(screen.kept.isEmpty())
        h.drag(FingerJob.BRUSH_SIZE, Phase.END, 0f)
        assertEquals(20f, screen.size!!, 0.01f)
        h.drag(FingerJob.LAYER_OPACITY, Phase.START, 0f); h.drag(FingerJob.LAYER_OPACITY, Phase.MOVE, 5000f)
        assertEquals("Layer opacity 100%", screen.hint)
        h.drag(FingerJob.LAYER_OPACITY, Phase.END, 0f)
        assertEquals(1f, screen.opacity!!, 0f)
        assertEquals(listOf("size", "opacity"), screen.kept)
    }

    @Test fun aBrushWithNoHardnessSaysSoAndNothingChanges() {
        val h = host(); screen.hard = null
        h.drag(FingerJob.HARDNESS, Phase.START, 0f); h.drag(FingerJob.HARDNESS, Phase.MOVE, 100f); h.drag(FingerJob.HARDNESS, Phase.END, 0f)
        assertEquals(listOf("This brush has no hardness to change."), screen.said)
        assertTrue(screen.kept.isEmpty())
    }

    @Test fun nextModeNeverLandsInKids() {
        val h = host()
        repeat(5) { h.run(FingerJob.NEXT_MODE); assertFalse(h.inKids) }
    }

    @Test fun modesComeBackFromTheFolderAfterAReinstall() {
        val folder = tmp.newFolder("Joy Creator")
        val file = { FingerModesFile { JoyFolder.open(FileJoyFs(folder)) } }
        val h = host(file = file())
        h.set(h.modes.saveAs("Lecture", "own1", h.stamp()))
        h.change { it.copy(zoom = false) }
        val after = Screen()
        val back = host(prefs("reinstalled"), after, file())
        assertEquals("Lecture", back.modes.current.name)
        assertFalse(after.applied!!.settings.zoom)
    }

    @Test fun aFileThatCannotBeReadIsSetAsideNotLost() {
        val folder = tmp.newFolder("Joy Creator")
        val file = FingerModesFile { JoyFolder.open(FileJoyFs(folder)) }
        val h = host(file = file)
        h.change { it.copy(zoom = false) }
        val f = folder.walkTopDown().first { it.name == FingerModesFile.FILE }
        f.writeText("{ half a fi")
        val h2 = host(file = file)
        h2.change { it.copy(turn = false) }
        assertTrue(folder.walkTopDown().any { it.name.contains("could not read") && it.readText() == "{ half a fi" })
        assertFalse(FingerModes.fromJson(f.readText())!!.settings.turn)
    }
}

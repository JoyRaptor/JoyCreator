package cc.joycreator.joybrush.core.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FingerModesTest {
    private val m = FingerModes()

    @Test fun drawIsTheDefaultAndKeepsTheGesturesPeopleKnow() {
        val s = m.settings
        assertEquals("Draw", m.current.name)
        assertEquals(FingerJob.UNDO, s.job(FingerMove.TWO_TAP))
        assertEquals(FingerJob.REDO, s.job(FingerMove.THREE_TAP))
        assertEquals(FingerJob.HIDE, s.job(FingerMove.FOUR_TAP))
        assertTrue(s.zoom && s.turn)
        assertTrue(s.oneFingerPaints(penSeen = false))
        assertFalse(s.oneFingerPaints(penSeen = true))
    }

    @Test fun presentKeepsThePageStillWithOrWithoutAPen() {
        val s = m.switchTo(FingerModes.PRESENT, 1).settings
        assertFalse(s.zoom || s.turn || s.oneFingerPaints(false) || s.oneFingerPaints(true))
        assertEquals(FingerJob.MOVE_PAGE, s.job(FingerMove.ONE_DRAG))
        assertEquals(FingerJob.NOTHING, s.job(FingerMove.ONE_HOLD))
    }

    @Test fun noTwoGesturesAreTheSameMove() {
        assertEquals(FingerMove.entries.size, FingerMove.entries.map { it.fingers to it.kind }.toSet().size)
        assertEquals(FingerMove.entries.size, FingerMove.entries.map { it.key }.toSet().size)
        // Three and four fingers go up/down or sideways, never a third kind that would swallow both; two never drag here.
        assertTrue(FingerMove.entries.none { it.fingers >= 2 && it.kind == FingerMove.Kind.DRAG })
        assertNull(FingerMove.of(2, FingerMove.Kind.UP_DOWN))
        assertNull(FingerMove.of(5, FingerMove.Kind.TAP))
        for ((move, job) in FingerSettings.DRAW_JOBS) assertTrue(job in move.options, move.key)
        assertEquals(FingerMove.entries.toSet(), FingerSettings.DRAW_JOBS.keys)
    }

    @Test fun aChangeStaysInItsOwnMode() {
        val changed = m.change(5) { it.with(FingerMove.FOUR_TAP, FingerJob.UNDO).copy(turn = false) }
        assertTrue(changed.current.changed)
        val there = changed.switchTo(FingerModes.PRESENT, 6)
        assertFalse(there.current.changed)
        val back = there.switchTo(FingerModes.DRAW, 7)
        assertEquals(FingerJob.UNDO, back.settings.job(FingerMove.FOUR_TAP))
        assertFalse(back.settings.turn)
        assertFalse(back.reset(FingerModes.DRAW, 8).current.changed)
    }

    @Test fun aJobAGestureCannotHaveIsNotTaken() {
        assertEquals(m.modes, m.change(0) { it.with(FingerMove.TWO_TAP, FingerJob.BRUSH_SIZE) }.modes)
    }

    @Test fun yourOwnModes() {
        val mine = m.change(1) { it.copy(zoom = false) }.saveAs("  Night   desk ", "a1", 2)
        assertEquals("Night desk", mine.current.name)
        assertFalse(mine.settings.zoom)
        val two = mine.saveAs("night desk", "a2", 3)
        assertEquals("night desk 2", two.current.name)
        assertEquals("Ink", two.rename("a2", "Ink", 4).current.name)
        assertEquals(two, two.rename(FingerModes.DRAW, "Mine", 4))
        assertEquals(two, two.delete(FingerModes.KIDS, 4))
        val gone = two.delete("a2", 5)
        assertEquals(FingerModes.DRAW, gone.currentId)
        assertEquals(4, gone.modes.size)
    }

    @Test fun nextGoesRoundButNeverIntoKids() {
        val mine = m.saveAs("Mine", "a1", 1).switchTo(FingerModes.DRAW, 1)
        assertEquals(listOf("present", "a1", "draw"), generateSequence(mine.next(2)) { it.next(2) }.take(3).map { it.currentId }.toList())
    }

    @Test fun theFileComesBackWhole() {
        val mine = m.change(3) {
            it.with(FingerMove.THREE_SIDEWAYS, FingerJob.HISTORY)
                .copy(holdMs = 700, pressLow = .1f, pressHigh = .8f, eraserEnd = FingerJob.NOTHING)
        }.saveAs("Mine", "a1", 9)
        assertEquals(mine, FingerModes.fromJson(mine.toJson()))
        assertTrue("\"three fingers sideways\": \"history\"" in mine.toJson())
    }

    @Test fun aFileEditedByHandOrFromANewerAppStillReads() {
        val text = """{"format":"joycreator.finger-modes","in use":"gone","modes":[
            {"id":"draw","name":"X","two finger tap":"fly","four finger tap":" Undo ","hold ms":99999,"pen press from":9},
            {"name":"no id"},{"id":"a1","name":"Mine","twist turns":false}]}"""
        val r = assertNotNull(FingerModes.fromJson(text))
        assertEquals(listOf("draw", "present", "kids", "a1"), r.modes.map { it.id })
        assertEquals(FingerModes.DRAW, r.currentId)
        assertEquals("Draw", r.current.name)
        assertEquals(FingerJob.UNDO, r.settings.job(FingerMove.TWO_TAP))
        assertEquals(FingerJob.UNDO, r.settings.job(FingerMove.FOUR_TAP))
        assertEquals(FingerSettings.HOLD_MAX_MS, r.settings.holdMs)
        assertEquals(FingerSettings.PRESS_LOW_MAX, r.settings.pressLow)
        assertFalse(r.modes.last().settings.turn)
        for (bad in listOf("{", "{}", "", null)) assertNull(FingerModes.fromJson(bad))
    }

    @Test fun thePensRange() {
        assertEquals(.37f, FingerSettings().press(.37f))
        val s = FingerSettings(pressLow = .2f, pressHigh = .8f)
        assertEquals(0f, s.press(.1f))
        assertEquals(1f, s.press(.9f))
        assertEquals(.5f, s.press(.5f), 1e-4f)
    }
}

class FingerWordsTest {
    private val m = FingerModes()
    private fun hear(w: String, from: FingerModes = m) = FingerWords.read(w, from, 1)

    @Test fun modes() {
        for (w in listOf("present", "I'm presenting", "okay, I'm going to record a lecture", "switch to present mode", "Present mode please", "I’m teaching now"))
            assertEquals(FingerModes.PRESENT, hear(w)?.modes?.currentId, w)
        for (w in listOf("kids", "kids mode", "the kids want to paint", "switch to toddler mode"))
            assertEquals(FingerModes.KIDS, hear(w)?.modes?.currentId, w)
        val there = m.switchTo(FingerModes.PRESENT, 1)
        for (w in listOf("draw", "ok I'm going to draw", "set my settings to draw", "back to drawing"))
            assertEquals(FingerModes.DRAW, hear(w, there)?.modes?.currentId, w)
        val mine = m.saveAs("Night desk", "a1", 1).switchTo(FingerModes.DRAW, 1)
        assertEquals("a1", hear("go to night desk", mine)?.modes?.currentId)
    }

    @Test fun locks() {
        for (w in listOf("lock turning", "don't let the page turn", "lock rotation", "no rotation", "turning off"))
            assertEquals(false, hear(w)?.modes?.settings?.turn, w)
        val locked = m.change(1) { it.copy(turn = false, zoom = false) }
        for (w in listOf("unlock turning", "turning on", "allow rotation again"))
            assertEquals(true, hear(w, locked)?.modes?.settings?.turn, w)
        assertEquals(false, hear("lock zoom")?.modes?.settings?.zoom)
        val both = assertNotNull(hear("lock rotation and zoom")).modes.settings
        assertFalse(both.turn || both.zoom)
    }

    @Test fun gestures() {
        fun job(w: String, g: FingerMove) = hear(w)?.modes?.settings?.job(g)
        assertEquals(FingerJob.HISTORY, job("four fingers up and down for history", FingerMove.FOUR_UP_DOWN))
        assertEquals(FingerJob.BRUSH_SIZE, job("three fingers up and down for brush size", FingerMove.THREE_UP_DOWN))
        assertEquals(FingerJob.HISTORY, job("make three fingers sideways undo and redo", FingerMove.THREE_SIDEWAYS))
        assertEquals(FingerJob.LAYER_OPACITY, job("3 fingers up down layer opacity", FingerMove.THREE_UP_DOWN))
        assertEquals(FingerJob.NUDGE, job("one finger should nudge", FingerMove.ONE_DRAG))
        assertEquals(FingerJob.MOVE_PAGE, job("one finger moves the page", FingerMove.ONE_DRAG))
        assertEquals(FingerJob.HIDE, job("two finger tap hides the buttons", FingerMove.TWO_TAP))
        assertEquals(FingerJob.NOTHING, job("one finger hold does nothing", FingerMove.ONE_HOLD))
        assertEquals(true, hear("let every finger paint")?.modes?.settings?.everyFingerPaints)
        assertTrue(assertNotNull(hear("open finger settings")).opens)
    }

    @Test fun ordinaryChatIsLeftAlone() {
        for (w in listOf("draw a cat", "draw cat", "undo", "make the brush bigger", "turn the sky blue", "add a layer", "how do I zoom in?",
            "present the layers in a grid with frames", "draw four fingers on the hand", "paint a hand with four fingers", "draw one finger",
            "record the screen", "make a kids book cover", "", "rotate the selection", "turn on the grid", "draw a light mode button",
            "draw a set of icons", "a picture of kids playing in the snow"))
            assertNull(hear(w)?.said, w)
    }
}

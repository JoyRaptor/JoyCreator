package cc.joycreator.joybrush.core.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FingerModesTest {
    @Test fun aQuickPinchCanBeAskedOffAndIsKept() {
        val off = FingerWords.read("quick pinch off", FingerModes(), 5)!!
        assertEquals(false, off.modes.settings.quickPinch)
        assertEquals(false, FingerModes.fromJson(off.modes.toJson())!!.settings.quickPinch)
        assertEquals(true, FingerWords.read("quick pinch shows the whole page", off.modes, 6)!!.modes.settings.quickPinch)
        assertEquals(FingerJob.WHOLE_PAGE, FingerWords.read("three fingers hold for the whole page", FingerModes(), 7)!!.modes.settings.job(FingerMove.THREE_HOLD))
    }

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

    @Test fun theHoldForShapes() {
        val s = FingerSettings()
        assertEquals(800, s.shapeHold)
        assertEquals(0, FingerModes.shipped(FingerModes.KIDS)!!.settings.shapeHold, "never in Kids")
        fun back(ms: Int) = FingerModes.fromJson(FingerModes().change(1) { it.copy(shapeHoldMs = ms) }.toJson())!!.settings.shapeHoldMs
        assertEquals(1200, back(1200)); assertEquals(0, back(0)); assertEquals(300, back(20)); assertEquals(2000, back(99999))
        // A file from before there was such a setting.
        val old = FingerModes().change(1) { it.copy(shapeHoldMs = 1200) }.toJson().lines().filter { "tidy a shape" !in it }.joinToString("\n")
        assertEquals(800, FingerModes.fromJson(old)!!.settings.shapeHoldMs)
        assertEquals(1000, hear("hold longer for shapes")?.modes?.settings?.shapeHoldMs)
        assertEquals(600, hear("hold shorter for shapes")?.modes?.settings?.shapeHoldMs)
        val off = assertNotNull(hear("stop holding for shapes")).modes
        assertEquals(0, off.settings.shapeHoldMs)
        assertEquals(800, hear("turn holding for shapes on", off)?.modes?.settings?.shapeHoldMs)
        assertEquals(FingerSettings.HOLD_MS, hear("hold longer for shapes")?.modes?.settings?.holdMs, "the other hold is another setting")
        val plain = assertNotNull(hear("hold longer")).modes.settings
        assertEquals(800, plain.shapeHoldMs, "plain words about holding move the other hold alone"); assertTrue(plain.holdMs > FingerSettings.HOLD_MS)
        for ((w, ms) in listOf("tidy shapes quicker" to 600, "tidy shapes slower" to 1000, "tidy shapes off" to 0, "stop tidying shapes" to 0, "turn shape tidying off" to 0,
            "don't straighten my shapes" to 0, "hold longer to straighten" to 1000, "hold less to tidy" to 600)) assertEquals(ms, hear(w)?.modes?.settings?.shapeHoldMs, w)
        assertEquals(800, hear("tidy shapes on", off)?.modes?.settings?.shapeHoldMs)
        // Asking for one shape to be put right is about the picture.
        for (w in listOf("tidy this shape", "straighten this shape more", "the shape is still off")) assertEquals(null, hear(w), w)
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

    /** However it is said: (words, gesture, job). From Draw as it ships. */
    @Test fun thingsPeopleSay() {
        val said = listOf(
            "three fingers up and down should change the size" to (FingerMove.THREE_UP_DOWN to FingerJob.BRUSH_SIZE),
            "Can you make four fingers sideways change my hardness please?" to (FingerMove.FOUR_SIDEWAYS to FingerJob.HARDNESS),
            "four fingers left and right for softness" to (FingerMove.FOUR_SIDEWAYS to FingerJob.HARDNESS),
            "swipe up with three fingers to make the brush bigger" to (FingerMove.THREE_UP_DOWN to FingerJob.BRUSH_SIZE),
            "scroll through my history with three fingers side to side" to (FingerMove.THREE_SIDEWAYS to FingerJob.HISTORY),
            "fade the layer with four fingers up and down" to (FingerMove.FOUR_UP_DOWN to FingerJob.LAYER_OPACITY),
            "undo with three fingers" to (FingerMove.THREE_TAP to FingerJob.UNDO),
            "I want three fingers to undo" to (FingerMove.THREE_TAP to FingerJob.UNDO),
            "when I tap with two fingers, redo" to (FingerMove.TWO_TAP to FingerJob.REDO),
            "three finger tap: hide everything" to (FingerMove.THREE_TAP to FingerJob.HIDE),
            "make the buttons disappear with a two finger tap" to (FingerMove.TWO_TAP to FingerJob.HIDE),
            "hold one finger for the last tool" to (FingerMove.ONE_HOLD to FingerJob.LAST_TOOL),
            "holding still with my finger should go back to the last brush I used" to (FingerMove.ONE_HOLD to FingerJob.LAST_TOOL),
            "swap tools when I hold two fingers" to (FingerMove.TWO_HOLD to FingerJob.LAST_TOOL),
            "a three finger hold swaps colours" to (FingerMove.THREE_HOLD to FingerJob.LAST_COLOUR),
            "four finger hold switches to the next mode" to (FingerMove.FOUR_HOLD to FingerJob.NEXT_MODE),
            "move the page with one finger" to (FingerMove.ONE_DRAG to FingerJob.MOVE_PAGE),
            "I'd like one finger to pan" to (FingerMove.ONE_DRAG to FingerJob.MOVE_PAGE),
            "let me paint with my finger" to (FingerMove.ONE_DRAG to FingerJob.PAINT),
            "use one finger to nudge lines" to (FingerMove.ONE_DRAG to FingerJob.NUDGE),
            "stop four fingers hiding the buttons" to (FingerMove.FOUR_TAP to FingerJob.NOTHING),
            "turn off the four finger tap" to (FingerMove.FOUR_TAP to FingerJob.NOTHING),
            "two finger tap off" to (FingerMove.TWO_TAP to FingerJob.NOTHING),
        )
        for ((w, want) in said) assertEquals(want.second, hear(w)?.modes?.settings?.job(want.first), "$w -> ${hear(w)?.said}")
        val both = assertNotNull(hear("four fingers scrolling up and down could be hardness or side to side could be layer opacity")).modes.settings
        assertEquals(FingerJob.HARDNESS, both.job(FingerMove.FOUR_UP_DOWN)); assertEquals(FingerJob.LAYER_OPACITY, both.job(FingerMove.FOUR_SIDEWAYS))
        val rest = assertNotNull(hear("four fingers do nothing")).modes.settings
        assertTrue(FingerMove.entries.filter { it.fingers == 4 }.all { rest.job(it) == FingerJob.NOTHING })
        assertFalse(assertNotNull(hear("stop my finger from painting")).modes.settings.oneFingerPaints(penSeen = false))
    }

    @Test fun aMissingDirectionIsAskedForOrTheFreeOneTaken() {
        for (w in listOf("make four fingers change my hardness", "four fingers for hardness", "change hardness with a four finger drag", "swipe with four fingers to make it softer")) {
            val h = assertNotNull(hear(w), w)
            assertEquals(m, h.modes, w)
            assertTrue(h.said.startsWith("Up and down, or sideways?"), h.said)
            assertEquals(listOf("Up and down", "Sideways"), h.choices.map { it.label })
        }
        val free = m.change(1) { it.with(FingerMove.FOUR_SIDEWAYS, FingerJob.NOTHING) }
        val h = assertNotNull(hear("make four fingers change my hardness", free))
        assertEquals(FingerJob.HARDNESS, h.modes.settings.job(FingerMove.FOUR_SIDEWAYS))
        assertEquals("Four fingers, sideways: hardness. That way was free.", h.said)
        assertEquals("Four fingers, up and down, is already: brush size.", hear("four fingers change the brush size")?.said)
    }

    @Test fun whatItCannotDoGetsAKindAnswerAndChangesNothing() {
        for (w in listOf("a three finger tap should play music", "make four fingers copy", "two fingers up and down for hardness", "two fingers change the size",
            "make a four finger tap change the brush size", "three fingers should rotate the page", "five fingers undo", "two fingers should paint",
            "one finger tap undo", "three finger tap picks a colour", "erase with two fingers", "three fingers sideways hide the buttons", "what can four fingers do",
            "one finger tap picks the colour", "double press the side button to select", "make the pen button do something")) {
            val h = assertNotNull(hear(w), w)
            assertEquals(m, h.modes, "$w -> ${h.said}")
            assertTrue(h.said.length > 20, h.said)
        }
        val kids = m.switchTo(FingerModes.KIDS, 1)
        assertEquals(kids, hear("three fingers undo", kids)?.modes, "nothing changes that nobody could feel")
    }

    @Test fun everyButtonOfferedDoesWhatItSays() {
        val asked = listOf("make four fingers change my hardness", "two fingers up and down for hardness", "two fingers for size", "make a four finger tap change the brush size",
            "one finger tap undo", "three finger tap picks a colour", "two fingers should nudge", "three fingers sideways hide the buttons", "two finger tap paints",
            "three finger tap moves the page", "one finger tap picks the colour", "double press the side button to select", "make the pen button do something", "change the eraser end")
        val kids = m.switchTo(FingerModes.KIDS, 1); val present = m.switchTo(FingerModes.PRESENT, 1)
        for ((w, from) in asked.map { it to m } + ("three fingers undo" to kids) + ("one finger should rotate the page" to present) + ("two fingers drag off" to m))
            for (c in assertNotNull(hear(w, from), w).choices) {
                val next = assertNotNull(hear(c.words, from), "$w: ${c.words}")
                assertTrue(next.modes != from || next.choices.isNotEmpty() || "already" in next.said, "$w: ${c.words}: ${next.said}")
            }
    }

    @Test fun thePenAndTheRest() {
        fun pen(w: String, s: PenSlot) = hear(w)?.modes?.settings?.penButtons?.let { PenTricksSettings.decode(it).of(s) }
        assertEquals(PenTrick.NUDGE, pen("make the side button nudge", PenSlot.SIDE_HELD))
        assertEquals("Side button, held while you draw, is already: select.", hear("the pen button should select")?.said)
        assertEquals(PenTrick.LAST_TOOL, pen("side button goes back to my last tool", PenSlot.SIDE_PRESS))
        assertEquals(PenTrick.UNDO, pen("double press the pen button for undo", PenSlot.SIDE_DOUBLE))
        assertEquals(PenTrick.NONE, pen("turn off the pen button", PenSlot.SIDE_PRESS))
        assertEquals(FingerJob.NOTHING, hear("the eraser end does nothing")?.modes?.settings?.eraserEnd)
        assertEquals(300, hear("make holding quicker")?.modes?.settings?.holdMs)
        assertEquals("Lecture", hear("Save these finger settings as Lecture")?.modes?.current?.name)
        val changed = m.change(1) { it.copy(turn = false) }
        assertEquals(m.modes, hear("put my fingers back to normal", changed)?.modes?.modes)
        assertEquals("Draw is already on.", hear("Draw")?.said)
        assertEquals(m, hear("lock turning", changed)?.modes?.copy(modes = m.modes, changedAt = 0))
    }

    @Test fun aModesExactNameAlwaysSwitches() {
        for (n in listOf("Hand", "Undo", "Lecture #2", "four fingers", "É cole")) {
            val mine = m.saveAs(n, "a", 1).switchTo(FingerModes.DRAW, 1)
            assertEquals("a", hear(n, mine)?.modes?.currentId, n)
        }
    }

    /** Joybot asks here before anything else, so a sentence that is not about fingers must never be taken. */
    @Test fun sentencesThatOnlySoundLikeIt() {
        for (w in listOf("draw a hand with four fingers", "make the lines thicker", "I'm presenting this on Friday, make a title", "draw two fingers holding a pen",
            "make a drawing of four fingers holding a brush", "make the finger thinner", "make four fingers longer", "make all the fingers bigger", "select one finger",
            "erase the finger", "paint every finger red", "draw all my fingers", "paint a page with one finger pointing", "rotate the page", "turn the page back", "turn off the paper", "don't rotate the selection",
            "unlock the layer", "start recording", "record my voice", "move the layer up", "hide the layer", "clear the page", "undo that", "change the brush", "make the brush softer",
            "make the edges softer", "fade this layer", "pick a colour", "last colour", "zoom in", "draw a line with one finger", "add two fingers to the glove", "two fingers up for peace", "the kids drew this, frame it",
            "present for my mum's birthday", "switch to the red brush", "draw mode icons", "select the lines", "turn it upside down", "make holding hands clearer", "undo the last two steps", "make it bigger"))
            assertNull(hear(w)?.said, w)
    }

    @Test fun ordinaryChatIsLeftAlone() {
        for (w in listOf("draw a cat", "draw cat", "undo", "make the brush bigger", "turn the sky blue", "add a layer", "how do I zoom in?",
            "present the layers in a grid with frames", "draw four fingers on the hand", "paint a hand with four fingers", "draw one finger",
            "record the screen", "make a kids book cover", "", "rotate the selection", "turn on the grid", "draw a light mode button",
            "draw a set of icons", "a picture of kids playing in the snow"))
            assertNull(hear(w)?.said, w)
    }
}

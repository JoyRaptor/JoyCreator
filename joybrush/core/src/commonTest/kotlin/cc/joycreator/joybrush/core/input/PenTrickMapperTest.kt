package cc.joycreator.joybrush.core.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PenTrickMapperTest {

    private var t = 1_000L
    private var settings = PenTricksSettings()

    private fun mapper() = PenTrickMapper({ settings }, { t })

    private fun with(vararg pairs: Pair<PenSlot, PenTrick>) {
        settings = PenTricksSettings(PenTricksSettings.DEFAULTS + pairs)
    }

    private fun PenTrickMapper.press(): PenTrick? { assertNull(onSideButton(true, false)); return onSideButton(false, false) }

    /** Pausing the music is not an Undo: a headset's button sends the same keys as the remote. */
    @Test fun aHeadsetIsNotTheRemote() {
        for (n in listOf("Headset Jack", "sm6150-idp Headset Jack", "Galaxy Buds (AVRCP)", "WH-1000XM4 (AVRCP)", "USB-C Earphone", "h2w button headset", "sdm845-tavil Button Jack"))
            assertTrue(PenTrickMapper.isHeadset(n), n)
        for (n in listOf(null, "", "Virtual", "sec_e-pen", "S Pen", "gpio_keys", "Galaxy Note9 S Pen")) assertFalse(PenTrickMapper.isHeadset(n), "$n")
    }

    @Test fun defaultsAreSelectKnifeFlipAndUndo() {
        assertEquals(PenTrick.SELECT, settings.of(PenSlot.SIDE_HELD))
        assertEquals(PenTrick.KNIFE_FLIP, settings.of(PenSlot.SIDE_PRESS))
        assertEquals(PenTrick.NONE, settings.of(PenSlot.SIDE_DOUBLE))
        assertEquals(PenTrick.UNDO, settings.of(PenSlot.REMOTE_PRESS))
        assertEquals(PenTrick.NONE, settings.of(PenSlot.REMOTE_HOLD))
        assertEquals(PenTrick.NONE, settings.of(PenSlot.REMOTE_DOUBLE))
    }

    @Test fun aPressFiresOnceWhenItIsLetGo() {
        val m = mapper()
        assertNull(m.onSideButton(down = true, strokeActive = false))
        assertNull(m.onSideButton(down = true, strokeActive = false))   // still down
        assertEquals(PenTrick.KNIFE_FLIP, m.onSideButton(down = false, strokeActive = false))
        assertNull(m.onSideButton(down = false, strokeActive = false))
        assertEquals(PenTrick.KNIFE_FLIP, m.press())
    }

    @Test fun drawingWithTheButtonDownIsNotAlsoAPress() {
        val m = mapper()
        assertNull(m.onSideButton(down = true, strokeActive = false))   // pressed on the way down, as everyone does
        assertNull(m.onSideButton(down = true, strokeActive = true))
        assertNull(m.onSideButton(down = true, strokeActive = false))
        assertNull(m.onSideButton(down = false, strokeActive = false))
        assertEquals(PenTrick.KNIFE_FLIP, m.press(), "the next real press still counts")
    }

    @Test fun aButtonHeldLongAndLetGoIsNotAPress() {
        val m = mapper()
        m.onSideButton(down = true, strokeActive = false)
        t += 900
        assertNull(m.onSideButton(down = false, strokeActive = false))
    }

    @Test fun pressWhileAStrokeIsInFlightIsIgnored() {
        val m = mapper()
        assertNull(m.onSideButton(down = true, strokeActive = true))
        // Still held when the stroke ends: that is not a new press.
        assertNull(m.onSideButton(down = true, strokeActive = false))
    }

    @Test fun strokeStartForgetsAWaitingFirstPress() {
        with(PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR)
        val m = mapper()
        assertNull(m.onSideButton(true, false)); m.onSideButton(false, false)
        assertTrue(m.waiting)
        m.onSideButton(false, strokeActive = true)
        assertFalse(m.waiting)
        t += 1000
        assertTrue(m.poll().isEmpty())
    }

    @Test fun doublePressRunsTheDoubleActionOnlyAndNotTheSingle() {
        with(PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR)
        val m = mapper()
        assertNull(m.onSideButton(true, false)); m.onSideButton(false, false)
        t += 200
        assertEquals(PenTrick.NEXT_COLOUR, m.press())
        t += 1000
        assertTrue(m.poll().isEmpty())
    }

    @Test fun singlePressWaitsForTheWindowWhenADoubleIsSet() {
        with(PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR)
        val m = mapper()
        assertNull(m.onSideButton(true, false)); m.onSideButton(false, false)
        t += 100
        assertTrue(m.poll().isEmpty())           // too early
        t += 400
        assertEquals(listOf(PenTrick.KNIFE_FLIP), m.poll())
        assertTrue(m.poll().isEmpty())           // only once
    }

    @Test fun secondPressAfterTheWindowIsAFreshSinglePress() {
        with(PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR)
        val m = mapper()
        m.onSideButton(true, false); m.onSideButton(false, false)
        t += 600
        assertNull(m.press())  // a new first press; the old one is still owed to poll
        assertEquals(listOf(PenTrick.KNIFE_FLIP), m.poll())
    }

    @Test fun offSwitchesDoNothing() {
        with(PenSlot.SIDE_PRESS to PenTrick.NONE, PenSlot.REMOTE_PRESS to PenTrick.NONE)
        val m = mapper()
        assertNull(m.press())
        assertNull(m.onKey(27, true, 0, false))
        assertNull(m.onKey(27, false, 0, false))
        assertFalse(m.waiting)
    }

    @Test fun penLeavingRangeLetsTheNextPressCount() {
        val m = mapper()
        assertNull(m.onSideButton(true, false))
        m.onPenGone()
        assertNull(m.onSideButton(false, false), "the press left with the pen")
        assertEquals(PenTrick.KNIFE_FLIP, m.press())
    }

    @Test fun remoteSinglePressIsUndoOnRelease() {
        val m = mapper()
        assertNull(m.onKey(27, true, 0, false))
        t += 80
        assertEquals(PenTrick.UNDO, m.onKey(27, false, 0, false))
    }

    @Test fun unknownKeysAreNotHandledOrConsumed() {
        val m = mapper()
        assertFalse(m.handles(4))   // BACK
        assertNull(m.onKey(4, true, 0, false))
        assertTrue(m.handles(27))
    }

    @Test fun remoteHoldFiresOnceAndTheReleaseIsNotAPress() {
        with(PenSlot.REMOTE_HOLD to PenTrick.PLAY_PAUSE)
        val m = mapper()
        assertNull(m.onKey(27, true, 0, false))
        t += 600
        assertEquals(PenTrick.PLAY_PAUSE, m.onKey(27, true, 1, false))
        assertNull(m.onKey(27, true, 2, false))                  // key repeat: no second fire
        assertNull(m.onKey(27, false, 0, false))                 // release: no undo
        t += 1000
        assertTrue(m.poll().isEmpty())
    }

    @Test fun remoteHoldByTimeAloneAlsoFires() {
        with(PenSlot.REMOTE_HOLD to PenTrick.PLAY_PAUSE)
        val m = mapper()
        m.onKey(27, true, 0, false)
        t += 600
        assertEquals(PenTrick.PLAY_PAUSE, m.onKey(27, true, 0, false))
    }

    @Test fun remoteDoublePressTogglesOnionAndSkipsUndo() {
        with(PenSlot.REMOTE_DOUBLE to PenTrick.ONION)
        val m = mapper()
        m.onKey(27, true, 0, false); assertNull(m.onKey(27, false, 0, false))
        t += 150
        m.onKey(27, true, 0, false)
        assertEquals(PenTrick.ONION, m.onKey(27, false, 0, false))
        t += 1000
        assertTrue(m.poll().isEmpty())
    }

    @Test fun remoteSingleWaitsForTheWindowWhenADoubleIsSet() {
        with(PenSlot.REMOTE_DOUBLE to PenTrick.ONION)
        val m = mapper()
        m.onKey(27, true, 0, false); m.onKey(27, false, 0, false)
        t += 500
        assertEquals(listOf(PenTrick.UNDO), m.poll())
    }

    @Test fun remoteKeysDuringAStrokeAreIgnored() {
        val m = mapper()
        assertNull(m.onKey(27, true, 0, strokeActive = true))
        assertNull(m.onKey(27, false, 0, strokeActive = true))
    }

    @Test fun settingsSaveAndLoadAndSurviveGarbage() {
        val s = PenTricksSettings().cycled(PenSlot.SIDE_DOUBLE)
        assertEquals(s, PenTricksSettings.decode(s.encode()))
        assertEquals(PenTricksSettings(), PenTricksSettings.decode("???,x=y,SIDE_PRESS=UNDO=3,"))
        assertEquals(PenTricksSettings(), PenTricksSettings.decode(null))
        // A trick the slot does not offer is refused, the default stays.
        assertEquals(PenTrick.UNDO, PenTricksSettings.decode("REMOTE_PRESS=KNIFE_FLIP").of(PenSlot.REMOTE_PRESS))
    }

    @Test fun cyclingGoesRoundTheListAndBack() {
        var s = PenTricksSettings()
        val first = s.of(PenSlot.SIDE_PRESS)
        repeat(PenSlot.SIDE_PRESS.options.size) { s = s.cycled(PenSlot.SIDE_PRESS) }
        assertEquals(first, s.of(PenSlot.SIDE_PRESS))
    }
}

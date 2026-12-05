package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.media.PaperSlope
import cc.joycreator.joybrush.core.media.PaperTilt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-JBRAND §K "Tilt pad": Phone mode by default, Manual without a sensor, finger override, glide home. */
class TiltPadModelTest {

    private val travel = 100f

    @Test fun startsInPhoneModeAndInManualWithoutASensor() {
        assertEquals(TiltPadModel.Mode.PHONE, TiltPadModel(hasSensor = true).mode)
        val none = TiltPadModel(hasSensor = false)
        assertEquals(TiltPadModel.Mode.MANUAL, none.mode)
        assertFalse("a phone that cannot feel tilt never reaches Phone mode", none.toggle())
        assertEquals(TiltPadModel.Mode.MANUAL, none.mode)
    }

    @Test fun phoneModeShowsThePhonesTilt() {
        val m = TiltPadModel(hasSensor = true)
        val slope = PaperTilt.padToSlope(40f, -30f, travel)
        m.phoneMoved(slope)
        val (x, y) = m.puck(0L, travel)
        assertEquals(40f, x, 0.5f)
        assertEquals(-30f, y, 0.5f)
    }

    @Test fun aFingerOverridesThePhoneAndLettingGoHandsBackAndGlides() {
        val m = TiltPadModel(hasSensor = true)
        m.phoneMoved(PaperTilt.padToSlope(50f, 0f, travel))
        val held = m.down(0f, 60f, travel)
        assertNotEquals(PaperSlope.FLAT, held)
        assertEquals(Pair(0f, 60f), m.puck(10L, travel))
        val released = m.up(1000L, travel)
        assertEquals("let go: the pad sends level so the phone rules again", PaperSlope.FLAT, released)
        assertTrue(m.gliding(1000L + TiltPadModel.GLIDE_MS / 2))
        val mid = m.puck(1000L + TiltPadModel.GLIDE_MS / 2, travel)
        assertTrue("half way home, not snapped", mid.second in 1f..59f)
        val home = m.puck(1000L + TiltPadModel.GLIDE_MS, travel)
        assertEquals(50f, home.first, 0.5f)
        assertEquals(0f, home.second, 0.5f)
        assertFalse(m.gliding(1000L + TiltPadModel.GLIDE_MS))
    }

    @Test fun manualPuckStaysWhereItIsPut() {
        val m = TiltPadModel(hasSensor = true)
        assertTrue(m.toggle())
        assertEquals(TiltPadModel.Mode.MANUAL, m.mode)
        m.down(30f, 30f, travel)
        val kept = m.up(500L, travel)
        assertNotEquals(PaperSlope.FLAT, kept)
        assertEquals(Pair(30f, 30f), m.puck(9999L, travel))
        m.level()
        assertEquals(Pair(0f, 0f), m.puck(9999L, travel))
    }

    @Test fun slopeToPadInvertsPadToSlope() {
        for ((dx, dy) in listOf(10f to 0f, 0f to -50f, 35f to 35f, -80f to 20f)) {
            val (x, y) = TiltPadModel.slopeToPad(PaperTilt.padToSlope(dx, dy, travel), travel)
            assertEquals(dx, x, 0.5f)
            assertEquals(dy, y, 0.5f)
        }
    }
}

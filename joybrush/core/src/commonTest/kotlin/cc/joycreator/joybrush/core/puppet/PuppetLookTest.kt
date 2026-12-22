package cc.joycreator.joybrush.core.puppet

import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuppetLookTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test
    fun boardsOnThePageAreHolesInTheBody() {
        val page = RectPx(10, 20, 100, 200)
        assertEquals(listOf(RectPx(0, 0, 5, 10), RectPx(90, 190, 10, 10)),
            PuppetLook.holes(page, listOf(RectPx(5, 10, 10, 20), RectPx(100, 210, 50, 50), RectPx(300, 0, 10, 10))))
        // A board round the whole page would leave no body at all.
        assertEquals(emptyList(), PuppetLook.holes(page, listOf(RectPx(0, 0, 500, 500))))
        val row = intArrayOf(red, red, red, red)
        PuppetLook.cutRow(row, 3, listOf(RectPx(1, 2, 2, 2)))
        assertContentEquals(intArrayOf(red, 0, 0, red), row)
        PuppetLook.cutRow(row, 4, listOf(RectPx(0, 2, 4, 2)))
        assertContentEquals(intArrayOf(red, 0, 0, red), row)
    }

    @Test
    fun aBoardBringsOnlyItsOwnDrawing() {
        val row = intArrayOf(red, red, blue, blue)
        PuppetLook.keepRow(row, 0, 2, 1)
        assertContentEquals(intArrayOf(red, red, 0, 0), row)
        PuppetLook.keepRow(row, 1, 2, 1)
        assertContentEquals(intArrayOf(0, 0, 0, 0), row)
    }

    @Test
    fun theMouthLiesOverTheBody() {
        val body = intArrayOf(red, red, 0, red)
        val mouth = intArrayOf(blue, 0, blue, 0x800000FF.toInt())
        PuppetLook.overRow(body, mouth)
        assertContentEquals(intArrayOf(blue, red, blue, 0xFF7F0080.toInt()), mouth)
    }

    @Test
    fun aWholeCharacterStandsInsteadOfTheBody() {
        val ink = PuppetLook.Ink()
        assertNull(ink.box)
        ink.row(intArrayOf(0, 0, 0), 1)
        ink.row(intArrayOf(0, red, 0), 2)
        ink.row(intArrayOf(red, 0, 0), 5)
        assertEquals(RectPx(0, 2, 2, 4), ink.box)
        val body = RectPx(100, 100, 400, 800)
        assertTrue(PuppetLook.standsAlone(body, RectPx(90, 110, 380, 790)))
        assertFalse(PuppetLook.standsAlone(body, RectPx(200, 150, 200, 150)))
        assertFalse(PuppetLook.standsAlone(body, null))
        assertTrue(PuppetLook.standsAlone(null, RectPx(0, 0, 1, 1)))
    }
}

package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.doc.BoardKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** TWEEN-LIVE / JB-5.40 T9: a tweening frame's strip cell takes the tween colour and says so when hovered. */
class BoardChromeTweenTest {
    private val b = BoardChromeLayout.Rect(100f, 100f, 300f, 200f)
    private fun layout(tweens: List<Boolean>, current: Int = 1) = BoardChromeLayout.layout(
        BoardChromeLayout.Input(b, 1f, BoardKind.ANIMATION, selected = true, currentFrame = current,
            holds = listOf(3, 1, 4), tweens = tweens, reducedMotion = true))

    @Test
    fun aTweeningCellIsCyanAndItsHoldMarkToo() {
        val l = layout(listOf(false, false, true))
        val cell = l.elements.first { it.id == "cell-2" }
        assertEquals(BoardChromeLayout.Colour.CYAN, cell.colour)
        assertEquals(BoardChromeLayout.Colour.CYAN, l.elements.first { it.id == "hold-2" }.colour)
        assertEquals(BoardChromeLayout.Colour.PAPER, l.elements.first { it.id == "cell-1" }.colour)
        assertEquals(BoardChromeLayout.Colour.AMBER, l.elements.first { it.id == "hold-0" }.colour)
        assertTrue(l.controls.first { it.id == "cell-2" }.tooltip.contains("Tween to the next frame"))
        assertTrue(!l.controls.first { it.id == "cell-1" }.tooltip.contains("Tween"))
    }

    @Test
    fun theCurrentFrameStaysPinkButItsHoldMarkStillShowsTheTween() {
        val l = layout(listOf(true, false, false), current = 1)
        assertEquals(BoardChromeLayout.Colour.PINK, l.elements.first { it.id == "cell-0" }.colour)
        assertEquals(BoardChromeLayout.Colour.CYAN, l.elements.first { it.id == "hold-0" }.colour)
    }

    @Test
    fun aHoldOfOneNeverShowsATween() {
        val l = layout(listOf(false, true, false))
        assertEquals(BoardChromeLayout.Colour.PAPER, l.elements.first { it.id == "cell-1" }.colour)
    }
}

package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.doc.BoardKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DOC-1h/1r: a document board's chrome: its page icon, its options button, Lock in its own words, and Collapse to an icon. */
class DocumentBoardChromeTest {
    private val b = BoardChromeLayout.Rect(100f, 100f, 324f, 426f)
    private fun input() = BoardChromeLayout.Input(b, 1f, BoardKind.DOCUMENT, name = "Script")
    private fun layout(i: BoardChromeLayout.Input) = BoardChromeLayout.layout(i)

    @Test fun atRestItShowsItsPageTab() {
        val l = layout(input())
        assertEquals(listOf("kind"), l.elements.map { it.id })
        assertEquals("page", l.elements.single().glyph)
        assertTrue(l.controls.single { it.id == "kind" }.tooltip.contains("document board"))
    }

    @Test fun selectedItOffersItsOptionsLockAndExport() {
        val l = layout(input().copy(selected = true))
        assertEquals("lines", l.elements.first { it.id == "feature" }.glyph)
        assertEquals(BoardChromeLabels.DOC_OPTIONS, l.controls.first { it.id == "feature" }.tooltip)
        assertEquals(BoardChromeLabels.DOC_LOCKED, l.controls.first { it.id == "lock" }.tooltip)
        assertEquals(BoardChromeLabels.EXPORT_DOC, l.controls.first { it.id == "export" }.tooltip)
        val open = layout(input().copy(selected = true, locked = false))
        assertEquals(BoardChromeLabels.DOC_UNLOCKED, open.controls.first { it.id == "lock" }.tooltip)
        assertTrue(open.elements.any { it.id.startsWith("handle-") }, "unlocked, it resizes like any board")
    }

    @Test fun collapsedItIsOnlyAnIconThatOpensOnATap() {
        for (selected in listOf(false, true)) {
            val l = layout(input().copy(collapsed = true, selected = selected))
            assertEquals(listOf("collapsed-chip", "kind"), l.elements.map { it.id })
            assertEquals("page", l.elements.last().glyph)
            assertEquals(listOf("kind"), l.controls.map { it.id })
            assertEquals(BoardChromeLabels.collapsed("Script"), l.controls.single().tooltip)
            // the icon sits at the board's own corner, inside it
            val chip = l.elements.first().rect
            assertEquals(b.left, chip.left); assertEquals(b.top, chip.top)
        }
    }
}

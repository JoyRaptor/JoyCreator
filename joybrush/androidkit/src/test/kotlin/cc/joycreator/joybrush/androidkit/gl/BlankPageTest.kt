package cc.joycreator.joybrush.androidkit.gl

import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.UndoLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JBF-a: "Draw, or start from a photo" shows only when the engine says nothing is on the page. */
class BlankPageTest {
    private val page = Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, 100, 100))
    private fun engine(vararg boards: Board, layers: Int = 1): GlPaintEngine {
        val all = (1..layers).map { Layer("l$it", "L$it", LayerKind.PAINT, cels = listOf(Cel("c$it"))) }
        val doc = JbDocument(id = "d", name = "D", boards = boards.toList(), layers = all, activeLayerId = "l1")
        return GlPaintEngine().apply {
            initWith { }
            setStack(LayerStack(all.map { LayerState(it.id, it.name) }, "l1"))
            setBoardDocument(doc)
        }
    }

    @Test fun thePageItselfIsNothing() = assertNull(engine(page).whatIsOnThePage())

    @Test fun anotherBoardOrASecondLayerIsSomething() {
        assertEquals("boards", engine(page, page.copy(id = "b")).whatIsOnThePage())
        assertEquals("layers", engine(page, layers = 2).whatIsOnThePage())
    }

    @Test fun paintIsSomethingAndUndoneItIsNothingAgain() {
        val e = engine(page)
        e.undo.push(UndoLog.Step(listOf(UndoLog.TileChange("l1", Tiles.key(0, 0), null, 7))))
        assertTrue(e.undoStep())
        assertNull(e.whatIsOnThePage())
        assertTrue(e.redoStep())
        assertEquals("paint", e.whatIsOnThePage())
        assertTrue(e.undoStep())
        assertNull(e.whatIsOnThePage())
    }
}

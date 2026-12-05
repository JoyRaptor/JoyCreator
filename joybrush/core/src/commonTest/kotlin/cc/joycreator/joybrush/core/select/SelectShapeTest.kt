package cc.joycreator.joybrush.core.select

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertSame

class SelectShapeTest {
    @Test fun aBoxDragIsTheRectangleFromWhereItStartedToWhereItIsNow() {
        val drag = floatArrayOf(10f, 20f, 40f, 90f, 33f, 70f)
        assertContentEquals(floatArrayOf(10f, 20f, 33f, 20f, 33f, 70f, 10f, 70f, 10f, 20f), SelectShape.BOX.loop(drag))
    }

    @Test fun aLassoIsTheDragAsDrawn() {
        val drag = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f)
        assertSame(drag, SelectShape.LASSO.loop(drag))
    }

    @Test fun aBoxDraggedUpAndLeftStillCloses() {
        val drag = floatArrayOf(50f, 50f, 10f, 5f)
        assertContentEquals(floatArrayOf(50f, 50f, 10f, 50f, 10f, 5f, 50f, 5f, 50f, 50f), SelectShape.BOX.loop(drag))
    }
}

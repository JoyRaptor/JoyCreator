package cc.joycreator.joybrush.core.select

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class PaintStackTest {
    private fun px(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun whatIsAboveCoversWhatIsBelow() {
        val below = mapOf(1L to px(200, 0, 0, 255, 200, 0, 0, 255, 0, 0, 0, 0))
        val above = mapOf(1L to px(0, 0, 255, 255, 0, 0, 0, 0, 0, 64, 0, 128), 2L to px(9, 9, 9, 255, 0, 0, 0, 0, 0, 0, 0, 0))
        val got = PaintStack.over(listOf(below, above))
        assertContentEquals(px(0, 0, 255, 255, 200, 0, 0, 255, 0, 64, 0, 128), got[1L])
        assertEquals(setOf(1L, 2L), got.keys)
        assertContentEquals(px(200, 0, 0, 255, 200, 0, 0, 255, 0, 0, 0, 0), below[1L], "the layer's own is not touched")
    }

    @Test
    fun halfPaintLetsHalfThrough() {
        val got = PaintStack.over(listOf(mapOf(1L to px(200, 0, 0, 255)), mapOf(1L to px(0, 128, 0, 128))))
        assertContentEquals(px(100, 128, 0, 255), got[1L])
    }
}

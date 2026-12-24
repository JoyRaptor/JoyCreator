package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.doc.BoardKind
import org.junit.Test
import org.junit.Assert.assertEquals

class LongScrubBenchTest {
    @Test fun theBenchDrawingIsSoundAndLong() {
        val contents = LongScrubBench.contents()
        assertEquals(300, contents.doc.boards.single { it.kind == BoardKind.ANIMATION }.frames.size)
        assertEquals(10, contents.doc.layers.count { it.regions.single().frameCel.size == 300 })
        assertEquals(100, contents.tiles.size)
    }
}

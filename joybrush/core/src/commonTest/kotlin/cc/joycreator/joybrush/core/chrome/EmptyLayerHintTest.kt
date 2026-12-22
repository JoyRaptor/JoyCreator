package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmptyLayerHintTest {
    @Test fun saysWhereThePaintIsOnlyWhenItIsElsewhere() {
        for (d in EmptyLayerHint.Does.entries) {
            val s = EmptyLayerHint.sentence(d, paintHere = false, paintOnAnotherVisible = true)
            assertTrue(s != null && d.word in s && "Layers" in s)
            assertNull(EmptyLayerHint.sentence(d, paintHere = true, paintOnAnotherVisible = true))
            assertNull(EmptyLayerHint.sentence(d, paintHere = false, paintOnAnotherVisible = false))
        }
    }
}

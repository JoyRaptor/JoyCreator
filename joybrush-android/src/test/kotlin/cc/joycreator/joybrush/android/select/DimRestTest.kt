package cc.joycreator.joybrush.android.select

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SEL-d "Dim the rest while selecting" (JB-5.20e D17 / G7): the Select tool asks the host to fade the rest, and the host
 * now hands that to the canvas (it was an empty stub, so nothing ever dimmed). The fading is proven on the phone.
 */
class DimRestTest {
    @Test fun theHostHandsTheDimToTheCanvas() {
        val rig = Rig()
        rig.host.dimRest(0.66f)
        rig.host.dimRest(0.66f)   // the same again changes nothing
        rig.host.dimRest(0f)
        assertEquals(listOf(0.66f, 0f), rig.canvas.dims)
    }
}

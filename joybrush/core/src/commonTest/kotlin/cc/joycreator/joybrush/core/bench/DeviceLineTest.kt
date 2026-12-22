package cc.joycreator.joybrush.core.bench

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceLineTest {
    @Test fun aResultNamesItsDeviceInOneLine() {
        assertEquals("device: model=SM-N960U soc=qcom gl=Adreno (TM) 630 glv=OpenGL ES 3.2 ram=5618MB api=29",
            DeviceLine.of("SM-N960U", "qcom", "Adreno (TM) 630", "OpenGL ES 3.2", 5618, 29))
        assertEquals("device: model=? soc=? gl=? glv=? ram=0MB api=0", DeviceLine.of(null, "", null, null, 0, 0))
    }
}

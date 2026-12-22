package cc.joycreator.joybrush.android.handoff

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W1-P027: a see-through picture painted on in JoyBrush came back to Studio as a solid white block. */
class StudioReturnPaperTest {
    @Test fun aPictureLayersPaintingNeverBringsThePaper() {
        assertFalse(StudioReturn.withPaper(exportSetting = true, item = "layer-1"))
        assertFalse(StudioReturn.withPaper(exportSetting = false, item = "layer-1"))
    }

    @Test fun aNewLayerFollowsTheExportSetting() {
        assertTrue(StudioReturn.withPaper(exportSetting = true, item = null))
        assertTrue(StudioReturn.withPaper(exportSetting = true, item = ""))
        assertFalse(StudioReturn.withPaper(exportSetting = false, item = null))
    }
}

package cc.joycreator.joybrush.android.handoff

import cc.joycreator.joybrush.androidkit.io.CanvasPng
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Paper
import org.junit.Assert.assertEquals
import org.junit.Test

/** W1-P027: a see-through picture painted on in JoyBrush came back to Studio as a solid white block. Real exported pixels. */
class StudioReturnPaperTest {
    /** The first pixel (RGBA) of an unpainted drawing on blue paper, as Back to Studio writes it. */
    private fun unpaintedPixel(exportSetting: Boolean, item: String?): List<Int> {
        var id = 0
        val doc = DocOps.newDocument("doc", "Art", 2, 1) { "id${id++}" }.copy(paper = Paper("#204060"))
        var out = emptyList<Int>()
        CanvasPng.renderStrips(JbContents(doc, emptyMap(), emptyMap()), null, StudioPaper.under(exportSetting, item)) { _, y0, _, rgba ->
            if (y0 == 0) out = (0 until 4).map { rgba[it].toInt() and 0xff }
        }
        return out
    }

    private val clear = listOf(0, 0, 0, 0)
    private val paper = listOf(0x20, 0x40, 0x60, 0xff)

    @Test fun aPictureLayerStaysSeeThrough() {
        assertEquals(clear, unpaintedPixel(exportSetting = true, item = "layer-1"))
        assertEquals(clear, unpaintedPixel(exportSetting = false, item = "layer-1"))
    }

    @Test fun aNewLayerKeepsItsPaperWhenTheSettingIsOn() {
        assertEquals(paper, unpaintedPixel(exportSetting = true, item = null))
        assertEquals(paper, unpaintedPixel(exportSetting = true, item = ""))
        assertEquals(clear, unpaintedPixel(exportSetting = false, item = null))
    }
}

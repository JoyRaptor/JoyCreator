package cc.joycreator.joybrush.androidkit.gl

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ATL-g C3 (ledger section C): zoomed far out over fine pencil hatching, a wet wash's colour was lit against a noisy copy
 * of what is under it: the ground (GlPaintEngine.layerLookInto) took one texel per sheet cell. A cell wider than 1.25
 * document px now draws the layer's tiles through jb_tile.frag's JB_BOX build, a 4 x 4 average over the cell's footprint.
 * At 1.25 px or less the ground is drawn as before (the plain tile program: same pixels).
 */
class WetSheetGroundBoxTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }

    @Test fun aWideCellAveragesItsFootprint() {
        val e = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/GlPaintEngine.kt")
        val fn = e.substringAfter("fun layerLookInto(").substringBefore("\n    }\n")
        assertTrue("val span = docW / w" in fn, "document px per ground texel")
        assertTrue("if (span > GROUND_BOX_FROM) groundBoxProgram() else null" in fn, "the box only when a cell is wide")
        assertTrue("glUniform1f(prog.loc(\"u_boxTexels\"), span)" in fn)
        assertTrue("const val GROUND_BOX_FROM = 1.25f" in e)
        assertTrue("shaders.source(\"jb_tile.frag\", listOf(\"JB_BOX\"))" in e, "the tile shader's box build")
        val frag = src("joybrush/shaders/jb_tile.frag")
        val box = frag.substringAfter("#ifdef JB_BOX").substringBefore("#endif")
        assertTrue("uniform float u_boxTexels;" in box && "for (int j = 0; j < 4; j++)" in box && "/ 16.0" in box, "a 4 x 4 average")
        assertTrue("#ifdef JB_BOX\n    o_color = jb_box(v_uv) * u_layerOpacity;\n#else\n    o_color = texture(u_layer, v_uv) * u_layerOpacity;\n#endif" in frag,
            "the plain build reads one texel, as before")
    }
}

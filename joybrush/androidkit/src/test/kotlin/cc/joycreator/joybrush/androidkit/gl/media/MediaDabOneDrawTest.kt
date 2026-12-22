package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * MED-b/c (12-18): the paste dab draws a step's atlas pieces in ONE draw with one program, each instance carrying its
 * tile's 3x3 neighbour slots (JB_ATLAS_NBR_INST), instead of a draw per tile-edge strip plus the OWN build for the insides
 * (Note 9: a 512 px oil step was 58 draws, a knife step 2-3 with a program switch). The pixels must stay the same: the
 * shader picks the same four slots from the instance that it picked from the uniform array. The device proof is the atlas
 * probe (0 px against the window); these are the GL-free parts.
 */
class MediaDabOneDrawTest {
    private val inst = listOf("JB_ATLAS", "JB_ATLAS_NBR", "JB_ATLAS_NBR_INST")

    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }
    private val gl = "joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/"

    @Test fun thePerInstanceBuildTakesItsNeighboursFromTheInstanceNotAUniform() {
        val lib = ShaderLibrary()
        val frag = lib.source("media/jb_paste_dab.frag", inst)
        assertTrue("flat in highp ivec4 v_nbr0, v_nbr1, v_nbr2, v_nbr3, v_nbr4;" in frag, "the dab reads the instance's neighbours")
        // The per-draw uniforms are declared only in the #else of JB_ATLAS_NBR_INST: this build never sees them.
        val instBlock = frag.substringAfter("#ifdef JB_ATLAS_NBR_INST\n").substringBefore("uniform highp ivec2 u_nbrSlot[")
        assertTrue("flat in highp ivec4 v_nbr0" in instBlock && "\n#else\n" in instBlock, "no per-draw neighbour uniform is left to force a draw a piece")
        val vert = lib.source("media/jb_media_quad.vert", inst)
        for (k in 0 until 5) assertTrue("layout(location = ${3 + k}) in highp ivec4 a_nbr$k;" in vert, "a_nbr$k at ${3 + k}")
        assertTrue("v_nbr0 = a_nbr0; v_nbr1 = a_nbr1; v_nbr2 = a_nbr2; v_nbr3 = a_nbr3; v_nbr4 = a_nbr4;" in vert)
        // The uniform build is untouched for every other pass.
        val plainNbr = lib.source("media/jb_wet_flux.frag", listOf("JB_ATLAS", "JB_ATLAS_NBR"))
        assertTrue(plainNbr.lines().any { it.trimStart().startsWith("uniform highp ivec2 u_nbrSlot[") })
        val v = lib.source("media/jb_media_quad.vert", listOf("JB_ATLAS", "JB_ATLAS_NBR"))
        assertTrue("layout(location = 3) in highp ivec4 a_nbr0;" in v.substringAfter("#ifdef JB_ATLAS_NBR_INST\n").substringBefore("#endif"), "the attributes exist only in the instance build")
    }

    /**
     * The quadrant pick, as jb_nbrInit writes it in both builds: the uniform build indexes u_nbrSlot[c + dx + 3 dy]; the
     * instance build selects the same entry from the ivec4s (two slots each, row by row). Mirrors the shader's selects.
     */
    @Test fun theInstancePickIsTheUniformPickForEveryQuadrant() {
        val glsl = src("joybrush/shaders/media/jb_media_atlas.glsl")
        for (line in listOf(
            "highp ivec2 s0 = v_nbr2.xy;",
            "highp ivec2 sx = px ? v_nbr2.zw : v_nbr1.zw;",
            "highp ivec2 sy = py ? v_nbr3.zw : v_nbr0.zw;",
            "highp ivec2 sxy = py ? (px ? v_nbr4.xy : v_nbr3.xy) : (px ? v_nbr1.xy : v_nbr0.xy);",
        )) assertTrue(line in glsl, "jb_media_atlas.glsl still picks: $line")
        // Slot k of the 3x3 (row by row from (-1, -1)) is ivec4 k / 2, half k % 2: the attribute layout drawInst uploads.
        fun pick(k: Int) = "v_nbr${k / 2}.${if (k % 2 == 0) "xy" else "zw"}"
        val c = 4
        for (dx in listOf(-1, 1)) for (dy in listOf(-1, 1)) {
            val px = dx > 0; val py = dy > 0
            assertEquals(pick(c), "v_nbr2.xy")
            assertEquals(pick(c + dx), if (px) "v_nbr2.zw" else "v_nbr1.zw", "sx at $dx")
            assertEquals(pick(c + 3 * dy), if (py) "v_nbr3.zw" else "v_nbr0.zw", "sy at $dy")
            assertEquals(pick(c + 3 * dy + dx), if (py) (if (px) "v_nbr4.xy" else "v_nbr3.xy") else (if (px) "v_nbr1.xy" else "v_nbr0.xy"), "sxy at $dx,$dy")
        }
    }

    @Test fun thePasteDabIsBuiltPerInstanceAndItsEdgesDrawnOnce() {
        val engine = src(gl + "MediaLayerEngine.kt")
        val dab = engine.lines().filter { "\"jb_paste_dab.frag\"" in it }
        assertEquals(2, dab.size, "the plain and the heap build")
        for (l in dab) assertTrue("atlasDefs = ATLAS_NBR_INST" in l, "per-instance neighbours: $l")
        assertTrue("private val ATLAS_NBR_INST = listOf(\"JB_ATLAS_NBR\", \"JB_ATLAS_NBR_INST\")" in engine)
        val atlas = src(gl + "MediaAtlasGl.kt")
        val body = atlas.substringAfter("private fun drawInst(r: FloatArray, n: Int) {").substringBefore("\n    }\n")
        assertEquals(1, Regex("glDrawArraysInstanced").findAll(body).count(), "one draw for every piece")
        assertTrue(body.trimEnd().endsWith("GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instBuf)\n        }"), "the pieces' buffer is bound again for the inner upload")
        // A small pass (a knife step) draws all its pieces at once; a big one (512 px oil) draws its edge strips in one draw
        // and keeps the OWN build for the insides: Note 9 12-18, all in one draw was 3-9 % slower a big step.
        val split = atlas.substringAfter("private fun drawSplit(").substringBefore("\n    }\n")
        val inst = split.substringAfter("if (u.nbrInst) {").substringBefore("} else if (nb > 0) {")
        assertTrue("if (innerPx(ni) < INST_SPLIT_MIN_PX) {" in inst && "drawInst(draw.rect, n)" in inst && "drawInst(border, nb)" in inst)
        assertEquals(0, Regex("u_nbrSlot").findAll(inst).count(), "no per-strip uniform draws")
        assertTrue("neighbours(r[i * 8 + 2].toInt(), r[i * 8 + 3].toInt(), nbrSlots, wallsOn)" in body, "the same neighbours the uniform build got")
        val gls = src(gl + "MediaGl.kt")
        assertTrue("bank.nbrInst = \"JB_ATLAS\" in defines && \"JB_ATLAS_NBR_INST\" in defines" in gls)
        assertTrue("\"\$label (own tile)\", defines - \"JB_ATLAS_NBR_INST\" + ownDefine)" in gls, "the OWN twin carries no instance neighbours")
    }
}

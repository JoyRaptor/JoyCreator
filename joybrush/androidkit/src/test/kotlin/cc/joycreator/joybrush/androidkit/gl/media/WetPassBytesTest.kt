package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * MEDIA-SPEED (2026-12-05): big watercolour on the Note 9 spends most of a water step moving bytes, not doing sums. These
 * guard the two exact savings, which change no output bit (proved in the PC lab: joybrush/tools/media_atlas_parity_check.js,
 * 0 differing values against the shaders before):
 * - the update pass reads its four neighbours' water once and reuses it for moving, mingling and wicking (it read the same
 *   texels three times over);
 * - the bead field is one half-float channel: only `.r` is ever written or read (jb_wet_bead.frag, jb_wet_flux.frag), so
 *   the other three channels were bytes carried for nothing on every tap of the flow pass.
 * How fast it is stays the Note 9's to say (tasks/jobs/MEDIA-SPEED_large_brushes.md).
 */
class WetPassBytesTest {
    /** GLES 3.0's GL_R16F (the unit tests' GLES30 stand-in does not carry it). */
    private val GL_R16F = 0x822D

    /** [text] as the shipped build compiles it: the paper-fibre blocks out, their `#else` halves kept, comments gone. */
    private fun plain(text: String): String {
        val out = StringBuilder()
        val open = ArrayList<String>()
        for (line in text.lineSequence()) {
            val t = line.trim()
            when {
                t.startsWith("#if") -> { open += if (t == "#ifdef JB_WET_FIBRES") "fibre" else "other"; if (open.last() == "other" && "fibre" !in open) out.appendLine(line) }
                t.startsWith("#else") && open.lastOrNull() in setOf("fibre", "else") -> open[open.size - 1] = "else"
                t.startsWith("#endif") && open.isNotEmpty() -> { val was = open.removeAt(open.size - 1); if (was == "other" && "fibre" !in open) out.appendLine(line) }
                "fibre" !in open -> out.appendLine(line)
            }
        }
        return out.lineSequence().map { it.substringBefore("//") }.joinToString("\n")
    }

    @Test fun theUpdateReadsEachNeighboursWaterOnce() {
        val code = plain(ShaderLibrary().source("media/jb_wet_update.frag")).substringAfter("void main()")
        // Its own cell once, the four neighbours once (one loop), the drying ring once (one loop).
        val w0 = Regex("""wf\(u_w0,""").findAll(code).count()
        // Its own cell (and the mingling's own colour), the four neighbours once.
        val w1 = Regex("""wf\(u_w1,""").findAll(code).count()
        assertTrue(w0 <= 3, "the update reads the water (u_w0) in $w0 places; the neighbours' should be read once")
        assertTrue(w1 <= 3, "the update reads the pigment in the water (u_w1) in $w1 places; the neighbours' should be read once")
    }

    @Test fun theBeadFieldIsOneChannel() {
        // Only .r of the bead field is written and read.
        val bead = plain(ShaderLibrary().source("media/jb_wet_bead.frag"))
        assertTrue(bead.contains("o_bead = vec4("), "the bead pass writes its field as one value in .r")
        val flux = plain(ShaderLibrary().source("media/jb_wet_flux.frag"))
        assertTrue(Regex("""jb_bilinearLS(Far)?\(u_bead,[^;]*\)\.r""").findAll(flux).count() == 2, "the flow pass reads the bead field's .r only")
        assertEquals(GL_R16F, MediaLayerEngine.BEAD_FORMAT, "the bead field should be one half-float channel")
    }
}

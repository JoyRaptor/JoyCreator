package cc.joycreator.joybrush.core.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What one pass of a pencil looks like from a little way off, for a plain line that stands in for it while a held shape
 * moves (JB-2.11c): [wideMm] between the places where it is half as strong as in its middle, and [shown], the mean colour
 * there on the bare paper (sRGB, 0..1). Reckoned as the dry shaders lay it and the display shows it (jb_dry_dab.frag,
 * jb_media_apply.frag, jb_media_render.frag), for a pixel at each height of the paper's tooth; checked against the media
 * lab's drawn lines (joybrush/tools/standin_measure.js, StickMarkTest). A light coloured pencil is a thin film: purer and
 * brighter than its colour, not paler as graphite is.
 */
class StickMark(val wideMm: Double, val shown: DoubleArray) {
    companion object {
        /** The pen goes the way the barrel leans, or [crossing] it. [tilt] in radians over the stick's whole range; [rgb] and [paperRgb] sRGB, 0..1. */
        fun of(stick: Stick, rgb: DoubleArray, tilt: Double, pressure: Double, paper: MediaPaper, paperRgb: DoubleArray, crossing: Boolean = false): StickMark {
            val c = stickContact(stick, tilt, pressure, paper.toothMm) ?: return StickMark(0.0, paperRgb)
            val m = StickMaterial.of(stick)
            val zones = stick.tuning?.zones ?: Zones()
            val lut = paper.contactLut(m.lutPress)
            val t = paper.toothMm
            val piles = smoothstep(m.pileRangeLo, m.pileRangeHi, pressure)
            val depths = DoubleArray(HEIGHTS) { (1 - paper.heightAt((it + .5) / HEIGHTS)).pow(m.plateau) }
            val ink = stickInk(rgb, m.flakeR)
            val ground = DoubleArray(3) { linear(paperRgb[it]) }
            // Along: the way the pen goes. Side: across it, where the mark is as wide as it is.
            val a0 = if (crossing) -c.yMax else c.xMin; val a1 = if (crossing) c.yMax else c.xMax
            val s0 = if (crossing) c.xMin else -c.yMax; val s1 = if (crossing) c.xMax else c.yMax
            val slide = (a1 - a0) / ALONG
            val level = DoubleArray(ALONG)
            val lit = Array(ACROSS) { k ->
                val side = s0 + (k + .5) / ACROSS * (s1 - s0)
                for (i in 0 until ALONG) {
                    val at = a0 + (i + .5) * slide
                    level[i] = lut.levelAt(if (crossing) stickSqueeze(side, at, c, zones, stick.tuning) else stickSqueeze(at, side, c, zones, stick.tuning))
                }
                val sum = DoubleArray(3)
                for (d in depths) {
                    var work = 0.0; var dust = 0.0; var crush = 0.0
                    for (a in level) if (a > 0) {
                        val soft = m.leadSoft * min(a, 1.0) * t
                        work += t * (above((a - d - crush) * t, soft) / t).pow(m.transferExp) * slide * piles
                        crush = min(m.crushMax, crush + m.crushRate * above((a - d - crush - m.crushStart) * t, soft) * slide)
                        dust += m.dustRate * slide * min(a, 1.5) * (1 - .5 * smoothstep(.12, .7, d))
                    }
                    val pile = m.capMm * (1 - exp(-m.abrasion * work))
                    val laid = pile + min(dust, m.capMm - pile)
                    val cover = 1 - exp(-laid / (.18 * STICK_LOOK_CAP_MM))
                    for (i in 0..2) sum[i] += screen(if (ink.tinted) film(ink.k[i] * laid, ink.s[i] * laid, ground[i])
                        else ground[i] * (1 - cover) + ink.flakeR * cover) / HEIGHTS
                }
                sum
            }
            val strong = DoubleArray(ACROSS) { k -> sqrt((0..2).sumOf { (lit[k][it] - paperRgb[it]).pow(2) }) }
            val half = strong.max() / 2
            val from = strong.indexOfFirst { it > half }; val to = strong.indexOfLast { it > half }
            if (from < 0) return StickMark(0.0, paperRgb)
            val wide = (to - from + 1) * (s1 - s0) / ACROSS
            val quarter = (to - from + 1) / 4
            val middle = from + quarter..to - quarter
            return StickMark(hypot(wide, BLUR_MM), DoubleArray(3) { i -> middle.sumOf { lit[it][i] } / (to - from + 1 - 2 * quarter) })
        }

        private const val HEIGHTS = 8
        private const val ALONG = 16
        private const val ACROSS = 24
        /** The paint's own cells and the rubbing spread a thin line this much. */
        private const val BLUR_MM = .25

        /** A pigment film with [k] and [s] over [under], linear (jb_kmChannel). */
        private fun film(k: Double, s: Double, under: Double): Double {
            if (s < 1e-9) return under
            val a = 1 + k / s; val b = sqrt(a * a - 1); val x = b * s
            val c = if (x < 1e-4) 1 / s else b * (1 + exp(-2 * x)) / (1 - exp(-2 * x))
            return ((1 - under * (a - c)) / (a - under + c)).coerceIn(0.0, 1.0)
        }

        private fun linear(c: Double) = if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)

        /** Linear reflectance as the screen shows it. */
        private fun screen(v: Double) = if (v <= .0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - .055

        /** The mean of what lies above 0 of a bell round [mu], [sigma] wide (jb_expectPos). */
        private fun above(mu: Double, sigma: Double): Double {
            if (sigma < 1e-9) return max(0.0, mu)
            val z = mu / sigma; val d = exp(-z * z / 2) / sqrt(2 * PI)
            val t = 1 / (1 + .2316419 * abs(z))
            val tail = d * t * (.3193815 + t * (-.3565638 + t * (1.781478 + t * (-1.821256 + t * 1.330274))))
            return max(0.0, mu * (if (z > 0) 1 - tail else tail) + sigma * d)
        }
    }
}

package cc.joycreator.joybrush.core.media

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// Fluid media (watercolour, ink, the water riding thinned oil): the brush, its stroke → dab builder, and the
// simulation constants. Port of lab/media/js/wet.js; the water itself runs on the GPU (shaders/media/jb_wet_*).
// The brush exchanges water with the paper by wetness, one state per brush (no pickup-vs-reservoir split:
// patent guard, MEDIA_ENGINE_PLAN §1.2). The owner rated the watercolour S-tier.

private const val D2R = PI / 180

/** Simulation constants (sim seconds). Paper numbers scale them per paper (see [wetUniforms]). */
data class WetConstants(
    val dt: Double = 1.0 / 120, val substeps: Int = 4, val flow: Double = 30.0, val keep: Double = 0.9,
    val pinMm: Double = 0.22, val dampS: Double = 0.35, val minMm: Double = 0.002, val evap: Double = 0.003,
    val edgeEvap: Double = 4.0, val absorb: Double = 0.25, val capMm: Double = 0.08, val wick: Double = 5.0,
    val sDry: Double = 0.03, val settle: Double = 0.08, val lift: Double = 0.04, val stainCarry: Double = 0.12,
    val filmMm: Double = 0.12, val edgeDep: Double = 5.0, val mingle: Double = 12.0, val fullMm: Double = 0.4,
    // Running water on a tilted paper (drips):
    val runMmPerS: Double = 8.0, val runMm: Double = 0.3, val runHold: Double = 0.5, val runFilm: Double = 0.012,
    val runCohere: Double = 0.3, val runCoherent: Double = 1.0, val steerScale: Double = 1.0, val runHoldK: Double = 1.0,
    val quiet: Double = 0.01, val dripGap: Double = 4.0, val runSizing: Double = 0.45, val runPin: Double = 0.5,
    val runSteer: Double = 4.0, val runAlong: Double = 0.25, val beadMm: Double = 0.6,
    /**
     * The owner's watercolour A/B (2026-10-18): 1 = the pigment watercolour deposits adds no paint body (p0.a), so a pure
     * watercolour has no impasto relief and its flat look is its look. 0 (the default) = as always (0.0004 mm per unit).
     */
    val noBody: Double = 0.0,
    /**
     * Older water dries faster (2026-10-21): evaporation × (1 + [dryBoost]) once a pixel has stayed wet [dryAfter] sim seconds,
     * ramping in over [dryRamp]. Smooth and per pixel (its own wet age), never by tile, so a wash dries from its oldest part
     * as real paper does, and the wet area stays bounded instead of filling the drawing for minutes. 0 = as before.
     */
    val dryAfter: Double = 15.0, val dryRamp: Double = 15.0, val dryBoost: Double = 8.0,
)

/** How wet the brush is, tapped up and down like Expresii's water drop and napkin (owner, 2026-10-07). */
data class Wetness(val name: String, val load: Double, val flow: Double)

val WETNESS: List<Wetness> = listOf(
    Wetness("dry", 0.15, 0.6),
    Wetness("damp", 0.4, 0.8),
    Wetness("wet", 0.8, 1.0),
    Wetness("loaded", 1.0, 1.25),
    Wetness("runny", 1.35, 1.7),
)

/** Thinner in oil paint: [water] is the WETNESS index of the water stroke riding along (null = neat). */
data class Thinner(val name: String, val water: Int?, val body: Double)

val THINNER: List<Thinner> = listOf(
    Thinner("neat", null, 1.0),
    Thinner("thinned", 1, 0.8),
    Thinner("watery", 2, 0.6),
    Thinner("runny", 4, 0.4),
)

/** A watercolour brush. Its field names are brush-file words (brush version 8, `media.wet`): rename none of them. */
@Serializable data class WetBrush(
    val bellyMm: Double, val tipMm: Double, val waterPerMm: Double, val capacityMm3: Double, val load: Double,
    val gran: Double, val stain: Double, val beadMm: Double, val liftMm: Double, val dwellMmPerS: Double,
    val allround: Boolean = false, val clear: Boolean = false,
)

object WetBrushes {
    val ALL: Map<String, WetBrush> = linkedMapOf(
        "All-round" to WetBrush(4.5, 0.06, 0.09, 150.0, 0.95, 1.0, 0.3, 2.5, 3.0, 1.5, allround = true),
        "Round" to WetBrush(3.0, 0.3, 0.09, 120.0, 0.95, 1.0, 0.3, 2.5, 3.0, 1.5),
        "Wash" to WetBrush(6.0, 2.0, 0.1, 260.0, 1.0, 1.0, 0.3, 3.0, 4.0, 2.0),
        "Dry brush" to WetBrush(3.5, 0.8, 0.05, 90.0, 0.22, 1.0, 0.3, 0.0, 0.0, 0.3),
        "Water" to WetBrush(4.0, 0.6, 0.1, 120.0, 1.0, 1.0, 0.0, 2.5, 3.0, 1.5, clear = true),
        "Thirsty" to WetBrush(3.0, 0.6, 0.05, 90.0, 0.08, 1.0, 0.0, 0.0, 0.0, 0.5, clear = true),
        // The curated set (brush lane, 2026-11-13, the owner: "produce some other brush presets ... by fiddling with all the
        // knobs"): made from the existing knobs only, each for one job. Twins of lab/media/js/wet.js.
        // A thin, staining tint that lies flat and stays put: layer colour over dried work without lifting it.
        "Glaze" to WetBrush(7.0, 2.5, 0.07, 220.0, 0.3, 0.0, 0.95, 1.0, 0.5, 0.5),
        // A big wash whose pigment settles into the paper's dips: skies, stone, rust.
        "Granulating wash" to WetBrush(7.5, 2.0, 0.11, 320.0, 1.0, 2.0, 0.1, 3.5, 4.0, 2.0),
        // A soaking brush: far more water than pigment, so it floods, creeps and leaves back-runs in a damp wash.
        "Bloom" to WetBrush(5.0, 1.0, 0.28, 400.0, 0.5, 0.6, 0.05, 5.5, 6.0, 4.0),
        // A long thin liner that carries its load a long way: branches, rigging, grass, signatures.
        "Rigger" to WetBrush(1.3, 0.04, 0.03, 70.0, 1.0, 0.3, 0.5, 0.4, 0.3, 0.4, allround = true),
        // The biggest, softest brush: wets or tints a whole area in a pass, with a soft uneven edge.
        "Mop" to WetBrush(11.0, 3.0, 0.14, 400.0, 0.7, 1.0, 0.2, 4.0, 5.0, 2.5),
        // A small damp clear brush: touch a wet edge to feather it, or a dry one to wake it up and lose it.
        "Edge softener" to WetBrush(2.2, 0.4, 0.045, 60.0, 0.5, 1.0, 0.0, 0.5, 0.3, 0.6, clear = true),
        // The owner's wish list (P033, 12-09; Infinite Painter's names), from the existing knobs only.
        // A pale, very watery tint: much water, little pigment, a soft first layer that stays light.
        "Light wash" to WetBrush(6.5, 2.0, 0.12, 280.0, 0.35, 0.8, 0.2, 3.0, 4.0, 2.0),
        // A big clear brush that soaks the paper: wet an area first, then drop colour into it to spread.
        "Wet paper" to WetBrush(9.0, 3.0, 0.2, 400.0, 1.0, 1.0, 0.0, 5.0, 5.0, 3.0, clear = true),
        // Soft wet wash on a strongly grained sheet (Krita's wet textured soft, P033 12-10): the pigment settles in the tooth.
        "Wet textured soft" to WetBrush(7.0, 2.5, 0.16, 320.0, 0.6, 1.0, 0.4, 4.0, 3.0, 2.5),
    )
}

/** A transparent paint: absorption K per channel and scattering S, per mm of water. */
class WetPaint(val k: DoubleArray, val s: Double)

private fun srgbToLinear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

/** The colour a full-strength wash dries to on white → a transparent paint (Beer–Lambert, a little scattering). */
fun paintFromColor(rgb: DoubleArray, strength: Double = 1.0): WetPaint {
    val k = DoubleArray(3) { -ln(max(srgbToLinear(rgb[it]), 0.015)) / 2 }
    val refMm = 0.4
    val meanK = (k[0] + k[1] + k[2]) / 3
    return WetPaint(DoubleArray(3) { k[it] * strength / refMm }, 0.04 * meanK * strength / refMm)
}

/** Paper tilt → the slope gravity pulls along: sin(tiltDeg) toward [dir] (unit, doc space, downhill). */
fun tiltSlope(tiltDeg: Double, dirX: Double, dirY: Double): DoubleArray {
    val s = sin(min(90.0, max(0.0, tiltDeg)) * D2R)
    return doubleArrayOf(dirX * s, dirY * s)
}

/** The wet passes' uniforms that depend on the paper and the constants (names as in the shaders). */
fun wetUniforms(paper: MediaPaper, w: WetConstants = WetConstants()): Map<String, Double> {
    val sizing = paper.sizing
    return linkedMapOf(
        "u_dt" to w.dt, "u_flow" to w.flow, "u_keep" to w.keep, "u_pinMm" to w.pinMm * (0.4 + sizing),
        "u_dampS" to w.dampS, "u_minMm" to w.minMm, "u_evap" to w.evap, "u_edgeEvap" to w.edgeEvap,
        "u_absorb" to w.absorb * paper.absorbency * 2 * (1 - 0.95 * sizing),
        "u_capMm" to w.capMm * paper.capacity * 2, "u_wick" to min(0.24 / w.dt, w.wick * paper.wickSpeed * 2),
        "u_sDry" to w.sDry, "u_settle" to w.settle, "u_lift" to w.lift, "u_stainCarry" to w.stainCarry,
        "u_toothMm" to paper.toothMm,
        "u_runMmPerS" to w.runMmPerS, "u_runMm" to w.runMm, "u_runHoldMm" to w.runHold * paper.toothMm,
        "u_runFilmMm" to w.runFilm, "u_runPin" to w.runPin, "u_runSizing" to w.runSizing, "u_dripGapMm" to w.dripGap,
        "u_quietMm" to w.quiet, "u_runHoldK" to w.runHoldK, "u_runCoherent" to w.runCoherent, "u_runCohere" to w.runCohere,
        "u_steerScale" to w.steerScale, "u_runSteer" to w.runSteer, "u_runAlong" to w.runAlong,
        "u_heightMean" to paper.heightMean, "u_fullMm" to w.fullMm, "u_filmMm" to w.filmMm, "u_edgeDep" to w.edgeDep,
        "u_mingle" to min(0.24 / w.dt, w.mingle), "u_noBody" to w.noBody,
        "u_dryAfterS" to w.dryAfter, "u_dryRampS" to w.dryRamp, "u_dryBoost" to w.dryBoost,
    )
}

/** The medium that runs out of thinned oil paint: as wide as the paint's footprint. */
fun thinnerBrush(paste: PasteBrush): WetBrush {
    val half = paste.widthMm / 2
    return WetBrush(
        bellyMm = half, tipMm = if (paste.allround) max(0.1, paste.tipHalfMm) else half * 0.55,
        waterPerMm = 0.09, capacityMm3 = 160.0, load = 0.9, gran = 0.6, stain = 0.25, beadMm = 1.5, liftMm = 2.5,
        dwellMmPerS = 1.2, allround = paste.allround,
    )
}

/** The water stroke riding along a thinned oil stroke (null when the paint is neat). */
fun thinnerStroke(paste: PasteBrush, color: DoubleArray, pxPerMm: Double, seed: Int, level: Int): WetStroke? {
    val t = THINNER.getOrNull(level) ?: return null
    val water = t.water ?: return null
    return WetStroke(thinnerBrush(paste), paintFromColor(color, 0.55 + 0.15 * level), pxPerMm, seed + 7919, WETNESS[water])
}

/** One wet stroke: samples in, wet dabs out (20 floats each, see jb_wet_dab.vert). */
class WetStroke(
    private val brush: WetBrush,
    paint: WetPaint,
    private val pxPerMm: Double,
    private val seed: Int = 1,
    wetness: Wetness? = null,
) {
    // Blotting the brush leaves the paint in it strong; dipping it thins it: strength ∝ (0.8 / load)^0.6.
    private val paint: WetPaint
    var water: Double = if (wetness != null) min(1.5, wetness.load) else brush.load   // 0..1+ of capacity
        private set
    private val flow = wetness?.flow ?: 1.0

    /**
     * How much of a take-back this brush refuses, 0..1 (jb_wet_dab.frag, a_i4.y). The exchange follows wetness, so a brush
     * crossing paper wetter than itself took water back, and the pigment in it: doubling back over its own fresh stroke,
     * a loaded brush erased what it had just laid (the owner, 2026-11-10: "painting and then erasing"). A brush that starts
     * loaded keeps nearly all of the wash where it is, however far it has run down since; the less it starts with (Dry brush,
     * a blotted brush), the more it lifts, and Thirsty lifts as it always did.
     */
    private val holdBack = (1 - lift.coerceIn(0.0, 1.0)) * ((water - 0.1) / 0.8).coerceIn(0.0, 1.0)
    private var travelled = 0.0
    private var last: MediaSample? = null
    private var dirX = 0.0
    private var dirY = 0.0
    private var hasDir = false
    private var carry = 0.0
    private var started = false
    private var beadTravel = 0.0
    private val out = DabCollector()

    init {
        val conc = if (wetness != null && !brush.clear) min(2.6, max(0.7, (0.8 / max(0.1, wetness.load)).pow(0.6))) else 1.0
        this.paint = if (brush.clear) WetPaint(DoubleArray(3), 0.0) else WetPaint(DoubleArray(3) { paint.k[it] * conc }, paint.s * conc)
    }

    fun add(s: MediaSample) {
        val prev = last
        last = s
        if (prev == null) return
        val dx = s.x - prev.x
        val dy = s.y - prev.y
        val len = hypot(dx, dy)
        if (len > 1e-6) {
            // The hairs swing round over about a millimetre and a half of travel, not per pen report.
            val tx = dx / len
            val ty = dy / len
            if (hasDir) {
                val k = 1 - exp(-(len / pxPerMm) / 1.5)
                val n = norm2(dirX + (tx - dirX) * k, dirY + (ty - dirY) * k)
                dirX = n[0]; dirY = n[1]
            } else { dirX = tx; dirY = ty; hasDir = true }
            travelled += len / pxPerMm
        }
        if (!hasDir) { dirX = cos(s.az); dirY = sin(s.az); hasDir = true }
        val b0 = halfWidth(prev)
        val b1 = halfWidth(s)
        val spacingPx = max(0.6, 0.22 * min(b0, b1) * pxPerMm)
        var pos = spacingPx - carry
        if (!started && s.p > 0.02) started = true
        if (len < 1e-6) {
            // A brush resting in place keeps bleeding water into the paper.
            emit(s, s, 0.0, brush.dwellMmPerS * max(0.0, (s.t - prev.t) / 1000))
            return
        }
        while (pos <= len) {
            emit(prev, s, pos / len, spacingPx / pxPerMm)
            pos += spacingPx
        }
        carry = len - (pos - spacingPx)
    }

    /** Lift: what is left hanging on the tip drops where the stroke ends; a slow lift leaves more. */
    fun finish() {
        val s = last ?: return
        if (!started) return
        emit(s, s, 0.0, brush.liftMm * water * water)
    }

    private fun halfWidth(s: MediaSample): Double {
        val p = max(0.0, min(1.0, s.p))
        val t = min(1.0, s.tilt / (60 * D2R))
        return (brush.tipMm + (brush.bellyMm - brush.tipMm) * p.pow(if (brush.allround) 1.6 else 0.75)) * (1 + 0.35 * t)
    }

    private fun emit(a: MediaSample, b: MediaSample, w: Double, slideIn: Double) {
        // The bead hanging at a loaded tip comes off over the first few millimetres: the stroke starts in a pool.
        beadTravel += slideIn
        val beadLen = 3.0
        val slideMm = slideIn * (1 + (brush.beadMm / beadLen) * water * exp(-beadTravel / beadLen))
        fun l(x: Double, y: Double) = x + (y - x) * w
        val sp = l(a.p, b.p)
        if (sp <= 0.002) return
        val s = MediaSample(l(a.x, b.x), l(a.y, b.y), sp, l(a.tilt, b.tilt), 0.0, 0.0)
        val half = halfWidth(s)
        // A round puddle on touchdown; the footprint only stretches along the drag once the brush is moving.
        val along = half * (1 + (0.25 + 0.6 * min(1.0, s.tilt / (60 * D2R))) * smoothstep(0.0, 3.0, travelled))
        val dryness = 1 - smoothstep(0.05, 0.45, water)
        val wet = water
        val inst = doubleArrayOf(
            s.x, s.y, dirX, dirY,
            along, half, brush.waterPerMm * flow, wet,
            paint.k[0], paint.k[1], paint.k[2], paint.s,
            slideMm, dryness, 1 - brush.stain, seed.toDouble(),
            0.0, holdBack, 0.0, 0.0,
        )
        // Water leaves the brush roughly in proportion to what it lays down on dry paper.
        val area = PI * along * half * 0.6
        val given = brush.waterPerMm * flow * slideMm * wet * area * (1 - 0.5 * dryness)
        water = max(0.0, water - given / brush.capacityMm3)
        val r = (along + 0.1) * pxPerMm + 2
        out.push(inst, doubleArrayOf(s.x - r, s.y - r, s.x + r, s.y + r))
    }

    fun take(): DabBatch = out.take()

    companion object {
        /** What a fully loaded brush refuses of a take-back: nearly all. */
        const val HOLD_BACK_LOADED = 0.97
        /**
         * How much of a wash a loaded brush lifts when it goes back over it, 0..1 (the owner, 2026-11-11: with none it no
         * longer felt like paint; "a little bit of lifting ... just not as extreme as before"). 1 = as before 11-10, when
         * doubling back erased; 1 - [HOLD_BACK_LOADED] = next to none (the lab's number, and the tests'). The app sets it
         * from the more menu's "Wash lifts" row; the next stroke takes it.
         */
        var lift = 1 - HOLD_BACK_LOADED
    }
}

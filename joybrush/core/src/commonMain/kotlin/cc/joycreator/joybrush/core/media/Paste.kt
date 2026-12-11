package cc.joycreator.joybrush.core.media

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// Paste media (oil, palette knives, scraper): brushes, opaque paint, and the stroke → step builder. Port of
// lab/media/js/paste.js; the paint trade runs on the GPU (shaders/media/jb_paste_dab.frag on the canvas,
// jb_paste_brush.frag on the brush's 32×8 cells) from the same rules on both sides.

const val PASTE_LANES = 32
const val PASTE_DEPTH = 8

/** How a blade's edge lies (the owner's Edge toggle): along the pen's lean, across the stroke, along the stroke. */
@Serializable enum class EdgeMode(val id: String, val label: String) {
    @SerialName("pen") PEN("pen", "pen angle"), @SerialName("across") ACROSS("across", "across stroke"),
    @SerialName("along") ALONG("along", "along stroke");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** What pressure means for a loaded blade: more paint comes off (LOAD), or it digs deeper (DEPTH). */
@Serializable enum class PressMode(val id: String) {
    @SerialName("load") LOAD("load"), @SerialName("depth") DEPTH("depth");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/**
 * How a hair brush (and the trowel knife) starts and stops (owner, 2026-10-23: "they start and stop like a razor-cut perfect
 * line"). BRUSH: a loaded brush lands with a blob, its hairs are not one length, and lifting off it runs dry and breaks into
 * streaks. CUT: the clean ends before, kept so he can compare. A brush that says nothing paints BRUSH; a build before this
 * one ignores the word and paints CUT, which is what a CUT brush asks for, so the word needs no brush version.
 */
@Serializable enum class EndsMode(val id: String, val label: String) {
    @SerialName("brush") BRUSH("brush", "loaded brush"), @SerialName("cut") CUT("cut", "clean cut");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/**
 * How a hair brush (and the trowel knife) goes round a sharp turn (owner, 2026-10-31: "an awkward scoop or cul-de-sac").
 * FOLLOW: dragged like a string, its tail stays on the path drawn ([PasteTrail]), so it folds under the pen. SWING: the whole
 * body swings round the pen point, as before, kept so he can compare. A brush that says nothing paints FOLLOW.
 */
@Serializable enum class TurnMode(val id: String, val label: String) {
    @SerialName("follow") FOLLOW("follow", "folds under"), @SerialName("swing") SWING("swing", "swings round");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** What part of a loaded knife touches: its thin edge, or its flat face. */
@Serializable enum class FaceMode(val id: String) {
    @SerialName("edge") EDGE("edge"), @SerialName("flat") FLAT("flat");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/**
 * A paste brush. shape: 0 round, 1 flat, 2 knife, 3 scraper. Lengths in mm. thickMm = layer a full brush leaves;
 * loadLenMm = how far a full load lays a full layer. Nullable fields are "not set" in the lab table (the engine's
 * defaults apply). A [trowel] is the v6/v7 knife (Palette knife 1); a [blade] is the rigid-edge model. The field names
 * are brush-file words (brush version 8, `media.paste`): rename none of them.
 */
@Serializable data class PasteBrush(
    val shape: Int,
    /** The hops times this: how far past its shipped size the brush was grown ([MediaSpec.scaled]); 1 at or below it. */
    val stepScale: Double = 1.0,
    val widthMm: Double = 0.0, val lenMm: Double = 0.0, val thickMm: Double = 0.0,
    val scrape: Double = 0.0, val hairDepth: Double = 0.0, val ridge: Double = 0.0, val rate: Double = 1.0,
    val mix: Double = 0.0, val swap: Double = 0.6, val loadLenMm: Double = 1.0, val wick: Double = 0.0,
    val bow: Double = 0.0, val lump: Double = 0.0, val rigid: Double = 0.0,
    val allround: Boolean = false, val tipHalfMm: Double = 0.0, val thinMm: Double = 0.0,
    val fingers: Double? = null, val rag: Double? = null, val arc: Double? = null, val sparse: Double? = null,
    val trowel: Boolean = false, val fillDips: Double? = null,
    val blade: Boolean = false, val orient: EdgeMode = EdgeMode.PEN, val press: PressMode? = null,
    val face: FaceMode? = null, val edgeHalfMm: Double? = null, val edgeMinMm: Double = 0.0,
    val acrossMaxMm: Double = 0.0, val riseMaxMm: Double? = null, val bladeLenMm: Double = 0.0,
    val bladeHalfMm: Double = 0.0, val bladeHmax: Double = 0.0, val bead: Double = 0.0, val bladeCap: Double = 0.0,
    /** How far a blade travels to settle into a new pressure, tilt or lean; 0 takes each pen report raw, as before 2026-10-31. */
    val bladeEaseMm: Double = 2.5,
    val film: Double? = null, val clean: Boolean = false, val pressIn: Double? = null,
    /**
     * 0..1, blades (the owner, 2026-11-11: crossings "like sticks, no glop"): how soft the blade's passage is
     * (jb_paste.glsl u_bladeSoft): a rounded underside, sides that fade in, thick paint ridden down over a stretch and wet
     * paint dragged along. 0 = the flat plate, as before. An older build ignores the word.
     */
    val soft: Double = 0.0,
    /**
     * A blade held like a real knife (Palette knife 3; the owner, 2026-11-11; tasks/jobs/OIL-KNIFE_real_knife_and_glop.md):
     * TILT picks what touches (upright the tip's corner, half way the straight edge, laid flat the whole face), PRESSURE is
     * how hard it bears (light: its paint catches the high spots and breaks; hard: it presses thin and digs), and pushed
     * point first it scrapes instead of laying. [rollLump]: how lumpy its roll of paint is (jb_paste.glsl u_bladeLump).
     */
    val hand: Boolean = false, val rollLump: Double = 0.0,
    /**
     * 0..1, hair brushes (the owner, 2026-11-11: "a little bit uniform and rake-like", "a lack of size variance"): the hair
     * runs bunch unevenly and come and go along the stroke (jb_paste.glsl u_hairVary), and a flat brush leaned sideways to
     * its travel rolls onto its corner and paints narrower. 0 = as before.
     */
    val vary: Double = 0.0,
    /**
     * 0..1, hair brushes and the trowel (the owner, 2026-11-11: crossing wet paint left hard lines "like sticks"; "if thick
     * the paint would be pulled as something went across"): the colour of the wet paint under the brush goes along with it
     * (jb_paste_dab.frag u_pull), so what a stroke crosses trails into it and out the far side. Its thickness stays where
     * it lies, so ridges are kept. 0 = as before: the canvas paint only trades with the brush where it lies. 0.7 on
     * All-round, Oil flat and Oil round since 2026-11-13 (lab sheets oilover and oildirty; within 6 % a step on the Note 9).
     * Only [pullNow] reaches the shader.
     */
    val pull: Double = 0.0,
    /**
     * 0..1, hair brushes long enough to pull (OIL-KNIFE ledger E2; the owner, 2026-11-11: "if thick the paint would be pulled
     * as something went across"): wet paint standing above the brush's underside is pushed, not only picked up. A share goes
     * ahead with the brush, so a bow wave runs in front and is left as a heap where the brush stops, and near the sides it is
     * squeezed outward into a ridge along each flank (jb_paste_dab.frag u_heap). Thin paint, and strokes on bare canvas, are
     * untouched. 0 = as before, to the bit. 1 on the brushes that pull since 2026-12-04 (lab check tools/oil_heap_check.js).
     * Only [heapNow] reaches the shader.
     */
    val heap: Double = 0.0,
    /**
     * 0..1, hair brushes only (the owner, 2026-11-14: "oil brushes have no taper setting, they need one"): how far the
     * stroke narrows and thins at its start and wherever the pen eases off. The start eases in over [taper] x 2.5 brush
     * widths of travel; the rest follows the lift the ends code already tracks (pressure falling below the press last
     * held, recovering over about 12 mm), so a lifted pen tapers, a hand easing off mid-stroke narrows there, and a stroke
     * that stops pressed hard does not. At 1 an end is 15 % of the width. 0 = as before, to the bit.
     */
    val taper: Double = 0.0,
    val ends: EndsMode? = null,
    val turns: TurnMode? = null,
    /**
     * 0..1 (owner, 2026-10-23: new colour over old paint): pressed lightly, the loaded brush rides on wet paint and lays an
     * opaque coat on top (jb_paste.glsl u_cover). 0 = as before. Like [ends], an older build ignores the word.
     */
    val cover: Double = 0.0,
    /** 0..1 (the dirty brush): the hairs that touch hold little and the belly feeds them, so picked-up colour is laid back
     *  within a few centimetres (u_carry; the loading tray fills to [pasteRowShare]). 0 = as before. */
    val carry: Double = 0.0,
    /**
     * 0..1 (owner, 2026-10-27: "direction and tilt force play a pretty sophisticated cross-interaction"): how unevenly the
     * hairs press across the brush. The side the pen leans toward presses hardest, so it picks up and lays down the most;
     * a flat brush presses hardest in its middle; on a curve the outside presses hardest and paint piles up there
     * (jb_paste.glsl u_force, u_lean, u_curve). 0 = every hair at the pen's pressure, as before.
     */
    val force: Double = 0.0,
) {

    /**
     * [pull] as the engine uses it: none on a blade, none on the trowel (17 % a step on the Note 9 and its look unjudged),
     * and none where the hairs are shorter than [PasteBrushes.PULL_MIN_LEN_MM]: in a burst a hop stretches to 12 % of the brush's width
     * ([PasteSpacing.behind]), and on the Fan blender (14 mm wide, 2.5 mm of hair) that is most of the hair's length, so each
     * hop pulled its own patch and a fast stroke left a row of beads (Note 9, 2026-11-13). Longer hairs overlap many times.
     */
    val pullNow: Double get() = if (blade || trowel || lenMm < PasteBrushes.PULL_MIN_LEN_MM) 0.0 else pull
    /** [heap] as the shader gets it: the brushes that pull only (never a blade, the trowel or the Fan blender). */
    val heapNow: Double get() = if (blade || trowel || lenMm < PasteBrushes.PULL_MIN_LEN_MM) 0.0 else heap

    /** Whether this brush paints a loaded brush's ends ([EndsMode]); a rigid blade keeps its sharp edge. */
    val loadedEnds: Boolean get() = !blade && ends != EndsMode.CUT
}

object PasteBrushes {
    /** Hairs shorter than this (mm) do not pull wet paint along ([PasteBrush.pullNow]). */
    const val PULL_MIN_LEN_MM = 4.0

    val ALL: Map<String, PasteBrush> = linkedMapOf(
        // The all-rounder: from a hairline tip to a full belly on pressure and tilt, like the pencil.
        "All-round" to PasteBrush(shape = 0, allround = true, tipHalfMm = 0.08, widthMm = 6.0, lenMm = 8.0, thickMm = 0.45,
            thinMm = 0.04, scrape = 0.4, hairDepth = 0.2, ridge = 0.25, rate = 2.4, mix = 0.12, swap = 0.5, loadLenMm = 160.0,
            wick = 0.003, bow = 0.35, lump = 0.08, rigid = 0.0, fingers = 0.0, rag = 0.35, vary = 1.0, pull = 0.7, heap = 1.0),
        "Oil flat" to PasteBrush(shape = 1, widthMm = 7.0, lenMm = 6.0, thickMm = 0.6, scrape = 0.5, hairDepth = 0.4, ridge = 0.5,
            rate = 2.5, mix = 0.12, swap = 0.7, loadLenMm = 140.0, wick = 0.003, bow = 0.6, lump = 0.2, rigid = 0.0, fingers = 1.0, force = 0.7, vary = 1.0, pull = 0.7, heap = 1.0),
        "Oil round" to PasteBrush(shape = 0, widthMm = 4.5, lenMm = 7.0, thickMm = 0.5, scrape = 0.5, hairDepth = 0.35, ridge = 0.35,
            rate = 2.2, mix = 0.12, swap = 0.6, loadLenMm = 120.0, wick = 0.003, bow = 0.5, lump = 0.12, rigid = 0.0, fingers = 0.4, vary = 1.0, pull = 0.7, heap = 1.0),
        // A fan: hair tips on an arc, spread apart; it feathers and blends rather than lays paint.
        "Fan blender" to PasteBrush(shape = 1, widthMm = 14.0, lenMm = 2.5, thickMm = 0.1, scrape = 0.3, hairDepth = 0.95, ridge = 0.0,
            rate = 1.2, mix = 0.45, swap = 0.3, loadLenMm = 60.0, wick = 0.002, bow = 0.1, lump = 0.0, rigid = 0.0, fingers = 0.5,
            arc = 0.55, sparse = 0.6, force = 0.7, vary = 1.0),
        // The trowel knife of v6/v7, back by the owner's request (2026-10-07: "the old one had excellent texture").
        "Palette knife 1" to PasteBrush(shape = 2, trowel = true, widthMm = 9.0, lenMm = 13.0, thickMm = 1.1, scrape = 0.99,
            hairDepth = 0.0, ridge = 1.0, rate = 4.0, mix = 0.2, swap = 0.5, loadLenMm = 70.0, wick = 0.0, bow = 0.9, lump = 0.25,
            rigid = 1.0, fillDips = 1.0),
        // Knife v3 (owner's spec, 2026-10-07): lean sets the edge, tilt the size and taper, pressure the paint load.
        "Palette knife 2" to PasteBrush(shape = 2, blade = true, orient = EdgeMode.PEN, press = PressMode.LOAD, face = FaceMode.EDGE,
            edgeHalfMm = 0.6, edgeMinMm = 3.0, acrossMaxMm = 16.0, riseMaxMm = 0.9, bladeLenMm = 22.0, bladeHalfMm = 4.5,
            bladeHmax = 0.9, bead = 0.35, bladeCap = 20.0, thickMm = 1.1, rate = 4.0, loadLenMm = 70.0, mix = 0.2, swap = 0.0,
            scrape = 0.0, hairDepth = 0.0, ridge = 0.0, wick = 0.0, bow = 0.0, lump = 0.25, rigid = 1.0, soft = 1.0),
        // Knife 3 (the owner, 2026-11-11): one knife that lays, breaks, cuts and carves by how it is held ([PasteBrush.hand]).
        "Palette knife 3" to PasteBrush(shape = 2, blade = true, hand = true, orient = EdgeMode.PEN, press = PressMode.LOAD, face = FaceMode.EDGE,
            edgeHalfMm = 0.4, edgeMinMm = 1.5, acrossMaxMm = 16.0, riseMaxMm = 0.9, bladeLenMm = 24.0, bladeHalfMm = 6.0,
            bladeHmax = 0.9, bead = 0.35, bladeCap = 20.0, thickMm = 1.1, rate = 4.0, loadLenMm = 70.0, mix = 0.2, swap = 0.0,
            scrape = 0.0, hairDepth = 0.0, ridge = 0.0, wick = 0.0, bow = 0.0, lump = 0.25, rigid = 1.0, soft = 1.0, rollLump = 0.8),
        // An empty knife with a thin edge: Palette knife 2's rules, but it scrapes paint OFF; pressure is how deep.
        "Scraper" to PasteBrush(shape = 3, blade = true, orient = EdgeMode.PEN, press = PressMode.DEPTH, edgeMinMm = 2.0,
            acrossMaxMm = 10.0, riseMaxMm = 0.6, bladeLenMm = 14.0, bladeHalfMm = 0.35, bladeHmax = 0.6, bead = 0.5, bladeCap = 3.0,
            film = 0.002, thickMm = 0.0, rate = 5.0, loadLenMm = 40.0, mix = 0.0, swap = 0.0, scrape = 0.0, hairDepth = 0.0,
            ridge = 0.0, wick = 0.0, bow = 0.0, lump = 0.0, rigid = 1.0, clean = true, soft = 1.0),
        // The curated set (brush lane, 2026-11-13): hair brushes made from the existing knobs only, each for one job.
        // Twins of lab/media/js/paste.js. They pull wet paint along as the four hair brushes above do.
        // A heavily loaded flat: thick ridged paint that stands up and covers what is under it. Coat 1.1 mm since 12-10 (was 1.3):
        // at 1.3 its underside rode above the wet paint it crossed, so nothing heaped ahead (OIL-b; oil_heap_check.js 1.09 -> 1.27).
        "Impasto flat" to PasteBrush(shape = 1, widthMm = 8.0, lenMm = 6.0, thickMm = 1.1, scrape = 0.25, hairDepth = 0.35, ridge = 0.9, rate = 3.2, mix = 0.06, swap = 0.3, loadLenMm = 220.0, wick = 0.003, bow = 0.7, lump = 0.45, rigid = 0.0, fingers = 0.6, force = 0.7, vary = 1.0, cover = 1.0, pull = 0.7, heap = 1.0),
        // The rounded flat: soft-cornered strokes between a round and a flat, for petals, faces and blending edges.
        "Filbert" to PasteBrush(shape = 0, widthMm = 7.0, lenMm = 5.0, thickMm = 0.5, scrape = 0.5, hairDepth = 0.4, ridge = 0.3, rate = 2.3, mix = 0.16, swap = 0.6, loadLenMm = 130.0, wick = 0.003, bow = 0.75, lump = 0.1, rigid = 0.0, fingers = 0.5, force = 0.5, vary = 1.0, pull = 0.7, heap = 1.0),
        // A long thin round with fluid paint: stems, whiskers, highlights and signatures over wet paint.
        "Oil liner" to PasteBrush(shape = 0, allround = true, tipHalfMm = 0.05, widthMm = 1.6, lenMm = 11.0, thickMm = 0.22, thinMm = 0.05, scrape = 0.2, hairDepth = 0.15, ridge = 0.15, rate = 2.6, mix = 0.05, swap = 0.25, loadLenMm = 300.0, wick = 0.003, bow = 0.2, lump = 0.0, rigid = 0.0, fingers = 0.0, rag = 0.2, vary = 0.0, cover = 0.8, pull = 0.7, heap = 1.0),
        // The owner's wish list (P033, 12-09; Infinite Painter's and Krita's names), from the existing knobs only.
        // A worn stiff flat with little paint: broken, scumbled strokes that let what is under them show through.
        "Old oil" to PasteBrush(shape = 1, widthMm = 6.0, lenMm = 4.0, thickMm = 0.35, scrape = 0.7, hairDepth = 0.7, ridge = 0.4, rate = 1.6, mix = 0.1, swap = 0.4, loadLenMm = 70.0, wick = 0.002, bow = 0.4, lump = 0.3, rigid = 0.0, fingers = 1.0, sparse = 0.35, force = 0.7, vary = 1.0, pull = 0.5, heap = 1.0),
        // A palette roller: a broad stiff band that rolls paint onto the paper's tops and skips its dips, in even flat bands.
        "Palette roller" to PasteBrush(shape = 1, widthMm = 16.0, lenMm = 3.0, thickMm = 0.6, scrape = 0.9, hairDepth = 0.0, ridge = 0.6, rate = 3.0, mix = 0.15, swap = 0.4, loadLenMm = 120.0, wick = 0.0, bow = 0.0, lump = 0.35, rigid = 1.0, fingers = 0.0),
        // Long soft wet bristles: they pick up and drag the wet paint under them, blending as they lay.
        "Wet bristles" to PasteBrush(shape = 0, widthMm = 6.0, lenMm = 9.0, thickMm = 0.4, scrape = 0.3, hairDepth = 0.5, ridge = 0.2, rate = 2.0, mix = 0.4, swap = 0.7, loadLenMm = 150.0, wick = 0.004, bow = 0.5, lump = 0.05, rigid = 0.0, fingers = 0.8, force = 0.5, vary = 1.0, pull = 0.9, heap = 1.0),
        // Wish list batch 3 (P033, 12-10), from the existing knobs only.
        // A heavily loaded thick paint (Krita's thickpaint): it covers, stands up and drags the colour under it along (P034).
        "Thick paint" to PasteBrush(shape = 1, widthMm = 7.0, lenMm = 6.0, thickMm = 1.0, scrape = 0.3, hairDepth = 0.4, ridge = 0.7, rate = 2.8, mix = 0.3, swap = 0.6, loadLenMm = 200.0, wick = 0.003, bow = 0.6, lump = 0.35, rigid = 0.0, fingers = 0.6, force = 0.6, vary = 1.0, cover = 0.5, pull = 0.8, heap = 1.0),
        // Thick, stiff, nearly dry paint (Krita's thick-dry): broken ridged strokes that skip over the paper's dips.
        "Thick dry" to PasteBrush(shape = 1, widthMm = 7.0, lenMm = 4.0, thickMm = 0.8, scrape = 0.6, hairDepth = 0.6, ridge = 0.8, rate = 1.2, mix = 0.05, swap = 0.2, loadLenMm = 60.0, wick = 0.0, bow = 0.5, lump = 0.5, rigid = 0.0, fingers = 1.0, sparse = 0.5, force = 0.8, vary = 1.0, pull = 0.2, heap = 1.0),
        // Wet bristles with splayed, uneven hairs: it blends the wet paint under it and leaves a rough edge.
        "Wet bristles rough" to PasteBrush(shape = 0, widthMm = 7.0, lenMm = 8.0, thickMm = 0.45, scrape = 0.5, hairDepth = 0.7, ridge = 0.35, rate = 2.0, mix = 0.35, swap = 0.6, loadLenMm = 120.0, wick = 0.003, bow = 0.4, lump = 0.2, rigid = 0.0, fingers = 1.0, sparse = 0.3, force = 0.7, vary = 1.0, pull = 0.8, heap = 1.0),
        // Lots of fluid paint on soft hair (Krita's wet paint plus): long smooth strokes that melt into the wet paint around them.
        "Wet paint plus" to PasteBrush(shape = 0, widthMm = 8.0, lenMm = 10.0, thickMm = 0.6, scrape = 0.2, hairDepth = 0.3, ridge = 0.25, rate = 2.4, mix = 0.5, swap = 0.8, loadLenMm = 250.0, wick = 0.005, bow = 0.6, lump = 0.05, rigid = 0.0, fingers = 0.6, force = 0.5, vary = 0.6, cover = 0.4, pull = 1.0, heap = 1.0),
        // A stiff lumpy daub (Krita's rock): craggy, ragged patches of paint for stone, bark and rough ground.
        "Rock" to PasteBrush(shape = 1, widthMm = 9.0, lenMm = 3.0, thickMm = 0.9, scrape = 0.8, hairDepth = 0.2, ridge = 1.0, rate = 2.0, mix = 0.1, swap = 0.3, loadLenMm = 90.0, wick = 0.0, bow = 0.2, lump = 0.8, rigid = 0.6, fingers = 0.3, rag = 0.6, sparse = 0.25, force = 0.8, vary = 1.0, heap = 1.0),
        // Short loaded dabs that run out quickly (Krita's texture impressionism): broken touches of colour side by side.
        "Impressionism" to PasteBrush(shape = 1, widthMm = 5.0, lenMm = 4.0, thickMm = 0.7, scrape = 0.4, hairDepth = 0.5, ridge = 0.6, rate = 2.5, mix = 0.12, swap = 0.4, loadLenMm = 40.0, wick = 0.002, bow = 0.6, lump = 0.3, rigid = 0.0, fingers = 0.7, force = 0.6, vary = 1.0, cover = 0.8, pull = 0.4, heap = 1.0),
    )
}

/** Opaque paint: the colour it covers with when thick. Strong scattering; K from the KM masstone. */
class OpaquePaint(val k: DoubleArray, val s: Double)

fun opaquePaint(rgb: DoubleArray): OpaquePaint {
    val s = 30.0   // per mm: 0.1 mm already hides most of what is under it
    val k = DoubleArray(3) {
        val c = rgb[it]
        val lin = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        val r = min(0.95, max(0.06, lin))   // real paints never reflect under ~6 % in any channel
        s * (1 - r) * (1 - r) / (2 * r)
    }
    return OpaquePaint(k, s)
}

/**
 * The share of a full cell ([cellCap]) the loading tray puts in depth row [j] (0 tip .. PASTE_DEPTH - 1 at the ferrule): the
 * belly a little fuller than the tip; with [carry] the touching hairs hold 0.06 and the belly near the ferrule most of the
 * load (jb_paste.glsl `jb_pasteProf`; lab paste.js `pasteRowShare`). Exactly the old factor at carry 0.
 */
fun pasteRowShare(j: Int, carry: Double = 0.0): Double {
    val base = 0.8 + 0.4 * j / (PASTE_DEPTH - 1)
    if (carry == 0.0) return base
    val d = (j + 0.5) / PASTE_DEPTH
    return base + ((0.06 + 5.6 * smoothstep(0.7, 1.0, d)) - base) * carry
}

fun cellCap(brush: PasteBrush): Double =
    if (brush.blade) brush.bladeCap else brush.thickMm * brush.rate * brush.loadLenMm / brush.lenMm

/** v8's blade angle from the tilt fraction (an S-curve; kept for the record and the lab's tests). */
fun bladeTan(t: Double): Double = tan(75 * PI / 180 * (1 - min(1.0, max(0.0, t))).pow(3))

/** One step of a paste brush, in the units jb_paste*.frag read (doc px for x/y, mm for sizes). */
data class PasteStep(
    val x: Double, val y: Double,
    val wDirX: Double, val wDirY: Double, val lDirX: Double, val lDirY: Double,
    val halfW: Double, val len: Double, val lenMax: Double, val pressure: Double, val slideMm: Double,
    val fingers: Double? = null, val thick: Double? = null,
    // Blades only:
    val bladeDirX: Double = 1.0, val bladeDirY: Double = 0.0, val bladeLen: Double? = null, val bladeHalf: Double? = null,
    val travelX: Double = 1.0, val travelY: Double = 0.0, val bladeH0: Double? = null, val bladeTan: Double? = null,
    val pressK: Double? = null, val loadMode: Boolean = false,
    /** Blades: how much of its paint the blade lets go this step, 0..1 (jb_paste.glsl u_bladeLay; [PasteBrush.hand]). */
    val lay: Double = 1.0,
    /** Blades with [PasteBrush.soft]: how far the wet paint under the blade goes along with it, as a share of its travel (u_bladeDrag). */
    val drag: Double = 0.5,
    // Hair brushes and the trowel: how far the pen has eased off its press (0..1), and 1 at touchdown fading to 0 over about
    // the brush's width of travel (jb_paste.glsl u_lift, u_land; read only with [PasteBrush.loadedEnds]).
    val lift: Double = 0.0, val land: Double = 0.0,
    // Hair brushes with [PasteBrush.force]: which side of the brush presses harder, along +w (-1..1). [lean]: the side the
    // pen leans toward, by how far it is tilted. [curve]: the outside of the curve the stroke is bending round.
    val lean: Double = 0.0, val curve: Double = 0.0,
    // Heaping hair brushes ([PasteHeap]): > 0 on the step that draws the heap, for this many steps (this one and those since
    // the last), which slid [heapSlideMm] together. 0 = no heap on this step (jb_paste_dab.frag drawn without JB_PASTE_HEAP).
    val heapSteps: Int = 0, val heapSlideMm: Double = 0.0,
)

/**
 * A paste stroke: samples in, steps out. [layerScale] = layer px per doc px of the layer painted (a zoomed vector
 * view is > 1); steps stay finer than one LAYER pixel so no step shows as an edge at any zoom.
 */
class PasteStroke(
    private val brush: PasteBrush,
    private val pxPerMm: Double,
    private val layerScale: Double = 1.0,
    edge: EdgeMode? = null,
    press: PressMode? = null,
    face: FaceMode? = null,
    body: Double = 1.0,
) {
    val edge: EdgeMode = edge ?: brush.orient
    val press: PressMode = if (brush.clean) PressMode.DEPTH else press ?: brush.press ?: PressMode.LOAD
    val face: FaceMode = if (brush.edgeHalfMm != null) face ?: brush.face ?: FaceMode.EDGE else FaceMode.FLAT
    /** Thinned paint lays a thinner body (THINNER in Wet.kt). */
    var body: Double = body
    private val half: Double = if (this.face == FaceMode.EDGE && brush.edgeHalfMm != null) brush.edgeHalfMm else brush.bladeHalfMm
    private val steps = ArrayList<PasteStep>()
    private var last: MediaSample? = null
    private var dirX = 0.0
    private var dirY = 0.0
    private var hasDir = false
    private var carry = 0.0
    private var travelled = 0.0   // mm since touchdown: the hairs can only trail over the path already drawn
    private var lastStepT = 0.0
    private var peak = 0.0        // the pressure the brush was last pressed to (relaxing over ~12 mm): lifting off is easing below it
    private var bend = 0.0        // signed turn of the hairs' line, radians per mm, smoothed over a few mm (+ = toward +w)
    private val heap = if (brush.heapNow > 0.0) PasteHeapCadence() else null   // which steps draw the heap ([PasteHeap])

    /**
     * The hops times this (1 = the shipped 0.3 mm). A phone that falls behind the pen widens them, up to 2x ([PasteSpacing]) but only where the stroke runs straight, each
     * hop sliding as far, so a millimetre of stroke still trades the same paint in fewer steps. Steps cost the same however
     * far apart, so a slow frame meant more of them in the next frame, and slower still: on the Note 9 an oil stroke that
     * fell behind stayed 2-3x behind (2026-10-20).
     */
    var spacing = 1.0
        set(v) { field = v.coerceIn(1.0, PasteSpacing.MAX) }
    private var bladeHeld = false
    private var bladeP = 0.0
    private var bladeTilt = 0.0
    private var bladeAz = 0.0
    private val follows = !brush.blade && brush.turns != TurnMode.SWING
    private val trail = PasteTrail()
    private val tail = DoubleArray(2)

    fun add(s: MediaSample) {
        val prev = last
        last = s
        val b = brush
        if (prev == null) { lastStepT = s.t; return }
        val dx = s.x - prev.x
        val dy = s.y - prev.y
        val len = hypot(dx, dy)
        // Where the pen leaves the line the brush is lying along (a curve, a turn) the hops stay fine: wide hops showed there
        // as scallops of the round brush's hair stamps (Note 9, 2026-10-21); on the straight they did not show.
        val turning = hasDir && len > 1e-6 && (dirX * dx + dirY * dy) / len < TURN_COS
        if (follows) {
            // The steps themselves steer it ([followPath]); until the first one has a tail to lie along, it lies along the first move.
            if (len < 1e-6 && b.trowel) return
            if (!hasDir && len > 1e-6) { dirX = dx / len; dirY = dy / len; hasDir = true }
        } else if (b.trowel) {
            // The trowel knife steers as it did in v6/v7: it turns with each report and only lays paint as it moves.
            if (len < 1e-6) return
            val tx = dx / len
            val ty = dy / len
            if (hasDir) { val n = norm2(dirX * 0.6 + tx * 0.4, dirY * 0.6 + ty * 0.4); dirX = n[0]; dirY = n[1] }
            else { dirX = tx; dirY = ty; hasDir = true }
        } else if (len > 1e-6) {
            // The hairs swing round over about 1.5 mm of travel, not per pen report.
            val tx = dx / len
            val ty = dy / len
            if (hasDir) {
                val k = 1 - exp(-(len / pxPerMm) / 1.5)
                val n = norm2(dirX * (1 - k) + tx * k, dirY * (1 - k) + ty * k)
                steer(n[0], n[1], len / pxPerMm)
            } else { dirX = tx; dirY = ty; hasDir = true }
        }
        // Small hops: a thin blade edge needs hops finer than its width at any size (else a zip of ribs), so its reach is the
        // edge, not the 16 mm it spreads to: measured from that, Knife 2 hopped 3 mm and stepped (the owner, 2026-10-31).
        // A brush grown past its shipped size steps with the root of its size, and a burst stretches to 12 % of its width: wider
        // showed as a sawtooth edge and bands across big strokes (the owner's oil, 2026-10-31). At 0.3 mm a
        // 256 px oil round overlapped itself 98 % and took 0.8 s a frame on the Note 9 (2026-10-31).
        val baseMm = if (b.blade) min(0.3, 0.6 * half * 0.35) else 0.3 * b.stepScale
        // MED-c (12-11): a blade that falls behind may stretch its hops to a fifth of its thin edge (the bound its test holds),
        // not 12 % of it: a fast Scraper scribble was ~3,600 steps at 0.126 mm and took 1-5 s on the Note 9.
        val stretch = (if (b.blade) PasteSpacing.bladeBehindShare else 0.12) * reachWidth() / baseMm
        val stepMm = baseMm * max(if (turning) 1.0 else spacing, PasteSpacing.behind(steps.size, stretch))
        val stepPx = max(1 / layerScale, stepMm * pxPerMm / layerScale)
        fun interp(w: Double) = MediaSample(
            prev.x + dx * w, prev.y + dy * w, prev.p + (s.p - prev.p) * w, prev.tilt + (s.tilt - prev.tilt) * w,
            prev.az + angleDelta(prev.az, s.az) * w, prev.t + (s.t - prev.t) * w,
        )
        // The hops can shrink between samples (a backlog drained), and a leftover from a wider hop would then land the first
        // step behind the last sample, off the path at a corner.
        var pos = max(0.0, stepPx - carry)
        var stepped = false
        while (pos <= len) {
            travelled += stepPx / pxPerMm
            push(interp(pos / len), stepPx / pxPerMm)
            stepped = true
            pos += stepPx
        }
        carry = len - (pos - stepPx)
        // A brush held still (a dab, or the start of a stroke) keeps laying paint where it is.
        val now = s.t
        if (!stepped && !b.trowel && now - lastStepT >= 16) push(s, 0.04 * min(4.0, (now - lastStepT) / 16))
        if (stepped || now - lastStepT >= 16) lastStepT = now
    }

    // The stretch a burst of hops can take without showing: a thin brush shows its corners as fins however wide it is (the fan).
    private fun reachWidth() = if (brush.blade) 2 * half else min(brush.widthMm, 2 * brush.lenMm)

    /** The line the hairs lie along turns to ([nx], [ny]) over [mm] of travel. */
    private fun steer(nx: Double, ny: Double, mm: Double) {
        if (brush.force > 0.0) {
            // How fast the line turns: + toward the brush's +w side (w = the line turned a quarter clockwise).
            val turn = atan2(dirX * ny - dirY * nx, dirX * nx + dirY * ny)
            bend += (-turn / max(mm, 1e-3) - bend) * (1 - exp(-mm / 3.0))
        }
        dirX = nx; dirY = ny
    }

    /** How long the contact is at this press and tilt, in mm, before the stroke's own limits ([push]). */
    private fun bodyLen(p: Double, tiltFrac: Double): Double {
        val b = brush
        return when {
            b.trowel -> b.lenMm * (0.6 + 0.4 * p)
            b.allround -> (0.35 + (b.lenMm - 0.35) * p.pow(1.6)) * (1 + 0.4 * tiltFrac)
            else -> b.lenMm * (0.25 + 0.75 * p.pow(0.8)) * (1 + 0.4 * tiltFrac)
        }
    }

    /**
     * Lays the brush from the pen back to the path it drew, [body] mm behind it. Returns how far that is: the most the brush
     * can lie out flat here. Round a corner both ends stay on the path, so the body cuts the inside of the corner and nothing
     * swings past the outside; doubling back the ends meet, and the brush turns about its middle with no sweep at all.
     */
    private fun followPath(s: MediaSample, body: Double, slideMm: Double): Double {
        trail.add(s.x, s.y)
        trail.behind(max(body, FOLLOW_MIN_MM) * pxPerMm, tail)
        val cx = s.x - tail[0]
        val cy = s.y - tail[1]
        val d = hypot(cx, cy)
        // Under this the line between the ends is pen noise, not a direction.
        if (d > FOLLOW_STEADY_MM * pxPerMm && hasDir) steer(cx / d, cy / d, max(slideMm, 1e-3))
        return d / pxPerMm * FOLLOW_SLACK
    }

    private fun push(s: MediaSample, slideMm: Double) {
        val b = brush
        val p = max(0.0, min(1.0, s.p))
        val tiltFrac = min(1.0, s.tilt / (60 * PI / 180))
        val laid = if (follows) followPath(s, bodyLen(p, tiltFrac), slideMm) else Double.MAX_VALUE
        // Before the brush has moved it has no direction: lean it along the pen's lean until the drag takes over.
        val dX = if (hasDir) dirX else -cos(s.az)
        val dY = if (hasDir) dirY else -sin(s.az)
        val lX = -dX
        val lY = -dY                  // the tips trail the handle
        val wX = -lY
        val wY = lX
        val tr = travelled
        // The stroke's ends (jb_paste.glsl u_ends): landing = the first stretch of travel, about the brush's width; lift = how
        // far the pen has eased off the press it last held (a 10 % wobble is nothing, half the pressure is half lifted).
        peak = max(p, p + (peak - p) * exp(-slideMm / 12.0))
        val lift = smoothstep(0.03, 0.95, 1 - p / max(peak, 1e-3))
        val land = 1 - smoothstep(0.0, 0.6 * (if (b.widthMm != 0.0) b.widthMm else 1.0), tr)
        if (b.trowel) {
            // v6/v7 trowel geometry: width barely changes with pressure, length grows with it; tilt does nothing.
            val halfW = b.widthMm / 2 * (0.9 + 0.1 * p)
            steps.add(PasteStep(s.x, s.y, wX, wY, lX, lY, halfW, min(bodyLen(p, tiltFrac), max(0.5 * halfW, laid)),
                b.lenMm * 1.4, p, slideMm, fingers = 0.0, lift = lift, land = land))
            return
        }
        if (b.blade) {
            // All linear: tilt sets how much edge is in play and the gouge taper; pressure raises (load) or lowers
            // (depth) the underside. A rigid blade rides its own hold, it does not jump with every pen report: taken raw,
            // each wobble was a ledge across the stroke and a stair in its edge (the owner, 2026-10-31).
            val ease = if (bladeHeld && b.bladeEaseMm > 0.0) 1 - exp(-slideMm / b.bladeEaseMm) else 1.0
            bladeP += (p - bladeP) * ease
            bladeTilt += (s.tilt - bladeTilt) * ease
            bladeAz += angleDelta(bladeAz, s.az) * ease
            bladeHeld = true
            val p = bladeP
            val t = min(1.0, max(0.0, bladeTilt / (PI / 2)))
            if (b.hand) {
                // Held like a real knife. All linear, as the owner asked of Knife 2 (curves felt like jumps).
                val edgeHalf = b.edgeHalfMm ?: 0.6
                // The owner's rulings after trying it (2026-11-11): how steep the tilt is sets the LENGTH of blade in play,
                // nothing else; the edge stays thin enough for a near razor line; pressure is how hard it scrapes and
                // scoops AND how far it trails the paint under it.
                val l = b.edgeMinMm + (b.bladeLenMm - b.edgeMinMm) * t
                val halfNow = edgeHalf
                val h0 = b.bladeHmax * (1 - 0.75 * p)                                           // bearing: hard presses thin
                val pressK = max(0.0, (p - 0.6) / 0.4)                                          // and then digs
                val rise = (b.riseMaxMm ?: 0.8) * (1 - t) / max(l, 0.5)
                val bX = cos(bladeAz)
                val bY = sin(bladeAz)
                // Pulled (toward the handle) or drawn sideways it lays its paint; pushed point first it only scrapes.
                val lay = 1 - min(1.0, max(0.0, (-(dX * bX + dY * bY) - 0.3) / 0.5))
                steps.add(PasteStep(s.x, s.y, wX, wY, lX, lY, halfNow, l, l, p, slideMm,
                    bladeDirX = bX, bladeDirY = bY, bladeLen = l, bladeHalf = halfNow, travelX = dX, travelY = dY,
                    bladeH0 = h0, bladeTan = rise, pressK = pressK, loadMode = true, lay = lay, drag = 0.25 + 0.7 * p))
                return
            }
            val load = press == PressMode.LOAD
            val h0 = b.bladeHmax * (if (load) p else 1 - p)
            val pressK = if (load) 0.0 else p
            if (edge == EdgeMode.ACROSS) {
                // Squeegee: the edge lies across the travel, centred on the pen; lean lays more of it down.
                val l = b.edgeMinMm + (b.acrossMaxMm - b.edgeMinMm) * t
                val aX = -dY
                val aY = dX
                val k = 0.5 * l * pxPerMm
                steps.add(PasteStep(s.x - aX * k, s.y - aY * k, wX, wY, lX, lY, half, l, l, p, slideMm,
                    bladeDirX = aX, bladeDirY = aY, bladeLen = l, bladeHalf = half, travelX = dX, travelY = dY,
                    bladeH0 = h0, bladeTan = 0.0, pressK = pressK, loadMode = load))
                return
            }
            // From the pen point: along the pen's lean ('pen') or trailing along the path ('along').
            val l = b.edgeMinMm + (b.bladeLenMm - b.edgeMinMm) * t
            // The gouge tapers over the WHOLE edge in play: deepest at the point, rising riseMax·(1 − t) at the far end.
            val rise = (b.riseMaxMm ?: 0.8) * (1 - t) / max(l, 0.5)
            val bX = if (edge == EdgeMode.ALONG) -dX else cos(bladeAz)
            val bY = if (edge == EdgeMode.ALONG) -dY else sin(bladeAz)
            steps.add(PasteStep(s.x, s.y, wX, wY, lX, lY, half, l, l, p, slideMm,
                bladeDirX = bX, bladeDirY = bY, bladeLen = l, bladeHalf = half, travelX = dX, travelY = dY,
                bladeH0 = h0, bladeTan = rise, pressK = pressK, loadMode = load))
            return
        }
        // Splayed hairs come in only after the brush has travelled a little, never on touchdown.
        val fingers = (b.fingers ?: 1.0) * smoothstep(2.0, 6.0, tr)
        var halfW: Double
        val lenFull = bodyLen(p, tiltFrac)
        var thick: Double? = null
        if (b.allround) {
            // From a hairline tip to the full belly: pressure gathers the hairs down, tilt lays the belly over.
            val k = p.pow(1.6)
            halfW = (b.tipHalfMm + (b.widthMm / 2 - b.tipHalfMm) * k) * (1 + 0.35 * tiltFrac)
            thick = b.thinMm + (b.thickMm - b.thinMm) * k
        } else {
            // A flat leaned sideways to its travel rolls onto its corner: up to half as wide ([PasteBrush.vary]).
            val onCorner = if (b.shape == 1 && b.vary > 0.0) 1 - 0.5 * b.vary * abs(cos(s.az) * wX + sin(s.az) * wY) * tiltFrac else 1.0
            halfW = b.widthMm / 2 * (if (b.shape == 0) 0.55 + 0.45 * sqrt(p) else 0.9 + 0.1 * p) * (1 + 0.2 * tiltFrac) * onCorner
        }
        // Taper (PasteBrush.taper): narrower and thinner at the start and wherever the pen eases off. Never wider, so the
        // footprint's bounds still hold.
        if (b.taper > 0.0) {
            val t = b.taper.coerceIn(0.0, 1.0)
            val start = smoothstep(0.0, t * 2.5 * max(b.widthMm, 1.0), tr)
            val k = (1 - 0.85 * t * (1 - start)) * (1 - 0.85 * t * lift)
            halfW *= k
            thick = (thick ?: b.thickMm) * k
        }
        // On touchdown a round is a dot and a flat its pressed chisel; the hairs trail out as far as it travelled.
        val minLen = if (b.shape == 0) 2 * halfW else 0.5 * halfW
        val lenMax = max(minLen, b.lenMm * 1.4)
        val len = min(lenMax, max(minLen, min(min(lenFull, laid), minLen + 0.8 * tr)))
        val th = (thick ?: b.thickMm) * body
        // Uneven pressure across the brush (PasteBrush.force): the side the handle leans toward, by how far it leans, and the
        // outside of a curve, by how tightly it turns for this brush's width (a turn of one radian per brush width is full).
        var lean = 0.0
        var curve = 0.0
        if (b.force > 0.0) {
            lean = (cos(s.az) * wX + sin(s.az) * wY) * tiltFrac
            curve = -max(-1.0, min(1.0, bend * 2 * halfW))
        }
        val h = heap?.next(slideMm, lift)
        steps.add(PasteStep(s.x, s.y, wX, wY, lX, lY, halfW, len, lenMax, p, slideMm, fingers = fingers,
            thick = if (thick != null || body != 1.0) th else null, lift = lift, land = land, lean = lean, curve = curve,
            heapSteps = h?.first ?: 0, heapSlideMm = h?.second ?: 0.0))
    }

    fun take(): List<PasteStep> = ArrayList(steps).also { steps.clear() }

    private companion object {
        /** A pen heading more than 20 degrees off the brush's line is turning. */
        val TURN_COS = cos(20 * PI / 180)
        /** The shortest length a brush is steered over ([followPath]): a hairline's body is no steadier than the pen. */
        const val FOLLOW_MIN_MM = 1.5
        const val FOLLOW_STEADY_MM = 0.4
        /** A little play in the string: a hand's wobble shortens the line between the ends, and the brush should not breathe with it. */
        const val FOLLOW_SLACK = 1.1
    }
}

/**
 * How far apart a paste stroke's steps are while the phone keeps up or not ([PasteStroke.spacing]): from the time between
 * two drawn frames, wider when a frame took more than [SLOW_MS], back toward the shipped hops when one took less than
 * [FAST_MS]. A phone that keeps up never leaves 1.
 */
object PasteSpacing {
    /** 3–7 % of these brushes' widths at 1, 6–14 % at 2 (Photoshop's default spacing is 25 %); never wider in a turn. */
    const val MAX = 2.0
    const val SLOW_MS = 45L
    const val FAST_MS = 28L
    private const val STEP = 1.2

    /** Bench only (`jb_paste_spacing`): every paste stroke at this spacing, to see what wider hops look like. */
    var fixed: Double? = null

    /**
     * The hops times this while a frame's steps pile up: 1 up to [FRAME_STEPS], then fast up to [limit]. Steps come in frames,
     * so a slow frame left more for the next one until a whole stroke landed in three frames of 130 steps (Note 9, oil at
     * size 90, 2026-10-31). Each hop still slides as far, so the paint per millimetre holds, on curves too: a coarser
     * curve for one burst is better than a stroke that stops.
     */
    fun behind(waiting: Int, limit: Double): Double {
        if (waiting <= FRAME_STEPS) return 1.0
        val over = waiting.toDouble() / FRAME_STEPS
        return min(max(1.0, limit), over * over)
    }
    const val FRAME_STEPS = 8

    /** How far a blade's hops may stretch while steps pile up, as a share of its thin edge (bench `jb_blade_behind`; 0.12 = before 12-11). */
    var bladeBehindShare = 0.2

    fun next(spacing: Double, frameMs: Long): Double = when {
        frameMs > SLOW_MS -> min(MAX, spacing * STEP)
        frameMs < FAST_MS -> max(1.0, spacing / STEP)
        else -> spacing
    }
}

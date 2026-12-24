package cc.joycreator.joybrush.core.brush

import kotlinx.serialization.json.Json

/** Thrown by [BrushJson] when a brush file cannot be read or written. */
class BrushException(message: String) : Exception(message)

/** The format tag and version in every brush.json. Bump with the defaults in [BrushPreset]. */
const val BRUSH_FORMAT = "joybrush.brush"
/**
 * The newest brush version this build reads. THE ONE constant (R3): `BrushPreset.version`'s default
 * moves with it, in the same edit, and `EnumFreezeTest` pins it.
 *
 *  - **2** (JB-1.08a, R21) added `engine: "fill"` and `blend: "behind"` — [VERSION_FILL].
 *  - **3** (JB-1.06, R47) added `engine: "smudge"` and `engine: "push"`, and the `smudge` and `push`
 *    sections that go with them — [VERSION_SMUDGE].
 *  - **4** (R9, the owner's sable brush) added `engine: "tuft"` and its `tuft` section — [VERSION_TUFT].
 *  - **5** added the `response` section's curves (pressure and tilt), when they are not the straight line — [VERSION_RESPONSE].
 *  - **6** (JB-9.09, R10) added the `paper` section — how much each brush feels the document paper — [VERSION_PAPER].
 *  - **7** added live contact aspect and anchoring, with hardness and grain depth evaluated per dab.
 *  - **8** (MEDIA_ENGINE_PLAN §4) added `engine: "media"` and its `media` section — [VERSION_MEDIA].
 *  - **9** (VECTOR_RENDER_DESIGN §3, H6) added the `line` section and `blend: "multiply"` / `"screen"` — [VERSION_LINES].
 *    Written as "the version before + 1": the Lead checks the number against JB-2.40's bump when both land.
 *  - **10** added replayable `engine: "watercolour"` and its dab-array/finish settings — [VERSION_WATERCOLOUR].
 *  - **11** added the pencil's `media.stick.blend`, `media.stick.build` and `media.stick.tuning` — [VERSION_PENCIL_BLEND].
 *  - **12** added explicit Unibrush tip rotation sources — [VERSION_UNIBRUSH].
 *  - **13** added Unibrush radial profiles and directional fade — [VERSION_TIP_PROFILE].
 *  - **14** added four-point tips and A/B shape/profile morph — [VERSION_TIP_QUAD].
 *  - **15** added seeded colour dynamics and frozen stroke palettes — [VERSION_COLOR_DYNAMICS].
 *  - **16** added sampled tip sets and frozen PNG resources — [VERSION_SAMPLED_TIPS].
 *  - **17** added secondary shape/image masks — [VERSION_DUAL_TIP].
 *  - **18** added per-brush stabilizer suggestions — [VERSION_STABILIZER].
 *  - **19** added connected lines, the opt-in `connect` section — [VERSION_CONNECT].
 *  - **20** added `tip.dual.alongStroke`, a second tip that lies still under the stroke — [VERSION_DUAL_STILL].
 *
 * A word needs the version that introduced it, NOT the newest one: a fill pen is still a version-2
 * file, so a build that predates smudge can open it. [BrushJson.wordsNeedingVersion] carries the
 * per-word number.
 */
const val BRUSH_VERSION = 20

const val VERSION_DUAL_STILL = 20

const val VERSION_CONNECT = 19

const val VERSION_STABILIZER = 18

const val VERSION_DUAL_TIP = 17

const val VERSION_SAMPLED_TIPS = 16

const val VERSION_COLOR_DYNAMICS = 15

/** Unibrush D1. Reconcile with the current shared brush version before Lead integration. */
const val VERSION_UNIBRUSH = 12

/** The brush version that introduced the pencil's edge blend and build-up (`media.stick.blend`, `.build`). */
const val VERSION_PENCIL_BLEND = 11

/** The brush version that introduced the `line` section and the multiply/screen blends (VECTOR_RENDER_DESIGN H6). */
const val VERSION_LINES = 8 + 1 // "current + 1": the Lead reconciles the number with JB-2.40's bump at merge

/** Live contact aspect and anchored pencil footprint. */
const val VERSION_CONTACT = 7

/** The brush version that introduced the fill pen's words. */
const val VERSION_FILL = 2

/** The brush version that introduced the smudge and push engines (JB-1.06). */
const val VERSION_SMUDGE = 3

/**
 * The brush version that introduced the `paper` section (JB-9.09) — the three numbers saying how much
 * this brush feels the document paper. A file needs it only when its `paper` is NOT the default, which
 * is the LOWEST-version rule like every other word: 0/0/0 says nothing a version-6 build needs.
 */
const val VERSION_PAPER = 6

/** Smudge (JB-1.06): drags the paint already on the layer, carrying ONE colour (blueprint §5, R8). */
const val ENGINE_SMUDGE = "smudge"

/** Push (JB-1.06): displaces the pixels under the tip along the stroke. */
const val ENGINE_PUSH = "push"

/** The fill pen is a BRUSH, not a tool (R21): the engine word that makes a stroke a filled shape. */
const val ENGINE_FILL = "fill"

/** Paints only where the layer is not already opaque, so a fill can go UNDER line art on its layer. */
const val BLEND_BEHIND = "behind"

/** Darkens what is under it, so overlapping strokes build up like glazes (the line watercolour, JB-5.20 D6/D8a). */
const val BLEND_MULTIPLY = "multiply"

/** Lightens what is under it: the inverse of [BLEND_MULTIPLY], for light lines on dark paper. */
const val BLEND_SCREEN = "screen"

/**
 * brush.json — one brush, the smallest thing a person can share. It is written by Joy Brush, by the
 * Phase 8 importers (Photoshop `.abr`, Procreate, MyPaint, Krita) and by hand, so it is written
 * pretty with keys in declaration order, states its defaults outright, and ignores keys it does not
 * know when reading — a brush from a later Joy Brush still opens here.
 */
object BrushJson {

    private val FORMAT = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(p: BrushPreset): String = try {
        FORMAT.encodeToString(BrushPreset.serializer(), p.copy(version = versionFor(p)))
    } catch (e: IllegalArgumentException) {
        // A preset built in memory can hold a NaN or an Infinity; JSON has no word for either, and
        // the person saving the brush should be told which brush failed, not which library threw.
        throw BrushException("brush cannot be written: ${e.message}")
    }

    /**
     * Read a brush file, refusing only what the file itself cannot say — a broken JSON document, or
     * a version-1 file using a version-2 word ([decodeChecked] below is the one that also asks
     * [BrushValidate]). A caller painting with the result is asking for the file to be *readable*;
     * a caller loading a brush a person chose is asking for it to be *usable*, and should say so.
     */
    fun decode(json: String): BrushPreset {
        val p = parse(json)
        // A word a version-1 file cannot mean. Refused here rather than in validation, because a
        // version-1 build would read this brush as an ordinary stamp pen and happily draw with it —
        // which is exactly the small mistake the version number exists to prevent. It is NOT the
        // "from a newer Joy Brush" sentence: this file is older than the word it uses.
        for (word in wordsNeedingVersion(p)) {
            if (p.version < word.minVersion) throw BrushException("${word.text} needs brush version ${word.minVersion}")
        }
        return p
    }

    /**
     * Read a brush file the way a person will actually load one: [decode], then every [BrushValidate]
     * rule, and refuse the file if any of them speaks. The problems come back as the sentences
     * [BrushValidate] already wrote, joined into one [BrushException] — a screen can show the whole
     * list, a log can show the first line, and neither has to be re-written here.
     *
     * Why this exists rather than a rule inside [decode]: a file that decodes is a file that paints.
     * Between those two facts sit a [BrushValidate] call and a person's attention, and a caller that
     * forgets the call never finds out. A hostile or merely hand-edited `brush.json` then reaches the
     * engine, where every number is clamped — so it does not crash, it draws *something else*: a
     * `"size": {"base": 0}` becomes a dotted stroke on [BrushDabber]'s `minPx` floor, an opacity of
     * 5 becomes 1, and the person who wrote the file is told none of it. That is the "silent
     * nonsense" this door exists to replace with a sentence. Validation can only protect the path
     * that asks for it, so the asking is here, in the name of the call, rather than in a convention
     * a fifth caller can forget.
     *
     * Note that this does *not* repeat [decode]'s version-word check: [BrushValidate] rule 1b is the
     * same sentence (`engine "fill" needs brush version 2`) and reports it alongside everything else
     * that is wrong, so one refusal lists all of it instead of stopping at the first.
     */
    fun decodeChecked(json: String): BrushPreset {
        val p = parse(json)
        val problems = BrushValidate.validate(p)
        if (problems.isNotEmpty()) {
            throw BrushException("brush.json cannot be used: " + problems.joinToString("; "))
        }
        return p
    }

    /** The file, as far as JSON is concerned. Everything above this line is about the brush. */
    private fun parse(json: String): BrushPreset = try {
        FORMAT.decodeFromString(BrushPreset.serializer(), json)
    } catch (e: IllegalArgumentException) {
        // SerializationException and JsonDecodingException both land here.
        throw BrushException("brush.json cannot be read: ${e.message}")
    }

    /**
     * The version this file is written with: the LOWEST one that can express the brush, so an
     * ordinary pen stays a version-1 file that an older Joy Brush can still open. A brush that
     * already carries a version of its own is never downgraded, so a file from a later build keeps
     * its number when it passes through here.
     */
    private fun versionFor(p: BrushPreset): Int {
        val needed = wordsNeedingVersion(p).maxOfOrNull { it.minVersion } ?: return p.version
        return if (p.version < needed) needed else p.version
    }

    /** A word a file can only say from [minVersion] on, named the way the file names it. */
    internal class VersionedWord(val text: String, val minVersion: Int)

    /**
     * The words that need a version above 1, each with the version that introduced it, so a refusal is
     * one sentence: `engine "fill" needs brush version 2`, `engine "smudge" needs brush version 3`.
     */
    internal fun wordsNeedingVersion(p: BrushPreset): List<VersionedWord> {
        val out = ArrayList<VersionedWord>(2)
        if (p.engine == ENGINE_FILL) out += VersionedWord("engine \"$ENGINE_FILL\"", VERSION_FILL)
        if (p.blend == BLEND_BEHIND) out += VersionedWord("blend \"$BLEND_BEHIND\"", VERSION_FILL)
        if (p.engine == ENGINE_SMUDGE) out += VersionedWord("engine \"$ENGINE_SMUDGE\"", VERSION_SMUDGE)
        if (p.engine == ENGINE_PUSH) out += VersionedWord("engine \"$ENGINE_PUSH\"", VERSION_SMUDGE)
        if (p.engine == ENGINE_TUFT) out += VersionedWord("engine \"$ENGINE_TUFT\"", VERSION_TUFT)
        if (!p.response.isDefault) out += VersionedWord("response curves", VERSION_RESPONSE)
        // The paper section, same rule: only a brush that FEELS the paper is a version-6 file. Naming the
        // section rather than a field means one refusal reads `paper needs brush version 6`, which is
        // what a person holding a hand-edited file needs to hear.
        if (!p.paper.isDefault) out += VersionedWord("paper", VERSION_PAPER)
        if (p.smudge.texturePickup != 0f) out += VersionedWord("smudge.texturePickup", VERSION_CONTACT)
        if (p.smudge.paint) out += VersionedWord("smudge.paint", VERSION_CONTACT)
        if (p.tip.aspectDynamics != null) out += VersionedWord("tip.aspectDynamics", VERSION_CONTACT)
        if (p.tip.anchorDynamics != null) out += VersionedWord("tip.anchorDynamics", VERSION_CONTACT)
        if (p.tip.angleSource != null) out += VersionedWord("tip.angleSource", VERSION_UNIBRUSH)
        if (p.tip.profile != null) out += VersionedWord("tip.profile", VERSION_TIP_PROFILE)
        if (p.tip.quad != null) out += VersionedWord("tip.quad", VERSION_TIP_QUAD)
        if (p.color.dynamics != null) out += VersionedWord("color.dynamics", VERSION_COLOR_DYNAMICS)
        if (p.tip.sampled != null) out += VersionedWord("tip.sampled", VERSION_SAMPLED_TIPS)
        if (p.tip.dual != null) out += VersionedWord("tip.dual", VERSION_DUAL_TIP)
        if (p.tip.dual?.alongStroke == true) out += VersionedWord("tip.dual.alongStroke", VERSION_DUAL_STILL)
        if (p.stabilizer != null) out += VersionedWord("stabilizer", VERSION_STABILIZER)
        if (p.connect != null) out += VersionedWord("connect", VERSION_CONNECT)
        if (p.tip.fade != null) out += VersionedWord("tip.fade", VERSION_TIP_PROFILE)
        if (p.engine == ENGINE_MEDIA) out += VersionedWord("engine \"$ENGINE_MEDIA\"", VERSION_MEDIA)
        else if (p.media != null) out += VersionedWord("media", VERSION_MEDIA)
        if (p.line != null) out += VersionedWord("line", VERSION_LINES)
        p.media?.stick?.let { s ->
            if (s.blend != 0.0) out += VersionedWord("media.stick.blend", VERSION_PENCIL_BLEND)
            if (s.build != 1.0) out += VersionedWord("media.stick.build", VERSION_PENCIL_BLEND)
            if (s.tuning != null) out += VersionedWord("media.stick.tuning", VERSION_PENCIL_BLEND)
        }
        if (p.engine == ENGINE_WATERCOLOUR) out += VersionedWord("engine \"$ENGINE_WATERCOLOUR\"", VERSION_WATERCOLOUR)
        else if (p.watercolour != null) out += VersionedWord("watercolour", VERSION_WATERCOLOUR)
        if (p.blend == BLEND_MULTIPLY || p.blend == BLEND_SCREEN) out += VersionedWord("blend \"${p.blend}\"", VERSION_LINES)
        return out
    }
}

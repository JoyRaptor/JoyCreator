package cc.joycreator.joybrush.core.brush

import cc.joycreator.joybrush.core.input.DirectionTracker
import cc.joycreator.joybrush.core.grain.GrainMath
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.DabLinker
import cc.joycreator.joybrush.core.paint.DabLook
import cc.joycreator.joybrush.core.paint.DabPlacer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max

/**
 * Drives every dab of one stroke from a brush file: the curves, the jitter, the pen's pressure and
 * tilt, the speed the nib is really moving at, and the tip's direction.
 *
 * ONE per stroke. Pass [look] as [cc.joycreator.joybrush.core.paint.DabPlacer]'s `look` and
 * [spacing] as its `spacing`; the placer then asks this exactly once per dab, in stroke order, and
 * everything here is allowed to keep state because of it:
 *
 *  - a [SplitMix] stream (drawn in three per dab — see below),
 *  - a speed filter, which needs the previous dab's distance and time,
 *  - a [DirectionTracker], which needs the previous dab's position,
 *  - the first-dab captures of [strokeHardness] and [strokeOpacity].
 *
 * An earlier version passed three separate lambdas and the brush was asked for its radius TWICE per
 * dab, which advanced the random stream twice as fast and made every jittered brush draw
 * differently from a correct one. One question, one answer, one state advance — that is the whole
 * point of the placer's contract, and the reason this is a class and not a function.
 *
 * Not thread-safe, and neither is the placer: a stroke's dabs are built on the thread that is
 * drawing, in order.
 *
 * ## The frame, for a symmetry copy
 *
 * [frame] says how this stroke's angles are seen by a symmetry COPY. It is [AngleFrame.IDENTITY] for
 * an ordinary stroke, and that default is a no-op down to the bit: a brush that is not a copy draws
 * exactly the stroke it drew before the frame existed.
 *
 * The frame is applied to the tip's BASE and to the angle JITTER, and never to the direction: a
 * copy's lane is fed the samples already transformed into the copy's frame, so the tracker's answer
 * there is already the copy's direction.
 *
 * The frame also says where the direction STARTS. The tracker holds a heading until the pen has
 * moved far enough for it to find one, and that heading is the copy's own: the frame's
 * [AngleFrame.transformedDefaultHeading] — θ for a rotation, 2φ' for a reflection. Without it a
 * copy's first dabs pointed the ORIGINAL's way. The identity frame's heading is 0, the plain +x
 * every ordinary stroke has always started with, so a brush that is not a copy is unaffected.
 *
 * The frame holds the copy's GEOMETRY and nothing else — the rotation, and the axis the copy is
 * reflected in. The brush's own settings stay with the brush: this class asks the frame for the
 * base and TELLS it whether the file's `tip.followDirection` is on, so the two can never disagree
 * about the same brush. A frame that kept its own copy of that switch was a lane turned by twice
 * the rotation — see [AngleFrame].
 */
class BrushDabber(val preset: BrushPreset, private val seed: Long, colors: StrokeColors? = null,
                  sampledTips: SampledTipSet? = null, dualMask: DualMask? = null,
                  val frame: AngleFrame = AngleFrame.IDENTITY) {

    private val dual = preset.tip.dual?.let { recipe ->
        dualMask?.takeIf { it.matches(recipe, seed) }
            ?: throw BrushException("The dual tip needs its prepared frozen mask and stroke seed")
    }

    /** A second tip that lies still is measured from the stroke's first dab, in the brush's own radius. */
    private val still = preset.tip.dual?.alongStroke == true
    private val stillPx = max(if (preset.size.base.isFinite()) preset.size.base else 0f, max(preset.tip.minPx, .5f)) / 2f
    private var startX = 0f
    private var startY = 0f

    private val samples = preset.tip.sampled?.let { spec ->
        sampledTips?.takeIf { it.matches(spec) }
            ?: throw BrushException("The sampled tip needs all its frozen image masks")
    }
    private val samplePicker = preset.tip.sampled?.let { SampledTipPicker(it, seed) }

    private val colorDynamics = preset.color.dynamics?.takeIf { it.isActive }?.let {
        ColorDynamics(it, seed, colors ?: throw BrushException("Colour dynamics need the stroke's frozen ink colours"))
    }

    private val rng = SplitMix(seed)

    /** One draw per STROKE, taken before the first dab so a whole stroke shares it. */
    private val strokeRandom: Float = rng.nextFloat()

    private val buildUp: Boolean = preset.accumulate == "buildup"

    /**
     * The tip's direction — and the tracker's heading BEFORE the pen has moved, which is the
     * copy's own heading and not the original's (see the class note).
     */
    private val tracker = DirectionTracker(initialDirection = frame.transformedDefaultHeading)
    private val tipRotation = preset.tip.angleSource?.let { TipRotation(it) }
    private val fadeRotation = preset.tip.fade?.takeIf { it.relativeTo == FadeFrame.penAzimuth }
        ?.let { TipRotation(TipAngleSource.penAzimuth) }

    private var speedPxPerS = 0f
    private var hasTime = false
    private var prevTimeMs = 0.0
    private var prevDistance = 0f
    private var dabCount = 0
    private var hardness = preset.tip.hardness.base
    private var strokeOpacityValue = if (buildUp) preset.opacity.base else 1f
    private var tipGrainDepth = preset.tipTexture.depth.base
    private var paperGrainDepth = preset.paperGrain.depth.base

    /** [cc.joycreator.joybrush.core.paint.DabPlacer]'s `spacing`: a fraction of the dab diameter. */
    val spacing: Float = preset.spacing

    /**
     * The placer for this stroke: `DabPlacer(spacing, ::look, cap, minSpacingPx)`, plus the brush's
     * connected lines when its file asks for them ([ConnectSpec]; a stamp brush without a `line`
     * section, which is what [BrushValidate] allows). A brush without `connect` gets exactly the placer
     * every caller built by hand before. Build ONE per stroke, like the dabber.
     */
    fun placer(cap: Float = 1f, minSpacingPx: Float = 0.5f): DabPlacer = DabPlacer(spacing, this::look, cap, minSpacingPx,
        linker = preset.connect?.takeIf { preset.engine == "stamp" && preset.line == null }?.let { DabLinker(it, seed) })

    /**
     * Hardness for the whole stroke, as the shader takes it: one uniform, so it is evaluated at the
     * FIRST dab and then fixed. Before the first [look] it is the file's own base value.
     */
    val strokeHardness: Float get() = hardness

    /**
     * The stroke's two grains as the shader takes them (JB-1.05c). A grain's `depth` is a [Param] and
     * could follow pressure, but the shader takes it as a uniform, so it is evaluated at the FIRST dab
     * and then fixed — the same treatment [strokeHardness] and [strokeOpacity] get, for the same reason.
     * Before the first [look] it is the file's own base value. Pure of GL: the engine only uploads it.
     */
    val strokeGrain: GrainMath.StrokeGrain
        get() = GrainMath.strokeUniformsFor(preset, tipGrainDepth, paperGrainDepth)

    /**
     * What opacity is applied to the whole stroke when it is committed — a BUILD_UP stroke's only
     * channel for it, and 1 for a WASH stroke, which gets its opacity as a per-dab cap instead.
     * Evaluated at the first [look]; before that, BUILD_UP carries `preset.opacity.base` and WASH
     * carries 1.
     */
    val strokeOpacity: Float get() = strokeOpacityValue

    /**
     * The brush's answer for one dab. Called once per dab, in stroke order, by the placer.
     *
     * [distancePx] is the distance travelled along the stroke so far and [index] is the dab's
     * number. The dabber keeps its OWN count for the first-dab captures rather than trusting
     * [index], so it stays correct however it is driven; [index] is part of the signature because
     * the placer's lambda is.
     *
     * A second call for the same dab gives a DIFFERENT answer — the stream has moved. That is not a
     * bug and must not be made into one: it is why the caller has to ask once (see [DabPlacer]).
     */
    fun look(sample: PenSample, distancePx: Float, index: Int): DabLook {
        // The tracker is fed the sample the placer INTERPOLATED for this dab, not the last raw
        // event, so its answer is the tip's direction here. It also returns the barrel reading
        // outright when the pen has that sensor.
        val direction = tracker.update(sample)

        // Three draws per dab, always, always in this order (decision 1): the `random` input, the
        // size jitter, the angle jitter. The COUNT is part of the brush's identity — a dabber that
        // drew two on a dab with no size jitter would put every later dab a step out of step with
        // the same seed — so they are drawn even when the file sets both jitters to zero.
        val random = rng.nextFloat()
        val sizeDraw = rng.nextFloat()
        val angleDraw = rng.nextFloat()

        stepSpeed(sample.timeMs, distancePx)

        val inputs = DabInputs(
            pressure = sample.pressure,
            tilt = sample.tilt,
            speedPxPerS = speedPxPerS,
            direction = direction,
            lean = sample.azimuth,
            distancePx = distancePx,
            random = random,
            strokeRandom = strokeRandom,
            barrel = sample.barrel,
        )

        // Size is a DIAMETER in the file; a radius is what a dab carries.
        var diameter = Dynamics.eval(preset.size, inputs)
        diameter *= 1f + preset.sizeJitter * (2f * sizeDraw - 1f)
        // A curve with a negative y can ask for no dab at all; minPx is the floor that stops that,
        // and it is the only guard here — nothing is divided by a value that can be zero.
        val radius = max(diameter, preset.tip.minPx) / 2f

        // Angle in radians, and the file's own angle is in DEGREES. A NaN from that one curve must
        // not wipe out the direction the tracker found, so it is the only term that is guarded.
        var base = 0f
        val angleDeg = Dynamics.eval(preset.tip.angle, inputs)
        if (!angleDeg.isNaN()) base = degToRad(angleDeg)
        // The frame goes on the BASE and on the JITTER, and NOT on the direction: a symmetry copy's
        // lane is fed the samples already transformed into the copy's frame, so the tracker's
        // answer here is ALREADY the copy's direction, and the copy's rotation is in it. Adding the
        // frame to the direction as well would turn the copy's rotation on twice.
        //
        // The order matters and is the frame's whole contract: base → frame → direction → jitter.
        //
        // The brush's own switch goes INTO the frame: whether the tip's base angle is an OFFSET
        // from the direction or an ABSOLUTE angle is the FILE's business, and the frame asks. The
        // frame holds the copy's geometry and nothing else, so it cannot answer for the brush.
        var angle = frame.base(base, preset.tip.followDirection || tipRotation != null)
        if (tipRotation != null) angle += tipRotation.update(sample)
        else if (preset.tip.followDirection) angle += direction
        angle += frame.jitter(degToRad(preset.angleJitter) * (2f * angleDraw - 1f))
        val sampleChoice = samplePicker?.next(sample, distancePx, index)
        if (sampleChoice != null) angle += sampleChoice.rotationRadians
        val fadeSpec = preset.tip.fade
        val fadeAmount = fadeSpec?.let { unit(Dynamics.eval(it.amount, inputs), 0f) } ?: Float.NaN
        val fadeAngle = fadeSpec?.let {
            val offset = (it.angle.toDouble() * PI / 180.0).toFloat()
            val local = when (it.relativeTo) {
                FadeFrame.tip -> offset
                FadeFrame.canvas -> offset - angle
                FadeFrame.penAzimuth -> offset + (fadeRotation?.update(sample) ?: 0f) - angle
            }
            if (local.isFinite()) cc.joycreator.joybrush.core.input.Angles.wrap(local.toDouble()).toFloat() else 0f
        } ?: Float.NaN

        // A NaN flow would make the placer drop the dab's flow to 0 and the brush would vanish, so
        // a NaN here stands for "draw normally". A NaN CAP is the opposite: NaN is the sentinel for
        // "use the placer's cap", so it passes straight through.
        val flow = unit(Dynamics.eval(preset.flow, inputs), 1f)
        val cap = if (buildUp) 1f else unit(Dynamics.eval(preset.opacity, inputs), Float.NaN)

        if (dabCount == 0) {
            startX = sample.x; startY = sample.y
            // A shader uniform out of range draws nothing sensible, and a NaN one poisons the whole
            // batch, so the stroke's two whole-stroke numbers are the ones that get clamped.
            hardness = unit(Dynamics.eval(preset.tip.hardness, inputs), preset.tip.hardness.base)
            if (buildUp) strokeOpacityValue = unit(Dynamics.eval(preset.opacity, inputs), 1f)
            tipGrainDepth = Dynamics.eval(preset.tipTexture.depth, inputs)
            paperGrainDepth = Dynamics.eval(preset.paperGrain.depth, inputs)
        }
        dabCount++

        val quadSpec = preset.tip.quad
        val morph = if (quadSpec?.b != null) unit(Dynamics.eval(quadSpec.morph, inputs), 0f) else 0f
        val dynamicAspect = preset.tip.aspectDynamics?.let { finite(Dynamics.eval(it, inputs), preset.tip.aspect).coerceIn(-1f, 1f) }
        val quadAspect = quadSpec?.let { TipQuads.aspect(it.a, it.b, morph, dynamicAspect ?: preset.tip.aspect) }
        return DabLook(radius = radius, angle = angle, flow = flow, cap = cap,
            sampled = sampleChoice?.let { SampledStamp(checkNotNull(samples), it.imageIndex, preset.tip.minPx) },
            spacingMultiplier = sampleChoice?.spacingMultiplier ?: 1f,
            color = colorDynamics?.at(distancePx, sample.pressure),
            profile = quadSpec?.a?.profile ?: preset.tip.profile,
            profileB = quadSpec?.b?.let { it.profile ?: preset.tip.profile }, profileMix = morph,
            quad = quadSpec?.let { TipQuads.interpolate(it.a, it.b, morph) },
            dual = dual,
            dualAt = if (still) DualAt(sample.x - startX, sample.y - startY, stillPx, DualTips.gainFor(preset.spacing)) else null,
            fadeAmount = fadeAmount, fadeAngle = fadeAngle,
            aspect = quadAspect ?: dynamicAspect ?: Float.NaN,
            anchor = preset.tip.anchorDynamics?.let { unit(Dynamics.eval(it, inputs), 0f) } ?: Float.NaN,
            hardness = if (preset.version >= VERSION_CONTACT) unit(Dynamics.eval(preset.tip.hardness, inputs), unit(preset.tip.hardness.base, 0.9f)) else Float.NaN,
            tipDepth = if (preset.version >= VERSION_CONTACT) unit(Dynamics.eval(preset.tipTexture.depth, inputs), unit(preset.tipTexture.depth.base, 1f)) else Float.NaN,
            paperDepth = if (preset.version >= VERSION_CONTACT) unit(Dynamics.eval(preset.paperGrain.depth, inputs), unit(preset.paperGrain.depth.base, 1f)) else Float.NaN)
    }

    /**
     * The speed filter, over the dabs rather than over the raw events: what matters is how fast the
     * stroke is being laid down, not how often the device reports.
     *
     * `raw = distance / time × 1000` px/s, then an exponential move of `1 − exp(−dt / 50ms)`. A dab
     * that shares its timestamp with the last one (or goes backwards) carries the old speed rather
     * than dividing by a time of zero.
     */
    private fun stepSpeed(timeMs: Double, distancePx: Float) {
        if (!hasTime) {
            hasTime = true
            prevTimeMs = timeMs
            prevDistance = distancePx
            return
        }
        val dt = timeMs - prevTimeMs
        if (dt > 0.0) {
            // dt so small it rounds to zero as a float would divide by zero; the result is dropped
            // instead, and the old speed stands.
            val raw = (distancePx - prevDistance) / dt.toFloat() * 1000f
            if (raw.isFinite()) {
                val k = (1.0 - exp(-dt / SPEED_TAU_MS)).toFloat()
                speedPxPerS += (raw - speedPxPerS) * k
            }
        }
        prevTimeMs = timeMs
        prevDistance = distancePx
    }

    /** 0..1, with [fallback] standing in for a NaN the file could not answer. */
    private fun unit(v: Float, fallback: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else fallback
    private fun finite(v: Float, fallback: Float): Float = if (v.isFinite()) v else fallback

    private companion object {
        /** The speed filter's time constant, in milliseconds. */
        const val SPEED_TAU_MS = 50.0
    }
}

/** Degrees to radians, the same way the rest of the engine does it (`StrokeSmoother`). */
private fun degToRad(deg: Float): Float = deg * PI.toFloat() / 180f

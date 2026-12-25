package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.brush.mediaScale
import cc.joycreator.joybrush.core.brush.scaled
import cc.joycreator.joybrush.core.chrome.Footprint
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.media.DOC_PX_PER_MM
import cc.joycreator.joybrush.core.media.MediaInput
import cc.joycreator.joybrush.core.media.opaquePaint
import cc.joycreator.joybrush.core.media.stickContact
import cc.joycreator.joybrush.core.media.stickInk
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The plain line that stands in for pencil and oil while a held shape is dragged (JB-2.11c). They are taken off and laid
 * again whole for every drawing (about 230 ms for Proto Pencil on the Note 9, nearly all of it in the rebuilding, not in the
 * marks); a plain line of their width and colour is as quick as ink. Never what stays: [ShapeHold]. Watercolour keeps up by itself.
 */
object ShapeDraft {
    /** Off: as before 2026-12-25, for the bench's comparison. */
    @Volatile var on = true

    fun heavy(p: BrushPreset?): Boolean = on && p?.engine == ENGINE_MEDIA && p.media?.medium != MEDIUM_WET

    /** The colour [p] shows when it paints with [argb], as wide as it marks where the hand of [samples] presses and lighter. */
    fun of(p: BrushPreset, samples: List<PenSample>, argb: Int): JbCanvasView.Brush {
        val pen = samples.getOrNull(samples.size / 2) ?: Footprint.held(p, 0f)
        val press = if (pen.pressure.isFinite()) pen.pressure.coerceIn(0.05f, 1f) else 1f
        // A plain line grows evenly with pressure: it goes through the brush's own width at this press and at half of it.
        val light = press / 2
        val there = across(p, pen, press); val less = across(p, pen, light)
        val slope = ((there - less) / (press - light)).coerceAtLeast(0f)
        val size = (there + slope * (1 - press)).coerceIn(2f, 400f)
        return JbCanvasView.Brush(argb = shown(p, argb), sizePx = size,
            minSizeFraction = ((there - slope * press) / size).coerceIn(0.05f, 1f), opacity = 0.95f, spacing = 0.08f)
    }

    /** How wide [p] marks with [pen] pressed to [press], in document px, across the narrow way: a flat or a knife is long along its lean. */
    internal fun across(p: BrushPreset, pen: PenSample, press: Float): Float {
        val held = pen.copy(pressure = press)
        val stick = p.media?.takeIf { it.medium == MEDIUM_DRY }?.scaled(p.mediaScale())?.stick
        if (stick != null) {
            val s = MediaInput.sample(p.response.apply(held), stick.tuning?.tiltReachDeg ?: MediaInput.REACH_DEG)
            // The point's own radius: the soft bell around it hardly shows. On its side the lead is as wide as its face.
            val c = stickContact(stick, s.tilt, s.p, toothMm = 0.05) ?: return 1f
            return (min(max(2 * c.r0, c.xMax - c.r0), 2 * c.h) * DOC_PX_PER_MM).toFloat().coerceAtLeast(1f)
        }
        val edge = Footprint.outline(p, held)
        return (0 until 12).minOf { k ->
            val a = k * PI / 12; val ux = cos(a); val uy = sin(a)
            edge.maxOf { it[0] * ux + it[1] * uy } - edge.minOf { it[0] * ux + it[1] * uy }
        }.toFloat()
    }

    /** [argb] as [p]'s paint shows it: oil never gets as dark or as pure as a screen colour, and a grey pencil is graphite. */
    internal fun shown(p: BrushPreset, argb: Int): Int {
        val rgb = DoubleArray(3) { (argb shr (16 - 8 * it) and 255) / 255.0 }
        val stick = p.media?.stick
        val look = if (stick != null) {
            val ink = stickInk(rgb, stick.rInf)
            if (ink.tinted) return argb
            DoubleArray(3) { ink.flakeR }
        } else opaquePaint(rgb).let { o -> DoubleArray(3) { val q = o.k[it] / o.s; 1 + q - sqrt(q * q + 2 * q) } }
        var out = argb and (255 shl 24)
        for (i in 0..2) {
            val v = if (look[i] <= 0.0031308) look[i] * 12.92 else 1.055 * look[i].pow(1 / 2.4) - 0.055
            out = out or ((v * 255).roundToInt().coerceIn(0, 255) shl (16 - 8 * i))
        }
        return out
    }
}

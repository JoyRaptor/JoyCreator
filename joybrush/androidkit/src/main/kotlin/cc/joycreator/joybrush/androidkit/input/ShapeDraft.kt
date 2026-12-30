package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.brush.mediaScale
import cc.joycreator.joybrush.core.brush.scaled
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.media.DOC_PX_PER_MM
import cc.joycreator.joybrush.core.media.MediaGround
import cc.joycreator.joybrush.core.media.MediaInput
import cc.joycreator.joybrush.core.media.MediaPaper
import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.PasteBrush
import cc.joycreator.joybrush.core.media.PasteStroke
import cc.joycreator.joybrush.core.media.Stick
import cc.joycreator.joybrush.core.media.StickMark
import cc.joycreator.joybrush.core.media.opaquePaint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The plain line that stands in for pencil and oil while a held shape is dragged (JB-2.11c). They are taken off and laid
 * again whole for every drawing (about 230 ms for Proto Pencil on the Note 9, nearly all of it in the rebuilding, not in the
 * marks); a plain line is as quick as ink. It must not jump when the paint itself arrives, so it is as wide at every point,
 * as strong and of the colour the paint will be there: a pencil's from how it marks this paper ([StickMark]), oil's from the
 * brush's own stroke builder. Never what stays: [ShapeHold]. Watercolour keeps up by itself. UI thread.
 */
object ShapeDraft {
    /** Off: as before 2026-12-25, for the bench's comparison. */
    @Volatile var on = true

    fun heavy(p: BrushPreset?): Boolean = on && p?.engine == ENGINE_MEDIA && p.media?.medium != MEDIUM_WET

    /** The plain [brush] and the points to draw with it: their pressure is only how wide the line is there. */
    class Line(val brush: JbCanvasView.Brush, val samples: List<PenSample>) {
        /** Document px at point [i]. */
        fun wide(i: Int) = brush.sizePx * samples[i].pressure
    }

    /** [p] painting [argb] along [samples] on [paper] (null: a smooth one) of the colour [paperArgb]. */
    fun of(p: BrushPreset, samples: List<PenSample>, argb: Int, paper: MediaPaper? = null, paperArgb: Int = -1): Line {
        val media = p.media?.scaled(p.mediaScale())
        val stick = media?.stick
        val paste = media?.paste
        val reach = stick?.tuning?.tiltReachDeg ?: MediaInput.REACH_DEG
        val pens = samples.map { MediaInput.sample(p.response.apply(it), reach) }
        val rgb = parts(argb)
        val wide: FloatArray
        val shown: DoubleArray
        val strong: Double
        if (stick != null && pens.isNotEmpty()) {
            val marks = marksOf(stick, rgb, pens, paper ?: SMOOTH, parts(paperArgb))
            wide = FloatArray(pens.size) { marks.wideAt(pens[it].p, crossing(pens, it)).toFloat() }
            val cover = MediaGround.leastCover(marks.middle, marks.paperRgb)
            strong = cover[3]
            shown = DoubleArray(3) { if (strong > 0) cover[it] / strong else rgb[it] }
        } else {
            wide = if (paste != null && pens.isNotEmpty()) wideOf(paste, pens) else FloatArray(pens.size) { p.size.base }
            // Oil never gets as dark or as pure as a screen colour.
            shown = opaquePaint(rgb).let { o -> DoubleArray(3) { val q = o.k[it] / o.s; screen(1 + q - sqrt(q * q + 2 * q)) } }
            strong = if (paste == null) 1.0 else solid(paste, pens)
        }
        val most = (wide.maxOrNull() ?: 2f).coerceIn(1.5f, 600f)
        return Line(
            JbCanvasView.Brush(argb = packed(shown), sizePx = most, minSizeFraction = 0f, opacity = strong.toFloat().coerceIn(.02f, 1f), spacing = .08f),
            samples.mapIndexed { i, s -> s.copy(pressure = (wide[i] / most).coerceIn(.02f, 1f)) },
        )
    }

    /** How much of the page oil hides, as the media lab measured it: a fan's hairs stand apart, a flat's when hardly pressed. */
    private fun solid(b: PasteBrush, pens: List<MediaSample>): Double = when {
        b.blade || b.shape != 1 -> .98
        b.hairDepth >= .8 -> .75
        b.hairDepth >= .3 && pens.sumOf { it.p } < .43 * pens.size -> .65
        else -> .98
    }

    /** How a pencil marks at [low], half way and [high]: worked out once for a shape, not for each of its drawings. */
    private class Marks(
        val stick: Stick, val rgb: DoubleArray, val tilt: Double, val low: Double, val high: Double,
        val paper: MediaPaper, val paperRgb: DoubleArray,
    ) {
        // A paper keeps the table last asked for, and the paint's thread asks this one: work on a copy.
        private val own = MediaPaper(paper.hist, paper.toothMm, paper.compliance)
        private val press = listOf(low, (low + high) / 2, high)
        private val along = press.map { StickMark.of(stick, rgb, tilt, it, own, paperRgb) }
        private val across = if (tilt < SIDE_DOWN) along else press.map { StickMark.of(stick, rgb, tilt, it, own, paperRgb, crossing = true) }
        val middle: DoubleArray get() = along[1].shown

        fun wideAt(p: Double, crossing: Double): Double {
            val at = if (high > low) ((p - low) / (high - low) * 2).coerceIn(0.0, 2.0) else 1.0
            val i = min(1, floor(at).toInt())
            val f = at - i
            fun of(m: List<StickMark>) = m[i].wideMm * (1 - f) + m[i + 1].wideMm * f
            return (of(along) * (1 - crossing) + of(across) * crossing) * DOC_PX_PER_MM
        }

        fun serves(s: Stick, c: DoubleArray, t: Double, lo: Double, hi: Double, on: MediaPaper, bg: DoubleArray) =
            paper === on && t == tilt && lo == low && hi == high && c.contentEquals(rgb) && bg.contentEquals(paperRgb) && s == stick
    }

    private var kept: Marks? = null

    private fun marksOf(stick: Stick, rgb: DoubleArray, pens: List<MediaSample>, paper: MediaPaper, paperRgb: DoubleArray): Marks {
        // In steps, so a trembling hand asks for the same ones; lighter than a tenth leaves next to nothing.
        val low = max(.1, floor(pens.minOf { it.p } * 10) / 10)
        val high = max(low, ceil(pens.maxOf { it.p } * 10) / 10)
        val tilt = (pens.sumOf { it.tilt } / pens.size * 20).roundToInt() / 20.0
        return kept?.takeIf { it.serves(stick, rgb, tilt, low, high, paper, paperRgb) }
            ?: Marks(stick, rgb, tilt, low, high, paper, paperRgb).also { kept = it }
    }

    /** 0: the pen goes the way the barrel leans at [i]; 1: across it. */
    private fun crossing(pens: List<MediaSample>, i: Int): Double {
        val a = pens[max(0, i - 1)]
        val b = pens[min(pens.lastIndex, i + 1)]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val d = hypot(dx, dy)
        return if (d < 1e-6) 0.0 else ((dx * sin(pens[i].az) - dy * cos(pens[i].az)) / d).pow(2)
    }

    /** How wide oil lies at each of [pens], in document px: the brush's own steps over them, nothing laid. */
    private fun wideOf(brush: PasteBrush, pens: List<MediaSample>): FloatArray {
        val steps = PasteStroke(brush, DOC_PX_PER_MM, 1.0)
        val every = max(1, pens.size / 90)
        val out = FloatArray(pens.size) { -1f }
        for (i in pens.indices) {
            if (i % every != 0 && i != pens.lastIndex) continue
            steps.add(pens[i])
            val s = steps.take().lastOrNull() ?: continue
            val from = pens[max(0, i - every)]
            val dx = pens[i].x - from.x
            val dy = pens[i].y - from.y
            val d = hypot(dx, dy)
            val mm = if (brush.blade && d > 1e-6) {
                val across = abs(s.bladeDirX * dy - s.bladeDirY * dx) / d
                val along = abs(s.bladeDirX * dx + s.bladeDirY * dy) / d
                across * (s.bladeLen ?: brush.bladeLenMm) + along * 2 * (s.bladeHalf ?: brush.bladeHalfMm)
            } else 2 * s.halfW * (if (brush.hairDepth >= .8) .87 else 1.0)   // a fan's outer hairs hardly show
            out[i] = (mm * DOC_PX_PER_MM).toFloat().coerceAtLeast(1f)
        }
        // The points between, and those before the first step.
        var before = -1
        for (i in out.indices) if (out[i] >= 0) {
            for (k in before + 1 until i) out[k] = if (before < 0) out[i] else out[before] + (out[i] - out[before]) * (k - before) / (i - before)
            before = i
        }
        for (k in before + 1 until out.size) out[k] = if (before < 0) (brush.widthMm * DOC_PX_PER_MM).toFloat() else out[before]
        return out
    }

    /** From here a pencil's side is down, and it marks wider one way than the other. */
    private const val SIDE_DOWN = .7
    private val SMOOTH = MediaPaper(DoubleArray(256).also { it[255] = 1.0 }, .01, .3)

    private fun parts(argb: Int) = DoubleArray(3) { (argb shr (16 - 8 * it) and 255) / 255.0 }
    private fun packed(rgb: DoubleArray): Int {
        var all = 255 shl 24
        for (i in 0..2) all = all or ((rgb[i] * 255).roundToInt().coerceIn(0, 255) shl (16 - 8 * i))
        return all
    }
    private fun screen(v: Double) = if (v <= .0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - .055
}

package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.chrome.Footprint
import cc.joycreator.joybrush.core.input.PenSample
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The plain line that stands in for pencil and oil while a held shape is dragged (JB-2.11c). They are taken off and laid
 * again whole for every drawing (about 230 ms for Proto Pencil on the Note 9, nearly all of it in the rebuilding, not in the
 * marks); a plain line of about their width is as quick as ink. Never what stays: [ShapeHold]. Watercolour keeps up by itself.
 */
object ShapeDraft {
    /** Off: as before 2026-12-25, for the bench's comparison. */
    @Volatile var on = true

    fun heavy(p: BrushPreset?): Boolean = on && p?.engine == ENGINE_MEDIA && p.media?.medium != MEDIUM_WET

    /** As wide as [p] marks with the pen held as in the middle of [samples]; a little of the hand's pressure shows. */
    fun of(p: BrushPreset, samples: List<PenSample>): JbCanvasView.Brush {
        val pen = samples.getOrNull(samples.size / 2) ?: Footprint.held(p, 0f)
        val edge = Footprint.outline(p, pen)
        // Across the narrow way: a flat or a knife is long along its lean.
        val across = (0 until 12).minOf { k ->
            val a = k * PI / 12; val ux = cos(a); val uy = sin(a)
            edge.maxOf { it[0] * ux + it[1] * uy } - edge.minOf { it[0] * ux + it[1] * uy }
        }.toFloat()
        val press = if (pen.pressure.isFinite()) pen.pressure.coerceIn(0f, 1f) else 1f
        return JbCanvasView.Brush(sizePx = (across / (LEAST + (1 - LEAST) * press)).coerceIn(2f, 400f), minSizeFraction = LEAST,
            opacity = 0.95f, spacing = 0.08f)
    }

    private const val LEAST = 0.6f
}

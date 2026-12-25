package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.chrome.Footprint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The plain line that stands in for realistic paint while a held shape is dragged (JB-2.11c). Pencil, watercolour and oil are
 * taken off and laid again whole for every drawing (about 230 ms for Proto Pencil on the Note 9, nearly all of it in the
 * rebuilding, not in the marks); a plain line of about their width is as quick as ink. Never what stays: [ShapeHold].
 */
object ShapeDraft {
    /** Off: as before 2026-12-25, for the bench's comparison. */
    @Volatile var on = true

    fun heavy(p: BrushPreset?): Boolean = on && p?.engine == ENGINE_MEDIA

    fun of(p: BrushPreset): JbCanvasView.Brush {
        val edge = Footprint.outline(p, Footprint.held(p, 0.5f))
        // Across the narrow way: a flat or a knife is long along its lean.
        val across = (0 until 12).minOf { k ->
            val a = k * PI / 12; val ux = cos(a); val uy = sin(a)
            edge.maxOf { it[0] * ux + it[1] * uy } - edge.minOf { it[0] * ux + it[1] * uy }
        }.toFloat()
        val medium = p.media?.medium
        return JbCanvasView.Brush(sizePx = across.coerceIn(2f, 400f), minSizeFraction = if (medium == MEDIUM_PASTE) 0.6f else 0.3f,
            opacity = when (medium) { MEDIUM_PASTE -> 0.9f; MEDIUM_DRY -> 0.6f; else -> 0.45f }, spacing = 0.08f)
    }
}

package cc.joycreator.joybrush.android.fill

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.fill.GradientShade
import kotlin.math.hypot

/**
 * GOTO-a: what the paint bucket fills with. Held on the bucket (its settings pop-up), kept between sessions.
 *
 * - [kind] SOLID is the bucket as it always was (one colour, tap a closed shape): the old behaviour stays the default.
 *   LINEAR and RADIAL fill with a gradient: colour 1 is always the brush colour, then [extras] in order.
 * - [area] SHAPE fills the closed shape under the tap (or where a drag starts); LAYER fills the whole page of the layer.
 *   A paint selection, when one is up, is what gets filled whichever is set.
 */
data class BucketSettings(
    val kind: Kind = Kind.SOLID,
    val area: Area = Area.SHAPE,
    val extras: List<Int> = listOf(DEFAULT_SECOND),
) {
    enum class Kind { SOLID, LINEAR, RADIAL }
    enum class Area { SHAPE, LAYER }

    val gradient: Boolean get() = kind != Kind.SOLID

    /** All the colours, the brush colour first (two to [MAX_COLOURS]). */
    fun colours(brush: Int): List<Int> = listOf(brush) + extras.ifEmpty { listOf(DEFAULT_SECOND) }

    /** The gradient along a dragged line, document px: colour 1 where the drag started. */
    fun shadeAlong(brush: Int, x0: Float, y0: Float, x1: Float, y1: Float): GradientShade =
        GradientShade(shadeKind(), x0.toDouble(), y0.toDouble(), x1.toDouble(), y1.toDouble(), GradientShade.even(colours(brush)))

    /**
     * The gradient for a plain tap, laid over [bounds] (the shape, the selection or the page): top to bottom for LINEAR
     * (the way a sky or a shadow usually runs), centre out to the farthest corner for RADIAL.
     */
    fun shadeOver(brush: Int, bounds: RectPx): GradientShade {
        val cx = bounds.x + bounds.w / 2f
        return if (kind == Kind.RADIAL) {
            val cy = bounds.y + bounds.h / 2f
            val r = hypot(bounds.w / 2f, bounds.h / 2f)
            shadeAlong(brush, cx, cy, cx + r, cy)
        } else shadeAlong(brush, cx, bounds.y.toFloat(), cx, (bounds.y + bounds.h).toFloat())
    }

    private fun shadeKind() = if (kind == Kind.RADIAL) GradientShade.Kind.RADIAL else GradientShade.Kind.LINEAR

    fun withExtra(argb: Int): BucketSettings = if (extras.size + 1 >= MAX_COLOURS) this else copy(extras = extras + argb)
    fun withoutExtra(i: Int): BucketSettings = if (extras.size <= 1 || i !in extras.indices) this else copy(extras = extras.filterIndexed { k, _ -> k != i })
    fun withExtraAt(i: Int, argb: Int): BucketSettings = if (i !in extras.indices) this else copy(extras = extras.mapIndexed { k, c -> if (k == i) argb else c })

    /** One line for the preferences file: `kind;area;c1,c2,...` (hex colours). */
    fun encode(): String = "${kind.name};${area.name};" + extras.joinToString(",") { Integer.toHexString(it) }

    companion object {
        /** Four colours in all: the brush colour and three more. Enough for a sky; the row still fits one hand. */
        const val MAX_COLOURS = 4
        const val DEFAULT_SECOND = 0xFFFFFFFF.toInt()

        /** Anything unreadable falls back to the plain bucket, never a crash on opening JoyBrush. */
        fun decode(line: String?): BucketSettings {
            if (line.isNullOrBlank()) return BucketSettings()
            val parts = line.split(';')
            val kind = Kind.entries.firstOrNull { it.name == parts.getOrNull(0) } ?: Kind.SOLID
            val area = Area.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: Area.SHAPE
            val extras = parts.getOrNull(2).orEmpty().split(',').mapNotNull { it.trim().toLongOrNull(16)?.toInt() }
                .take(MAX_COLOURS - 1).ifEmpty { listOf(DEFAULT_SECOND) }
            return BucketSettings(kind, area, extras)
        }
    }
}

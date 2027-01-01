package cc.joycreator.joybrush.androidkit.gl

/**
 * JB-maskaids: what helps the person see a mask while the brush is on it, as Studio's mask drawers do: a hairline along the
 * edge of what it hides, and the hidden part still faintly there. On the screen only ([GlPaintEngine.drawDisplay]): no file,
 * export, thumbnail or merge ever asks for it.
 */
class MaskAid(
    /** The layer whose mask the brush is on. */
    val layerId: String,
    val outline: Boolean,
    val faint: Boolean,
    /** The hairline's width on the screen, px. */
    val linePx: Float,
) {
    /** The least the mask may hide that layer to. */
    fun least(layer: String): Float = if (faint && layer == layerId) FAINT else 0f

    companion object {
        /** How much of the hidden part still shows; Studio's own number (MaskAids.FAINT). */
        const val FAINT = 1f / 3f

        /** The aid for this moment, or null: only while the brush is on the mask, and only what is ticked. */
        fun of(onMask: Boolean, layerId: String, outline: Boolean, faint: Boolean, linePx: Float): MaskAid? =
            if (onMask && (outline || faint)) MaskAid(layerId, outline, faint, linePx) else null
    }
}

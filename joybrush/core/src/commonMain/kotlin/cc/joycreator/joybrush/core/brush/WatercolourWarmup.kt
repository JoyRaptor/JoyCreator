package cc.joycreator.joybrush.core.brush

/**
 * WC-COMPLETE, the cold first stroke. The Watercolour line's programs and images used to be prepared only once it was the
 * chosen brush, so picking it in the drawer and drawing at once waited for the phone to compile them (1.37 s for the
 * first frame after an install on the Note 9, 11-16). Every drawing that opens now warms them, whatever brush is in hand.
 */
object WatercolourWarmup {
    /** The settings to warm: the chosen brush's when it is a watercolour line, else the first shipped one, else none. */
    fun specFor(selected: BrushPreset?, builtIn: List<BrushPreset>): WatercolourSpec? {
        val brush = selected?.takeIf { it.isWatercolourLine() } ?: builtIn.firstOrNull { it.isWatercolourLine() } ?: return null
        return runCatching { brush.watercolourRuntime() }.getOrNull()
    }

    private fun BrushPreset.isWatercolourLine() = engine == ENGINE_WATERCOLOUR && watercolour != null
}

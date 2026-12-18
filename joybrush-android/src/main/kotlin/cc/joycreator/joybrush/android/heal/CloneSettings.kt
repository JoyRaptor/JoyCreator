package cc.joycreator.joybrush.android.heal

/**
 * GOTO-e (12-17): the clone / heal button's settings, kept between sessions. [mode]: Clone copies exactly; Heal copies the
 * texture and takes the tone around; Spot heal needs no source (a tap or a short stroke over a spot). [sizePx] is the
 * brush's diameter in document pixels; [softness] 0 = hard edge .. 1 = fades from the centre.
 */
data class CloneSettings(val mode: Mode = Mode.CLONE, val sizePx: Int = 60, val softness: Float = 0.4f) {
    enum class Mode { CLONE, HEAL, SPOT }

    val radius: Double get() = sizePx / 2.0
    val hardness: Double get() = (1.0 - softness).coerceIn(0.0, 1.0)
    val needsSource: Boolean get() = mode != Mode.SPOT

    fun encode(): String = "${mode.name};$sizePx;$softness"

    companion object {
        const val MIN_SIZE = 4
        const val MAX_SIZE = 600

        fun decode(s: String?): CloneSettings {
            val p = s?.split(';') ?: return CloneSettings()
            return try {
                CloneSettings(Mode.valueOf(p[0]), p[1].toInt().coerceIn(MIN_SIZE, MAX_SIZE), p[2].toFloat().coerceIn(0f, 1f))
            } catch (_: Exception) { CloneSettings() }
        }
    }
}

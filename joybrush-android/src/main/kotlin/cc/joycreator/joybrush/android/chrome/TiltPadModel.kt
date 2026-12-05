package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.media.PaperSlope
import cc.joycreator.joybrush.core.media.PaperTilt
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/**
 * What the tilt pad shows and sends (UI-JBRAND §K "Tilt pad", owner 12-04), kept apart from drawing so it is tested
 * without a phone. Two modes, switched by the toggle at the pad's lower edge:
 *
 * - **Phone** (the start; toggle outlined): the puck shows the phone's tilt live. A finger on the pad overrides the
 *   phone for as long as it is held (the pad's slope wins while it is off the middle); let go and the pad sends level
 *   again, so the phone rules, and the puck glides back to where the phone's tilt puts it ([GLIDE_MS]).
 * - **Manual** (toggle on, cyan): the puck stays where it is put; a double tap levels it, as before.
 *
 * A phone with no tilt sensor starts in Manual and cannot leave it. Puck offsets are px from the pad's middle, screen
 * axes (y down), within [travel].
 */
class TiltPadModel(val hasSensor: Boolean, startPhone: Boolean = true) {

    enum class Mode { PHONE, MANUAL }

    var mode: Mode = if (hasSensor && startPhone) Mode.PHONE else Mode.MANUAL
        private set

    /** The puck the finger (or Manual) set, px. */
    var manualX = 0f; private set
    var manualY = 0f; private set

    /** The phone's slope in SCREEN axes, as the controller last reported it. */
    var phoneSlope: PaperSlope = PaperSlope.FLAT
        private set

    var touching = false
        private set

    /** Where the puck was when the finger let go in Phone mode, and when; the glide back runs from there. */
    private var glideFromX = 0f
    private var glideFromY = 0f
    private var glideStart = Long.MIN_VALUE

    /** Switches mode (the toggle). Returns false when the phone cannot feel tilt (the toggle stays switched off). */
    fun toggle(): Boolean {
        if (!hasSensor) return false
        mode = if (mode == Mode.PHONE) Mode.MANUAL else Mode.PHONE
        if (mode == Mode.PHONE) { manualX = 0f; manualY = 0f }
        return true
    }

    fun phoneMoved(screenSlope: PaperSlope) { phoneSlope = screenSlope }

    /** A finger lands at (dx, dy) px from the middle. Returns the pad slope to send. */
    fun down(dx: Float, dy: Float, travel: Float): PaperSlope { touching = true; return move(dx, dy, travel) }

    /** The finger moves. Returns the pad slope to send. */
    fun move(dx: Float, dy: Float, travel: Float): PaperSlope {
        val len = hypot(dx, dy)
        val k = if (len > travel && len > 0f) travel / len else 1f
        manualX = dx * k
        manualY = dy * k
        return PaperTilt.padToSlope(manualX, manualY, travel)
    }

    /**
     * The finger lets go at [now] ms. Manual: the puck stays, so its slope stands (returned again). Phone: the override
     * ends, the pad sends level so the phone rules, and the puck glides home.
     */
    fun up(now: Long, travel: Float): PaperSlope {
        touching = false
        if (mode == Mode.MANUAL) return PaperTilt.padToSlope(manualX, manualY, travel)
        glideFromX = manualX; glideFromY = manualY; glideStart = now
        manualX = 0f; manualY = 0f
        return PaperSlope.FLAT
    }

    /** Double tap in Manual: back to level. */
    fun level() { manualX = 0f; manualY = 0f }

    /** Where to draw the puck at [now] ms, px from the middle. */
    fun puck(now: Long, travel: Float): Pair<Float, Float> {
        if (mode == Mode.MANUAL || touching) return Pair(manualX, manualY)
        val (px, py) = slopeToPad(phoneSlope, travel)
        val t = if (glideStart == Long.MIN_VALUE) 1f else ((now - glideStart).toFloat() / GLIDE_MS).coerceIn(0f, 1f)
        if (t >= 1f) return Pair(px, py)
        val e = 1f - (1f - t) * (1f - t) * (1f - t)       // ease out
        return Pair(glideFromX + (px - glideFromX) * e, glideFromY + (py - glideFromY) * e)
    }

    /** True while the glide home is still running. */
    fun gliding(now: Long): Boolean = mode == Mode.PHONE && !touching && glideStart != Long.MIN_VALUE && now - glideStart < GLIDE_MS

    companion object {
        const val GLIDE_MS = 200L

        /**
         * The inverse of [PaperTilt.padToSlope]: where on a pad of [travel] the puck sits for [s]. A slope's length is
         * sin(90 degrees x amount^1.5), so amount = (asin(length) / 90 degrees)^(1/1.5).
         */
        fun slopeToPad(s: PaperSlope, travel: Float): Pair<Float, Float> {
            val len = hypot(s.x, s.y)
            if (len <= 0f || !len.isFinite()) return Pair(0f, 0f)
            val amount = (asin(min(1f, len).toDouble()) / (PI / 2)).pow(1.0 / 1.5).toFloat()
            val r = amount * travel
            return Pair(s.x / len * r, s.y / len * r)
        }
    }
}

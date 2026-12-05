package cc.joycreator.joybrush.core.tool

import kotlin.math.abs

/**
 * One drag on the strip's current-brush button (owner, 2026-12-04), from finger-down to finger-up:
 *
 * - drag up or down = the brush's size, live (the size button's own [SizeOpacityDrag] maths, so both feel the same);
 * - go sideways past [COLOUR_ENTER_DP] = the size change is cancelled (it snaps back to where it started) and the drag
 *   becomes the eyedropper: lift on the drawing to take the colour under the finger;
 * - come back inside [COLOUR_LEAVE_DP] = the colour pick is cancelled (nothing was taken) and the drag is the size
 *   scrubber again, starting from the original size where the finger re-entered, so nothing jumps.
 *
 * Holding still is the shell's business (it opens the brush's settings, as it always did); this class only answers
 * moves. No view, no clock, no platform type: offsets in, decisions out, unit-tested on a computer. Offsets are the TOTAL
 * since finger-down in screen px (+x right, +y down).
 */
class BrushButtonDrag(
    val startSize: Float,
    private val screenPerDoc: Float,
    density: Float = 1f,
) {
    enum class Mode { PENDING, SIZE, COLOUR }

    /** What one move did. [sizePx] is the size the brush should show now (the start size outside [Mode.SIZE]). */
    data class Step(val mode: Mode, val sizePx: Float, val sizeCancelled: Boolean = false, val colourCancelled: Boolean = false)

    /** What the lift means: a tap (never moved), keep the scrubbed size, or take the colour under the finger. */
    enum class Lift { TAP, KEEP_SIZE, TAKE_COLOUR }

    private val dp: Float = if (density.isFinite() && density > 0f) density else 1f
    private val enterPx = COLOUR_ENTER_DP * dp
    private val leavePx = COLOUR_LEAVE_DP * dp
    private val slopPx = START_DP * dp

    var mode: Mode = Mode.PENDING
        private set
    private var size: SizeOpacityDrag? = null
    private var anchorDy = 0f
    /** The finger has gone past the slop at least once: lifting is never a tap after that. */
    var moved = false
        private set

    val sizePx: Float get() = size?.size ?: startSize

    fun move(dx: Float, dy: Float): Step {
        if (!dx.isFinite() || !dy.isFinite()) return Step(mode, sizePx)
        if (mode == Mode.PENDING) {
            if (abs(dx) < slopPx && abs(dy) < slopPx) return Step(mode, startSize)
            moved = true
            if (abs(dx) > enterPx) { mode = Mode.COLOUR; return Step(mode, startSize) }
            startSize(dy)
        }
        return when (mode) {
            Mode.SIZE -> {
                if (abs(dx) > enterPx) {
                    mode = Mode.COLOUR
                    size = null
                    Step(mode, startSize, sizeCancelled = true)
                } else {
                    size?.move(-(dy - anchorDy), 0f)
                    Step(mode, sizePx)
                }
            }
            Mode.COLOUR -> {
                if (abs(dx) < leavePx) {
                    startSize(dy)
                    Step(mode, startSize, colourCancelled = true)
                } else Step(mode, startSize)
            }
            Mode.PENDING -> Step(mode, startSize)
        }
    }

    fun lift(): Lift = when (mode) {
        Mode.PENDING -> if (moved) Lift.KEEP_SIZE else Lift.TAP
        Mode.SIZE -> Lift.KEEP_SIZE
        Mode.COLOUR -> Lift.TAKE_COLOUR
    }

    private fun startSize(dy: Float) {
        mode = Mode.SIZE
        anchorDy = dy
        size = SizeOpacityDrag(startSize, 1f, screenPerDoc, dp)
    }

    companion object {
        /** Travel before the press is a drag at all (the hold for settings is cancelled from here). */
        const val START_DP = 8f
        /** Sideways from where the finger went down before the drag becomes the colour pick: past the strip's 40 dp. */
        const val COLOUR_ENTER_DP = 48f
        /** Back inside this and it is the size scrubber again; the gap stops a wobbling finger flickering between them. */
        const val COLOUR_LEAVE_DP = 36f
    }
}

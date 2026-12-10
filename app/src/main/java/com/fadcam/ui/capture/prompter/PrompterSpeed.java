package com.fadcam.ui.capture.prompter;

import com.fadcam.markdoc.DocScroll;

/**
 * DOC-1e: the teleprompter's speed sums (pure Java, PC-tested in tools/capture-tests). Speed is in lines a second,
 * signed (positive reads on, negative goes back), so it means the same at every word size and look.
 *
 * <p>The speed strip (owner pick A2) is a scrubber: the knob's distance from the strip's middle sets the speed, its side
 * the direction (below the middle reads on), the middle stops. The curve is the engine's
 * {@link DocScroll#speedFromScrubber}; this class adds its inverse (a fling or a key moves the knob), the steps for keys
 * and buttons, and the momentum a fling eases through.</p>
 */
public final class PrompterSpeed {

    private PrompterSpeed() {}

    /** Lines a second at the strip's end. */
    public static final float MAX_LPS = 8f;
    /** The strip's middle that stops (a share of its half length). */
    public static final float DEAD = 0.08f;
    /** One key press or button tap. */
    public static final float STEP = 0.25f;
    /** Play with no speed set starts here. */
    public static final float START_LPS = 1f;
    /** A finger let go slower than this is a drag, not a fling. */
    public static final float MIN_FLING_LPS = 0.5f;
    /** How long a fling takes to settle to the speed it set (seconds, time constant). */
    public static final float EASE_S = 0.3f;

    public static float clamp(float lps) {
        return Math.max(-MAX_LPS, Math.min(MAX_LPS, lps));
    }

    /** The knob {@code offset} px from the strip's middle (down positive) on a strip {@code half} px each way. */
    public static float fromStrip(float offset, float half) {
        return DocScroll.speedFromScrubber(offset, half, MAX_LPS, DEAD);
    }

    /** Where the knob sits for a speed: the inverse of {@link #fromStrip} (0 sits in the middle). */
    public static float toStrip(float lps, float half) {
        if (half <= 0f || lps == 0f) return 0f;
        float k = (float) Math.sqrt(Math.min(1f, Math.abs(lps) / MAX_LPS));
        return Math.signum(lps) * (DEAD + (1f - DEAD) * k) * half;
    }

    /** One step faster ({@code dir} 1) or slower (-1), on the step grid, kept in range; a step through 0 stops there. */
    public static float step(float lps, int dir) {
        float v = clamp(Math.round(lps / STEP) * STEP + dir * STEP);
        return Math.abs(v) < 1e-4f ? 0f : v;
    }

    /** A finger let go at {@code pxPerSec} (reading on positive): the speed it sets, or 0 for a drag. */
    public static float fromFling(float pxPerSec, float linePx) {
        if (linePx <= 0f) return 0f;
        float lps = pxPerSec / linePx;
        return Math.abs(lps) < MIN_FLING_LPS ? 0f : clamp(lps);
    }

    /** Momentum: {@code now} lines a second moves toward {@code target} over {@code dt} seconds. */
    public static float ease(float now, float target, float dt) {
        if (dt <= 0f) return now;
        float k = 1f - (float) Math.exp(-dt / EASE_S);
        float v = now + (target - now) * k;
        return Math.abs(v - target) < 0.02f ? target : v;      // a fiftieth of a line a second: settled
    }
}

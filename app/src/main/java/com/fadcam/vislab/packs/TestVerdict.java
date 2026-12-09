package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Locale;

/**
 * The test a pack element passes before it can be turned on (W1-P038), and its verdict. The element is built and drawn
 * by a real VisRenderer on VisLab's own GL thread ({@code ElementTester}), alone in a look, at {@link #W} x {@link #H},
 * with its knobs at their defaults and then all at their maximum. Every frame ends with glFinish, so the wall clock
 * covers the GPU's work. Its cost is the time over an empty look's, in the same place, so a slow phone or emulator is
 * not blamed on the element. Pure Java: the thresholds and the judging are tested on a plain JVM.
 */
public final class TestVerdict {

    /** Test picture size: about what a half-resolution layer covers on a phone held upright. */
    public static final int W = 360, H = 640;
    /** Frames drawn and thrown away first (the first one builds the program). */
    public static final int WARM = 2;
    /** Frames timed per pass; the middle one counts. */
    public static final int TIMED = 3;
    /** The most an element may add to a frame at the test size. A sound shader needs a few ms on a phone. */
    public static final float MAX_EXTRA_MS = 50f;
    /** The whole test (thread, build, every frame) must finish in this time, or a hung shader is assumed. */
    public static final long TIMEOUT_MS = 8000;

    public enum Outcome { PASSED, DID_NOT_BUILD, TOO_SLOW, TIMED_OUT }

    @NonNull public final Outcome outcome;
    /** For the log only. */
    @NonNull public final String detail;

    private TestVerdict(@NonNull Outcome outcome, @NonNull String detail) {
        this.outcome = outcome;
        this.detail = detail;
    }

    public boolean passed() {
        return outcome == Outcome.PASSED;
    }

    @NonNull
    public static TestVerdict timedOut() {
        return new TestVerdict(Outcome.TIMED_OUT, "no answer within " + TIMEOUT_MS + " ms");
    }

    @NonNull
    public static TestVerdict didNotBuild(@NonNull String why) {
        return new TestVerdict(Outcome.DID_NOT_BUILD, why);
    }

    /**
     * @param buildError the renderer's error while drawing the element, or null
     * @param emptyMs    frame times of an empty look
     * @param defaultsMs frame times with the element at its defaults
     * @param maxMs      frame times with every knob at its maximum
     */
    @NonNull
    public static TestVerdict judge(@Nullable String buildError, @NonNull float[] emptyMs, @NonNull float[] defaultsMs,
                                    @NonNull float[] maxMs) {
        if (buildError != null) return didNotBuild(buildError);
        if (emptyMs.length == 0 || defaultsMs.length == 0 || maxMs.length == 0) return didNotBuild("no frames were drawn");
        float base = median(emptyMs);
        float extra = Math.max(median(defaultsMs), median(maxMs)) - base;
        String d = String.format(Locale.ROOT, "empty %.1f ms, defaults %.1f ms, max %.1f ms, element adds %.1f ms (limit %.0f)",
                base, median(defaultsMs), median(maxMs), extra, MAX_EXTRA_MS);
        if (!(extra <= MAX_EXTRA_MS)) return new TestVerdict(Outcome.TOO_SLOW, d);
        return new TestVerdict(Outcome.PASSED, d);
    }

    static float median(@NonNull float[] v) {
        float[] s = v.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }
}

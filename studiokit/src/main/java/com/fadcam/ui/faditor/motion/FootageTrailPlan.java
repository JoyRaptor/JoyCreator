package com.fadcam.ui.faditor.motion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STU-7: a long trail on filmed video, built from the real earlier frames. The ONE answer the
 * preview and the export both draw: which earlier frames go into this output frame, and with what
 * weights.
 *
 * <p>Both hosts keep two rings of earlier frames, newest first: the <b>sharp</b> decoded frames,
 * and each frame's own one-frame smear (its {@link #ringShutter} gather, which covers exactly the
 * time since the frame before). Smear sums consecutive smeared frames, so the streak is continuous
 * with no gaps however fast the move; Copies draws the sharp frames nearest the
 * {@link MotionShutter.Controls#trailPoses} times alone; Both is half of each, as on rigid items.
 * Fade weighs every frame by its place in the window, Mix keeps that share of the sharp frame.</p>
 *
 * <p>Fenced: a frame before a span end or a source cut ({@code breaks}) is never used, nor any
 * frame past a jump back in time (a seek). Capped: a ring holds at most {@link #capacity} frames
 * (a GPU memory budget); a window that wants more is drawn shorter and {@link Plan#capped} says
 * so, so the card can tell the user.</p>
 */
public final class FootageTrailPlan {
    private FootageTrailPlan() {}

    /** GPU memory the earlier frames may take, all rings together. */
    public static final long BUDGET_BYTES = 96L << 20;
    /**
     * The longest time one smeared frame covers: frames further apart are never paired by the
     * flow (IndexedFootageMedia.MAX_GAP_US), so a frame after a longer stall or jump stands for
     * this much and leaves the rest of the gap empty.
     */
    public static final long MAX_COVER_US = 100_000L;
    /** Never more frames than a long trail can reach (32 frames). */
    public static final int MAX_FRAMES = MotionShutter.MAX_TRAIL_ANGLE / 360;

    /** One frame in the sum. {@code age} 0 is this frame, 1 the frame before, and so on. */
    public record Tap(int age, boolean smeared, double weight) {}

    /** The frames to sum, weights adding to 1; {@code capped} when the budget shortened it. */
    public record Plan(List<Tap> taps, boolean capped) {
        /** The oldest frame used, so a host knows how far back its ring must reach. */
        public int oldestAge() {
            int oldest = 0;
            for (Tap t : taps) oldest = Math.max(oldest, t.age());
            return oldest;
        }

        public boolean usesSmeared() {
            for (Tap t : taps) if (t.smeared() && t.weight() > 0) return true;
            return false;
        }

        public boolean usesSharp() {
            for (Tap t : taps) if (!t.smeared() && t.weight() > 0) return true;
            return false;
        }
    }

    /**
     * Does this shutter draw a trail on footage (else the one-frame route draws it)? Anything past
     * one frame: the one-frame route reaches one frame back only. A trail on footage always trails
     * behind, whatever the card's timing: no later frame exists yet while the video plays.
     */
    public static boolean wants(MotionShutter.Controls c) {
        return c != null && c.angle() > 360 && c.mixPercent() > 0;
    }

    /** The shutter each smeared ring frame is gathered with: one frame, trailing, plain. */
    public static MotionShutter.Controls ringShutter(MotionShutter.Controls c) {
        return new MotionShutter.Controls(360, MotionShutter.Timing.TRAILING, 0, 100, 0,
                MotionShutter.Look.SMEAR, c.copies());
    }

    /** How many earlier frames one ring may hold at {@code width} x {@code height}. */
    public static int capacity(int width, int height, MotionShutter.Look look) {
        long frame = Math.max(1L, (long) width * height * 4L);
        int rings = look == MotionShutter.Look.BOTH ? 2 : 1;
        long n = BUDGET_BYTES / (frame * rings);
        return (int) Math.max(1, Math.min(MAX_FRAMES, n));
    }

    /**
     * @param historyUs editor times of the earlier frames each ring holds, newest first
     *                  ({@code historyUs[0]} is the frame just before {@code centerUs})
     * @param capacity  most earlier frames a ring may hold ({@link #capacity})
     */
    public static Plan of(MotionShutter.Controls c, long centerUs, long periodUs, long[] historyUs,
                          int capacity, MotionBreaks breaks) {
        if (!wants(c) || periodUs <= 0) return sharpOnly();
        double openUs = centerUs - c.angle() * (double) periodUs / 360.0;
        MotionBreaks.Window window = breaks.splitWindow(centerUs, openUs, centerUs);
        if (!window.hasSamples()) return sharpOnly();
        double from = Math.max(openUs, window.openUs());

        // The earlier frames inside the window: newest first, stop at a fence or a seek.
        List<Long> times = new ArrayList<>();
        times.add(centerUs);
        boolean capped = false;
        long newer = centerUs;
        for (long t : historyUs) {
            if (t >= newer || t < window.firstValidUs()) break;
            // A sharp frame is a moment: it belongs from the window's open edge on.
            if (t < from - 1) break;
            if (times.size() - 1 >= capacity) { capped = true; break; }
            times.add(t);
            newer = t;
        }

        double[] smear = new double[times.size()];
        double[] sharp = new double[times.size()];
        if (c.look() != MotionShutter.Look.COPIES) {
            for (int age = 0; age < times.size(); age++) {
                // A smeared frame covers the time since the frame kept before it (coverUs), so a
                // frame the preview never drew leaves no hole and no extra weight.
                // Weighed by the part of that inside the window, so this frame always counts.
                long t = times.get(age);
                double start = Math.max(from, t - coverUs(times, age, historyUs, periodUs));
                double inside = t - start;
                double mid = (t + start) / 2.0;
                smear[age] = inside <= 0 ? 0 : c.fadeWeight((mid - openUs) / (centerUs - openUs)) * inside;
            }
            normalise(smear, c.look() == MotionShutter.Look.BOTH ? 0.5 : 1.0);
        }
        if (c.look() != MotionShutter.Look.SMEAR) {
            MotionShutter.Schedule poses = c.trailPoses(centerUs, periodUs, c.copies(), breaks);
            for (int i = 0; i < poses.timesUs().length; i++) {
                long pose = poses.timesUs()[i];
                int best = 0;
                for (int age = 1; age < times.size(); age++) {
                    if (Math.abs(times.get(age) - pose) < Math.abs(times.get(best) - pose)) best = age;
                }
                sharp[best] += poses.weights()[i];
            }
            normalise(sharp, c.look() == MotionShutter.Look.BOTH ? 0.5 : 1.0);
        }

        double mix = c.mixPercent() / 100.0;
        List<Tap> taps = new ArrayList<>();
        for (int age = 0; age < times.size(); age++) {
            double s = sharp[age] * mix + (age == 0 ? 1.0 - mix : 0.0);
            if (smear[age] > 0) taps.add(new Tap(age, true, smear[age] * mix));
            if (s > 0) taps.add(new Tap(age, false, s));
        }
        // Never an empty sum (a frame on the window's open edge): the sharp frame stands in.
        if (taps.isEmpty()) return sharpOnly();
        return new Plan(Collections.unmodifiableList(taps), capped);
    }

    /**
     * The time a smeared frame covers: back to the frame kept before it in the ring, which is
     * what its host gathered it over ({@link #smearPeriodUs}). One period for the oldest frame
     * kept, or when the frame before it is not later in time (a seek).
     */
    private static long coverUs(List<Long> times, int age, long[] historyUs, long periodUs) {
        long t = times.get(age);
        long older = age + 1 < times.size() ? times.get(age + 1)
                : age < historyUs.length ? historyUs[age] : Long.MIN_VALUE;
        long cover = older != Long.MIN_VALUE && older < t ? t - older : periodUs;
        return Math.min(cover, MAX_COVER_US);
    }

    /**
     * Do the frames a ring keeps still lead up to the frame at {@code currentUs}, the frame
     * before it being {@code priorUs} (both on the source's clock)? Only time running backwards
     * (a seek back, a loop) ends them. A gap does not: frames a busy preview never drew are
     * simply not in the ring, and {@link #of} picks the earlier frames by time. The ONE rule
     * both hosts use to drop their earlier frames.
     */
    public static boolean keeps(long priorUs, long currentUs) {
        return priorUs == Long.MIN_VALUE || currentUs > priorUs;
    }

    /**
     * The time a frame's own smear is gathered over: from the frame kept before it
     * ({@code priorUs}) to it ({@code currentUs}), on the source's clock, as editor time at
     * {@code speed}. 0 when there is none to gather from.
     */
    public static long smearPeriodUs(long priorUs, long currentUs, double speed) {
        if (priorUs == Long.MIN_VALUE || currentUs <= priorUs || !(speed > 0)) return 0;
        return Math.round((currentUs - priorUs) / speed);
    }

    private static Plan sharpOnly() {
        return new Plan(List.of(new Tap(0, false, 1.0)), false);
    }

    private static void normalise(double[] w, double total) {
        double sum = 0;
        for (double v : w) sum += v;
        if (sum <= 0) return;
        for (int i = 0; i < w.length; i++) w[i] = w[i] / sum * total;
    }
}

package com.fadcam.vislab.view;

import com.fadcam.vislab.gl.TickPlan;

/** HOV-visualstill: a picture too heavy for the phone gets less sharp, however few frames it makes; few quick ones change nothing. */
public final class SharpnessTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    private final Sharpness s = new Sharpness();
    private long now = 5_000_000_000L;

    /** Frames that each took so long themselves, one every {@code every} seconds, as the view passes them on. */
    SharpnessTest frames(int n, double took, double every) {
        for (int i = 0; i < n; i++) {
            now += (long) (every * 1e9);
            s.begin(false);
            if (s.frame(Math.min(0.1, every), took, now, true)) s.next(now);
        }
        return this;
    }

    SharpnessTest seconds(double seconds, double took, double every) { return frames((int) Math.round(seconds / every), took, every); }

    static SharpnessTest of() { return new SharpnessTest(); }

    long rest(double took) { return s.rest(took, Sharpness.REST_MS); }

    int is() { return Math.round(s.scale * 100); }

    public static void main(String[] a) {
        for (double took : new double[]{0.3, 0.4, 1, 4, 11}) {
            int is = of().frames(8, took, took + 0.01).is();
            check(is == 40, "each frame takes " + took + " s: after eight of them as light as can be, is " + is + " %");
        }
        check(of().frames(1, 2.5, 2.5).seconds(3, 0.01, 1 / 60.0).is() == 100, "one slow frame, then quick ones: sharp");
        check(of().frames(1, 2.5, 2.5).frames(4, 0.01, 1.5).is() == 100, "one slow frame, then few quick ones: sharp");
        check(of().frames(12, 0.01, 0.5).is() == 100, "two quick frames a second (a window just opened, hidden, half asleep): sharp");
        check(of().frames(3, 11, 11.01).seconds(40, 0.005, 1 / 60.0).is() > 60, "lighter again: it climbs back");

        // The first two after a surface, a size or a look is new are no slow ones, and get no wait
        SharpnessTest t = of();
        t.s.anew();
        check(t.frames(1, 9, 9).rest(9) == 0 && t.frames(1, 9, 9).rest(9) == 0 && t.is() == 100, "the first two after a new surface or size: not counted, no wait");
        check(t.frames(1, 0.01, 1.5).frames(1, 9, 9).is() == 100, "and they do not count with a later one");
        check(t.frames(1, 9, 9).is() == 40, "two slow ones after them do");
        t = of().frames(1, 9, 9);
        t.s.fresh();
        check(t.frames(2, 9, 9).is() == 100 && t.frames(2, 9, 9).is() == 40, "a new look: its two first, building, are not counted; the next two are");
        t = of().frames(1, 9, 9);
        t.s.begin(true);
        check(t.frames(1, 9, 9).is() == 100, "a slow one before a pause does not count with one after it");
        check(of().frames(30, 0, 1).is() == 100, "a picture that is kept (the lobby's clip) is not judged by it");

        // The turn for the others
        t = of();
        check(t.frames(1, 0.3, 0.3).rest(0.3) == 300, "after a slow frame as long as it took");
        check(t.frames(1, 11, 11).rest(11) == 500, "half a second at most");
        check(t.frames(1, 0.03, 0.03).rest(0.03) == 0, "none after a frame as on a phone");

        // The look's clock: a wait is skipped, never stretched
        long last = 0, at = 7_000_000_000L;
        double clock = 0;
        long tick = Long.MIN_VALUE;
        int most = 0;
        for (double wait : new double[]{0, 1 / 60.0, 0.5, 11.5, 0.3, 1 / 60.0, 2}) {
            at += Math.round(wait * 1e9);
            double gap = Sharpness.gap(last, at, wait), dt = Math.min(0.1, gap);
            last = at;
            clock += gap;
            if (gap > dt && tick != Long.MIN_VALUE) tick = Math.max(tick, TickPlan.tickOf(clock - dt));   // VisRenderer.skipTo
            TickPlan p = TickPlan.of(tick, TickPlan.tickOf(clock), 360);
            if (!p.jump) most = Math.max(most, p.ticks);
            tick = p.tick;
        }
        check(Math.abs(clock - 1 / 60.0 - (at - 7_000_000_000L) / 1e9) < 1e-6, "after every wait the look's clock is the real one: " + clock);
        check(most <= 7, "and a frame after a wait has no more to catch up than before: " + most + " steps");
        check(Sharpness.gap(at, at + 60_000_000_000L, 0.01) < 1.1, "a minute hidden or asleep: the look goes on from where it was, a second on at most");
        check(Sharpness.gap(at, at + 72_000_000_000L, 11.5) < 12.6, "the same after a slow frame: only that frame and its wait count");
        check(Sharpness.gap(0, at, 0) < 0.02, "after a pause it goes on with the next step");
        // As it was before, to the percent: frames a second, for how many seconds, and what that led to
        int[][] was = {{60, 1, 100}, {60, 10, 100}, {45, 1, 90}, {45, 10, 40}, {30, 1, 75}, {30, 10, 40}, {10, 5, 40}};
        for (int[] w : was) {
            int is = of().seconds(w[1] + 0.5, 1.0 / w[0], 1.0 / w[0]).is();
            check(is == w[2], w[0] + " frames a second for " + w[1] + " s: " + w[2] + " % as before, is " + is + " %");
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

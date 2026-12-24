package com.fadcam.ui.faditor.audio;

/** VOX-3d: the run time told before Apply and the time left on the bar, against what the Note 9 really took (queue 1402, 12-24). */
public final class StepCostsTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** Goes through a clean-up whose steps take {@code ms}, asking every second what is left. @return the worst error in s, after 8 s. */
    static double worst(StepCosts c, String chain, long soundMs, long[] ms, boolean old) {
        StepCosts.Run r = c.new Run(chain, soundMs);
        java.util.List<String> steps = StepCosts.of(chain);
        long all = 0, t = 0;
        for (long m : ms) all += m;
        double worst = 0;
        float[] was = {0f, 0.08f, 0.9f, 1f};     // the shares of noise removal until 12-24
        for (int i = 0; i < ms.length; i++) {
            r.next(steps.get(i), t);
            for (long in = 0; in < ms[i]; in += 1000) {
                float part = in / (float) ms[i], f = old ? was[i] + part * (was[i + 1] - was[i]) : r.whole(part);
                long now = t + in;
                if (now >= 8000 && f > 0.05f) worst = Math.max(worst, Math.abs(now * (1.0 - f) / f - (all - now)) / 1000);
            }
            t += ms[i];
        }
        r.done(t);
        return worst;
    }

    public static void main(String[] a) {
        String noise = VoiceCleanChains.NOISE, echo = VoiceCleanChains.ECHO, whole = VoiceCleanChains.ALL;
        long[] real = {2000, 71_300, 42_800};    // 7 minutes: reading, noise removal, saving; 116.1 s in all

        StepCosts c = new StepCosts();
        c.took(StepCosts.NOISE, 5000, 900);      // the preview's five seconds
        long told = c.wholeMs(noise, 420_000);
        check(Math.abs(told - 116_100) < 12_000, "before Apply: 7 minutes take 116 s, told " + told / 1000 + " s (was 160 s, \"about 3 min\")");
        double before = worst(new StepCosts(), noise, 420_000, real, true), now = worst(c, noise, 420_000, real, false);
        check(before > 30, "control: with the fixed shares the time left was " + Math.round(before) + " s out");
        check(now < 15, "the time left is never more than 15 s out (" + Math.round(now) + " s)");
        check(Math.abs(c.wholeMs(noise, 420_000) - 116_100) < 3000, "the next one is told to 3 s: " + c.wholeMs(noise, 420_000) + " ms");

        // A phone three times as fast, new to it: the preview alone tells.
        StepCosts fast = new StepCosts();
        fast.took(StepCosts.NOISE, 5000, 290);
        check(Math.abs(fast.wholeMs(noise, 3_600_000) - 340_000) < 60_000, "an hour on a phone three times as fast: " + fast.wholeMs(noise, 3_600_000) / 1000 + " s");
        long[] quick = {700, 24_000, 14_000};
        check(worst(fast, noise, 420_000, quick, false) < 5, "and its time left");

        // What a preview may and may not teach.
        String kept = c.keep();
        c.took(StepCosts.NOISE, 5000, 4000);
        c.took(StepCosts.SAVE + noise, 5000, 2000);
        c.took(StepCosts.READ, 5000, 900);
        check(kept.equals(c.keep()), "five seconds of a preview do not overrule seven minutes");
        c.took(StepCosts.NOISE, 420_000, 0);
        check(kept.equals(c.keep()), "a step that took no time teaches nothing");

        check(StepCosts.from(kept).keep().equals(kept) && StepCosts.from(kept).wholeMs(noise, 60_000) == c.wholeMs(noise, 60_000), "kept and read back the same: " + kept);
        check(StepCosts.from("noise=x,3;=;;save:a=5;echo=-4,9;listen=7.5,61000").keep().equals("listen=7.5,61000") && StepCosts.from(null).keep().isEmpty(),
                "what cannot be read is left out");

        for (String chain : new String[]{noise, echo, whole, VoiceCleanChains.WIND, VoiceCleanChains.ROOM, VoiceCleanChains.MIC}) {
            StepCosts.Run r = new StepCosts().new Run(chain, 60_000);
            float last = -1;
            boolean up = true;
            long t = 0;
            for (String s : StepCosts.of(chain)) {
                r.next(s, t += 100);
                for (float p : new float[]{-1f, 0f, 0.5f, 1f, 7f}) { float f = r.whole(p); up &= f >= last && f <= 1f; last = f; }
            }
            check(up && last == 1f, chain + ": the bar only goes up, to the end");
        }
        check(new StepCosts().wholeMs(noise, 0) == -1, "no sound, no figure");
        System.out.println("StepCostsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

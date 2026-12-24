package com.fadcam.ui.faditor.audio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * VOX-3d: what each step of a voice clean-up costs on this phone, in milliseconds of work per second of sound. It begins with
 * the Note 9's figures and learns from every step that is done, so the run time told before Apply and the time left on the bar
 * are this phone's own. With fixed shares the bar stood at 92 % while saving, a third of the work, was still to come (12-24,
 * Note 9: "about 30 s left" with 112 s to go). Plain arithmetic, no Android; StepCostsTest.
 */
final class StepCosts {
    static final String READ = "read", WIND_CUT = "windcut", NOISE = "noise", ECHO = "echo", LISTEN = "listen", MEASURE = "measure:", SAVE = "save:";
    /** Loading the models, starting FFmpeg: once for each clean-up, however long the sound. */
    static final long START_MS = 1500;
    /** Shorter than this, a step's start weighs more than its work: only the models, timed without their loading, are learned from it. */
    private static final long LONG_MS = 60_000;

    private static final class Cost {
        final double msPerS;
        final long heardMs;
        Cost(double msPerS, long heardMs) { this.msPerS = msPerS; this.heardMs = heardMs; }
    }

    private final Map<String, Cost> known = new HashMap<>();

    /** The steps of one clean-up, in their order. Measuring and saving run the chain's own filters, so they cost by chain. */
    static List<String> of(String chain) {
        List<VoiceCleanChains.Step> s = VoiceCleanChains.steps(chain);
        List<String> all = new ArrayList<>();
        all.add(READ);
        if (s.contains(VoiceCleanChains.Step.WIND_CUT)) all.add(WIND_CUT);
        if (s.contains(VoiceCleanChains.Step.NOISE)) all.add(NOISE);
        if (s.contains(VoiceCleanChains.Step.ECHO)) all.add(ECHO);
        if (s.contains(VoiceCleanChains.Step.ROOM)) all.add(LISTEN);
        if (s.contains(VoiceCleanChains.Step.LOUDNESS)) all.add(MEASURE + chain);
        all.add(SAVE + chain);
        return all;
    }

    /** The Note 9, 12-24. */
    private static double typical(String step) {
        if (step.equals(NOISE)) return 172;
        if (step.equals(ECHO)) return 250;
        if (step.equals(READ)) return 5;
        if (step.startsWith(MEASURE)) return 90;
        if (step.startsWith(SAVE)) return step.endsWith(VoiceCleanChains.ALL) || step.endsWith(VoiceCleanChains.WIND) ? 180 : 100;
        return 10;
    }

    private static boolean model(String step) { return step.equals(NOISE) || step.equals(ECHO); }

    /** A step has been done: {@code workMs} for {@code soundMs} of sound. */
    synchronized void took(String step, long soundMs, long workMs) {
        if (workMs <= 0 || soundMs < (model(step) ? 4000 : LONG_MS)) return;
        Cost old = known.get(step);
        double now = workMs * 1000.0 / soundMs;
        if (old != null && old.heardMs >= LONG_MS) {
            if (soundMs < LONG_MS) return;          // five seconds of a preview say less than the hour before them
            now = (old.msPerS + now) / 2;
        }
        known.put(step, new Cost(now, soundMs));
    }

    /** A step not done here yet costs what it did on the Note 9, by as much faster or slower as this phone has been so far. */
    synchronized double msPerS(String step) {
        Cost c = known.get(step);
        if (c != null) return c.msPerS;
        double mine = 0, note9 = 0;
        for (Map.Entry<String, Cost> e : known.entrySet()) {
            mine += e.getValue().msPerS;
            note9 += typical(e.getKey());
        }
        return typical(step) * (note9 > 0 ? mine / note9 : 1);
    }

    /** How long the clean-up of {@code soundMs} will take; -1 for no sound. */
    long wholeMs(String chain, long soundMs) {
        if (soundMs <= 0) return -1;
        double all = 0;
        for (String s : of(chain)) all += msPerS(s);
        return START_MS + Math.round(all * soundMs / 1000);
    }

    /** One clean-up under way: turns "this step, so far" into the share of all the work, and learns from each step done. */
    final class Run {
        private final List<String> steps;
        private final double[] from;
        private final long soundMs;
        private volatile int at = -1;
        private long beganMs;

        Run(String chain, long soundMs) {
            this.steps = of(chain);
            this.soundMs = soundMs;
            from = new double[steps.size() + 1];
            for (int i = 0; i < steps.size(); i++) from[i + 1] = from[i] + msPerS(steps.get(i));
        }

        /** The step before is done (and learned from), this one begins. */
        void next(String step, long nowMs) {
            done(nowMs);
            at = steps.indexOf(step);
            beganMs = nowMs;
        }

        /** Its model is loaded: the work begins here. */
        void loaded(long nowMs) { beganMs = nowMs; }

        void done(long nowMs) {
            if (at >= 0) took(steps.get(at), soundMs, nowMs - beganMs);
            at = -1;
        }

        /** 0..1 of the whole work, when this step is {@code part} done. */
        float whole(float part) {
            int i = at;
            if (i < 0) return 0f;
            double p = Math.max(0, Math.min(1, part));
            return (float) ((from[i] + p * (from[i + 1] - from[i])) / from[from.length - 1]);
        }
    }

    /** For keeping: "noise=172.0,420000;save:x=100.0,420000". */
    synchronized String keep() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Cost> e : new TreeMap<>(known).entrySet())
            b.append(b.length() > 0 ? ";" : "").append(e.getKey()).append('=').append(e.getValue().msPerS).append(',').append(e.getValue().heardMs);
        return b.toString();
    }

    /** What {@link #keep} gave; anything unreadable in it is left out. */
    static StepCosts from(String kept) {
        StepCosts c = new StepCosts();
        if (kept == null) return c;
        for (String one : kept.split(";")) {
            int eq = one.indexOf('='), comma = one.indexOf(',', eq + 1);
            if (eq <= 0 || comma < 0) continue;
            try {
                double ms = Double.parseDouble(one.substring(eq + 1, comma));
                long heard = Long.parseLong(one.substring(comma + 1));
                if (ms > 0 && ms < 60_000 && heard > 0) c.known.put(one.substring(0, eq), new Cost(ms, heard));
            } catch (NumberFormatException ignored) { }
        }
        return c;
    }
}

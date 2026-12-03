package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * When Joybot hops on options as they arrive (owner, 12-03): "sometimes", to make it feel cinematic and interactive. Not
 * every time: about four times in ten, never three arrivals in a row, never more than four arrivals without one, and the
 * kind varies (one hop, a double, now and then a flip). Pure Java.
 */
public final class JoybotHops {
    public enum Kind { HOP, DOUBLE, FLIP }

    /** One hop to play {@code delayMs} after the options started coming in. */
    public static final class Hop {
        public final long delayMs;
        public final Kind kind;
        Hop(long delayMs, Kind kind) { this.delayMs = delayMs; this.kind = kind; }
    }

    private final Random dice;
    private int streak, skipped;
    private Kind last;

    public JoybotHops(@NonNull Random dice) { this.dice = dice; }

    /** The hops for a set of {@code options} arriving one by one (every {@code gapMs}); empty most of the time. */
    @NonNull
    public List<Hop> arrive(int options, long gapMs) {
        List<Hop> out = new ArrayList<>(3);
        if (options < 2) return out;
        boolean hop = streak < 2 && (skipped >= 4 || dice.nextInt(100) < 40);
        if (!hop) { streak = 0; skipped++; return out; }
        streak++;
        skipped = 0;
        int n = Math.min(3, 1 + dice.nextInt(Math.min(3, options)));
        for (int i = 0; i < n; i++) {
            // each at about one of the arrivals, so he seems to land on them as they come
            long at = Math.max(0L, (long) (i * (options - 1) / Math.max(1, n - 1) * gapMs) + dice.nextInt(120));
            out.add(new Hop(n == 1 ? 120L + dice.nextInt(200) : at, kind()));
        }
        return out;
    }

    private Kind kind() {
        Kind k;
        int r = dice.nextInt(100);
        k = r < 10 ? Kind.FLIP : r < 45 ? Kind.DOUBLE : Kind.HOP;
        if (k == last && k != Kind.HOP) k = Kind.HOP;
        last = k;
        return k;
    }
}

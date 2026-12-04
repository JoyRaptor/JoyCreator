package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

/**
 * When Joybot reacts to options arriving (owner, 12-03: "he should sometimes hop on them as they come in, to make it
 * feel more cinematic and interactive"; 12-04: "too active, too much flipping ... think Pixar"). So: one gesture at
 * most per arrival, and only now and then. Either he hops over and lands on them, looks down at them and flies back to
 * his seat; or, when they are out of his reach, he perks up where he is (a crouch, a little spring, a soft landing)
 * and points down at them. About one arrival in three, never two arrivals running, never more than four without one,
 * never a flip. Pure Java.
 */
public final class JoybotHops {
    public enum Kind {
        /** Hops over, lands on top of them, points down at them, flies back. */
        LAND,
        /** Perks up on his seat and points down at them. */
        PERK
    }

    /** The gesture, {@code delayMs} after the options started coming in. */
    public static final class Hop {
        public final long delayMs;
        @NonNull public final Kind kind;
        Hop(long delayMs, @NonNull Kind kind) { this.delayMs = delayMs; this.kind = kind; }
    }

    static final int CHANCE_PERCENT = 35, MAX_QUIET = 4, LAND_PERCENT = 50;

    private final Random dice;
    private boolean last;
    private int quiet;

    public JoybotHops(@NonNull Random dice) { this.dice = dice; }

    /**
     * What he does as {@code options} arrive ({@code canLand}: they are on screen within his reach), or null to let them
     * be.
     */
    @Nullable
    public Hop arrive(int options, boolean canLand) {
        if (options < 2) return null;
        boolean go = !last && (quiet >= MAX_QUIET || dice.nextInt(100) < CHANCE_PERCENT);
        if (!go) { last = false; quiet++; return null; }
        last = true;
        quiet = 0;
        Kind k = canLand && dice.nextInt(100) < LAND_PERCENT ? Kind.LAND : Kind.PERK;
        return new Hop(260L + dice.nextInt(300), k);
    }
}

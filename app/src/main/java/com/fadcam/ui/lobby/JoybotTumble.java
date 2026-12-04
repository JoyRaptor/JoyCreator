package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * A flicked Joybot tumbles, drawn the way his art can draw it (owner, 12-04): his picture is a card that may only turn
 * like a clock hand, never flip about its other two axes ("that would give away that it's a card; the card needs to be
 * facing the user"). So the turn about his upright axis comes from his own drawings: the spin sheet draws him going
 * round (front, three-quarter, side, back and round again), and this says which of those drawings shows, at a rate set
 * by how fast he flies. The oops drawings carry the moments: the start of the throw ("whoa!") and each wall he hits
 * (eyes screwed shut). On top: a stretch along his flight and a pop toward the camera as he is thrown, both small.
 * The roll (the clock-hand turn) is the view's own rotation, in {@link JoybotView}'s toss. Pure Java.
 *
 * <p>Pixar, not a cheap cartoon (owner, 12-04): one clear turn that speeds up and slows with the throw, held drawings
 * for the big moments, and he always finishes facing you.</p>
 */
public final class JoybotTumble {

    /** Which drawings: his turn (spin sheet), or one of the oops sheet's alarmed poses. */
    public enum Sheet { SPIN, OOPS }

    /** What to show now. */
    public static final class Pose {
        @NonNull public Sheet sheet = Sheet.SPIN;
        /** The cell of that sheet. */
        public int cell = TURN[0];
        /** Stretch along his flight: 0 none, at most {@link #MAX_STRETCH}. Always a stretch, never a flip. */
        public float stretch;
        /** The flight's direction on screen, degrees (0 = right, 90 = down). */
        public float stretchDeg;
        /** Size toward the camera: 1 = his own size; a little more as he is thrown at you. Never below 1. */
        public float depth = 1f;
        /** Mirror the oops drawing (so he leans back against the way he is thrown). */
        public boolean mirror;
    }

    /** The spin sheet's turn: nine drawings a full turn round; 1 and 9 face front, 5 is his back. */
    public static final int[] TURN = {1, 2, 3, 4, 5, 6, 7, 8, 9};
    /** Oops: alarmed and leaning back (the throw), eyes screwed shut (a wall). */
    public static final int CELL_WHOA = 5, CELL_HIT = 7;
    public static final long WHOA_MS = 220L, HIT_MS = 170L;
    /** Turns a second at full speed; below {@link #SLOW_DP_S} he only finishes the turn he is on. */
    static final float MAX_TURNS = 1.6f, SETTLE_TURNS = .9f;
    static final float SLOW_DP_S = 260f, FULL_DP_S = 2200f;
    public static final float MAX_STRETCH = .14f, LAUNCH_DEPTH = .14f, HIT_DEPTH = .05f;
    static final long LAUNCH_MS = 520L;

    private final float dir;
    private float turn;                      // turns about his upright axis, 0 = facing front
    private long age;
    private long hitAt = -1L;
    private boolean settled;

    /** {@code vx}: the throw's sideways speed; he turns the way he is thrown. */
    public JoybotTumble(@NonNull Random dice, float vx) {
        this.dir = vx < 0 ? -1f : 1f;
        this.turn = 0f;
    }

    /** He hit a wall: his eyes screw shut a moment. */
    public void hit() { hitAt = age; }

    /** True once he faces front again and the throw has slowed. */
    public boolean settled() { return settled; }

    /**
     * Move on by {@code dtMs} with the flight's velocity {@code vxDp, vyDp} (dp a second); fill {@code out}.
     */
    public void advance(long dtMs, float vxDp, float vyDp, @NonNull Pose out) {
        age += Math.max(0L, dtMs);
        float dt = dtMs / 1000f;
        float speed = (float) Math.hypot(vxDp, vyDp);
        float k = Math.max(0f, Math.min(1f, (speed - SLOW_DP_S) / (FULL_DP_S - SLOW_DP_S)));
        float rate = MAX_TURNS * (float) Math.sqrt(k);              // eases in: a soft throw still turns visibly
        float whole = (float) Math.ceil(turn - 1e-4f);
        if (speed > SLOW_DP_S) {
            settled = false;
            turn += rate * dt;
        } else if (turn < whole - 1e-4f) {
            settled = false;                                       // slowing: finish the turn he is on
            turn = Math.min(whole, turn + Math.max(rate, SETTLE_TURNS) * dt);
        } else {
            turn = whole;
            settled = true;
        }
        // which drawing: the turn's place round the circle (reversed when he is thrown to the left)
        float frac = turn - (float) Math.floor(turn);
        int i = Math.min(TURN.length - 1, (int) (frac * TURN.length));
        out.sheet = Sheet.SPIN;
        out.cell = dir > 0 ? TURN[i] : TURN[TURN.length - 1 - i];
        out.mirror = false;
        if (age < WHOA_MS) {
            out.sheet = Sheet.OOPS;
            out.cell = CELL_WHOA;
            out.mirror = dir < 0;
        } else if (hitAt >= 0L && age - hitAt < HIT_MS) {
            out.sheet = Sheet.OOPS;
            out.cell = CELL_HIT;
            out.mirror = vxDp < 0;
        }
        out.stretch = MAX_STRETCH * Math.max(0f, Math.min(1f, speed / FULL_DP_S));
        out.stretchDeg = speed < 1f ? 0f : (float) Math.toDegrees(Math.atan2(vyDp, vxDp));
        float launch = age < LAUNCH_MS ? (float) Math.sin(Math.PI * age / (double) LAUNCH_MS) : 0f;
        float bump = hitAt >= 0L && age - hitAt < HIT_MS * 2 ? (float) Math.sin(Math.PI * (age - hitAt) / (HIT_MS * 2.0)) : 0f;
        out.depth = 1f + LAUNCH_DEPTH * launch + HIT_DEPTH * bump;
    }

    /** Turns so far (for tests). */
    float turns() { return turn; }
}

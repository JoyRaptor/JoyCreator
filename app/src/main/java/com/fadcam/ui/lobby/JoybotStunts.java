package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

/**
 * Joybot's show-off moves (BOT5-d, owner's picks of 12-10, B5): loop-the-loop, barrel roll, spin and salute. The backflip
 * he already does on a tap stays as it is. Each move is one clear gesture (Pixar, not a cartoon): a crouch to wind up,
 * up and toward you (twice his size at the top), the move, and down onto his seat with a plop and sparks, ending exactly
 * where and as he started. Pure Java: the times and shapes; {@link JoybotView#stunt} plays them.
 *
 * <p>His card only turns like a clock hand (owner, 12-04): the loop is a clock-hand turn as he goes round; the barrel
 * roll and the spin turn him with his own drawings of the turn (the spin sheet), the view only rolls a little; the
 * salute is his salute drawings.</p>
 */
public final class JoybotStunts {

    public enum Move { LOOP, BARREL, SPIN, SALUTE }

    /** Which of his sheets shows instead of what he is playing: none, his turn round (spin) or his salute. */
    public enum Sheet { NONE, SPIN, SALUTE }

    /** The sheets the moves draw from (names in his catalogue). */
    public static final String SPIN_ART = "spin", SALUTE_ART = "salute";

    public static final long CROUCH_MS = 260L, AIR_MS = 1900L, LAND_MS = 440L;
    public static final long TOTAL_MS = CROUCH_MS + AIR_MS + LAND_MS;
    /** How big he gets at the top, times his size (the owner's rule: big moves come toward you at 2 to 3 times). */
    public static final float PEAK = 2f;
    /** How far up and out he goes at most, dp (the options page's 110 up, 70 across). */
    static final float UP_DP = 110f, OUT_DP = 70f, LOOP_DP = 40f, BARREL_DP = 30f, BOB_DP = 10f;

    /** The spin sheet's turn round: 1 faces front, 5 is his back (as in {@link JoybotTumble#TURN}). */
    static final int[] TURN = {1, 2, 3, 4, 5, 6, 7, 8};
    /** The salute sheet once through: hand up, held, hand down (its in, loop and out). */
    static final int[] SALUTE = {0, 1, 2, 3, 4, 5, 5, 6, 6, 6, 7, 7, 8, 9, 3, 2, 1, 0};

    public static final int CROUCH = 0, AIR = 1, LAND = 2, DONE = 3;

    /** One moment of a move: offsets from his seat (px, y down), size, roll, squash, and which drawing. */
    public static final class Pose {
        public int phase;
        public float dx, dy, scale = 1f, rot, sx = 1f, sy = 1f;
        @NonNull public Sheet sheet = Sheet.NONE;
        public int cell;
        /** The landing's progress 0..1 while he plops, else -1 (sparks and a ring off his seat). */
        public float land = -1f;
    }

    @NonNull public final Move move;
    private final float dir, dp, up, out, loopR;

    /**
     * @param dir      +1 to show off toward the right (he sits on the left), -1 toward the left
     * @param roomUp   px he can rise above where he sits before his grown body leaves what he is in
     * @param roomSide px he can go out to that side before it does
     */
    public JoybotStunts(@NonNull Move move, float dir, float roomUp, float roomSide, float dp) {
        this.move = move;
        this.dir = dir < 0f ? -1f : 1f;
        this.dp = dp;
        float ru = Math.max(0f, roomUp), rs = Math.max(0f, roomSide);
        float r0 = move == Move.LOOP ? Math.min(LOOP_DP * dp, ru * .25f) : 0f;
        float swing = move == Move.BARREL ? Math.min(BARREL_DP * dp, rs * .3f) : 0f;
        out = Math.max(0f, Math.min(OUT_DP * dp, rs - r0 - swing));
        // the loop's far side swings back toward where he sat: never further back than his seat
        loopR = Math.min(r0, out * .9f);
        barrel = swing;
        bob = move == Move.BARREL ? Math.min(BOB_DP * dp, ru * .2f) : 0f;
        up = Math.max(0f, Math.min(UP_DP * dp, ru - 2f * loopR - bob));
    }

    /** The barrel roll's sideways swing and its corkscrew bob, px. */
    private final float barrel, bob;

    /** The move {@code t} ms after the crouch began. */
    @NonNull
    public Pose at(long t, @NonNull Pose p) {
        p.dx = p.dy = p.rot = 0f;
        p.scale = p.sx = p.sy = 1f;
        p.sheet = Sheet.NONE;
        p.cell = 0;
        p.land = -1f;
        if (t < CROUCH_MS) {
            // the wind-up: down into a crouch, held, ready to spring
            float v = Math.max(0f, t) / (float) CROUCH_MS, q = .11f * (float) Math.sin(Math.PI * .5f * v);
            p.phase = CROUCH;
            p.sx = 1f + q;
            p.sy = 1f - q;
            return p;
        }
        if (t < CROUCH_MS + AIR_MS) {
            float u = (t - CROUCH_MS) / (float) AIR_MS, lift = (float) Math.sin(Math.PI * u);
            p.phase = AIR;
            // the spring out of the crouch: squashed letting go, stretched on the way up
            float letGo = .11f * (1f - smooth(u / .06f));
            float st = u < .18f ? .09f * (float) Math.sin(Math.PI * u / .18f) : 0f;
            p.sx = 1f + letGo - st * .6f;
            p.sy = 1f - letGo + st;
            p.dx = dir * out * lift;
            p.dy = -up * lift;
            p.scale = 1f + (PEAK - 1f) * lift;
            float k = smooth((u - .2f) / .6f);
            switch (move) {
                case LOOP: {
                    double a = Math.PI * 2.0 * k;
                    p.dx += dir * (float) Math.sin(a) * loopR;
                    p.dy -= (float) (1.0 - Math.cos(a)) * loopR;
                    float r = -360f * dir * k;                         // round the loop as a clock hand, head first
                    p.rot = k >= 1f ? 0f : r;
                    break;
                }
                case BARREL: {
                    // over on his side and round: his drawn turn once round, a roll and a corkscrew swing
                    p.dx += dir * (float) Math.sin(Math.PI * k) * barrel;
                    p.dy += (float) Math.sin(Math.PI * 2.0 * k) * bob;
                    p.rot = dir * 28f * (float) Math.sin(Math.PI * 2.0 * k);
                    p.sheet = k > 0f && k < 1f ? Sheet.SPIN : Sheet.NONE;
                    p.cell = turnCell(dir > 0f ? k : 1f - k);
                    break;
                }
                case SPIN: {
                    // twice round on the spot at the top, speeding up and slowing down
                    float turns = 2f * easeIO(k);
                    p.sheet = k > 0f && k < 1f ? Sheet.SPIN : Sheet.NONE;
                    p.cell = turnCell(turns - (float) Math.floor(turns));
                    break;
                }
                case SALUTE: {
                    // hand up as he rises, held at the top, down as he comes back
                    int i = Math.min(SALUTE.length - 1, (int) (u * SALUTE.length));
                    p.sheet = Sheet.SALUTE;
                    p.cell = SALUTE[i];
                    break;
                }
                default: break;
            }
            return p;
        }
        if (t < TOTAL_MS) {
            float v = (t - CROUCH_MS - AIR_MS) / (float) LAND_MS;
            float q = (float) (Math.exp(-6.0 * v) * Math.cos(v * 18.0)) * (1f - smooth((v - .8f) / .2f));
            p.phase = LAND;
            p.sx = 1f + .18f * q;
            p.sy = 1f - .18f * q;
            p.land = v;
            return p;
        }
        p.phase = DONE;
        return p;
    }

    /** The drawing of his turn {@code f} of the way round (0 and 1 face front). */
    static int turnCell(float f) {
        int i = (int) Math.floor(f * TURN.length);
        return TURN[((i % TURN.length) + TURN.length) % TURN.length];
    }

    // ── which move ──────────────────────────────────────────────────────────

    /** Picks the next move: never the one before, only ones whose drawings are open. */
    public static final class Picker {
        private final Random dice;
        @Nullable private Move last;

        public Picker(@NonNull Random dice) { this.dice = dice; }

        /** Null when nothing can play (no drawings open and the loop was last). */
        @Nullable
        public Move next(boolean spinReady, boolean saluteReady) {
            Move[] all = Move.values();
            Move[] can = new Move[all.length];
            int n = 0;
            for (Move m : all) {
                if (m == last) continue;
                if ((m == Move.BARREL || m == Move.SPIN) && !spinReady) continue;
                if (m == Move.SALUTE && !saluteReady) continue;
                can[n++] = m;
            }
            if (n == 0) return null;
            last = can[dice.nextInt(n)];
            return last;
        }
    }

    static float easeIO(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    static float smooth(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }
}

package com.fadcam.vislab.gl;

/**
 * Which sprite frame one particle shows, worked out from its age alone (no per-particle state), so
 * a seek or an export lands on the same frame as playback. Three ways to play (loop, ping-pong,
 * random start frame), either at the sheet's frame rate or tied to the particle's life (the whole
 * sheet plays once from birth to death, a ping-pong goes there and back). The same maths is meant
 * to be ported to the particle shader, one atlas, no per-particle texture switch.
 * Pure Java: the JVM harness tests it.
 */
public final class ParticleSpriteFrames {

    public static final int LOOP = 0, PINGPONG = 1, RANDOM_START = 2;

    private ParticleSpriteFrames() {}

    /**
     * @param mode     LOOP, PINGPONG or RANDOM_START
     * @param n        frames in the play order
     * @param fps      sheet frames a second (ignored when {@code tieToLife})
     * @param age      seconds since the particle was born
     * @param life     the particle's whole life, seconds
     * @param seed     0..1, fixed per particle (RANDOM_START only)
     * @param tieToLife play the sheet once across the life
     * @return the position in the play order, 0..n-1
     */
    public static int frame(int mode, int n, float fps, float age, float life, float seed, boolean tieToLife) {
        if (n <= 1) return 0;
        if (!(age > 0f)) age = 0f;
        if (tieToLife) {
            if (!(life > 0f)) return 0;
            float p = Math.min(1f, age / life);
            if (mode == PINGPONG) {
                float q = p < 0.5f ? p * 2f : (1f - p) * 2f;     // up to the last frame at mid-life, back after
                return clamp(Math.round(q * (n - 1)), n);
            }
            return clamp((int) Math.floor(p * n), n);
        }
        if (!(fps > 0f)) return 0;
        long step = (long) Math.floor((double) age * fps);
        if (mode == RANDOM_START) {
            float s = seed < 0f ? 0f : (seed > 1f ? 1f : seed);
            step += Math.min(n - 1, (int) Math.floor(s * n));
        }
        return SpriteClock.wrap(step, n, mode == PINGPONG);
    }

    private static int clamp(int i, int n) {
        return i < 0 ? 0 : (i > n - 1 ? n - 1 : i);
    }
}

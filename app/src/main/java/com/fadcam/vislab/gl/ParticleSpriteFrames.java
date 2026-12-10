package com.fadcam.vislab.gl;

/**
 * Which sprite frame one particle shows, worked out from its age alone (no per-particle state), so
 * a seek or an export lands on the same frame as playback. Three ways to play (loop, ping-pong,
 * random start frame), either at the sheet's frame rate or tied to the particle's life (the whole
 * sheet plays once from birth to death, a ping-pong goes there and back). The same maths runs in
 * the particle shader ({@code particles.vert}, sprFrame, Look = Sprite): one atlas, no
 * per-particle texture switch. Change one, change both; ParticleSpriteTest checks a GLSL-style
 * float copy of it against this.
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

    // ------------------------------------------------------------------ the shader's side
    // particles.vert (PSPRITE) runs frame() per particle; these pack what it needs into uniforms.

    /** The Particles layer's Look value that draws the sprite sheet (types.json "look"). */
    public static final int SPRITE_LOOK = 9;
    /** Play-order entries the shader holds (uSprOrder, 32 vec4). */
    public static final int MAX_ORDER = 128;

    /** True when a Particles layer's Look knob picks the sprite sheet. */
    public static boolean isSpriteLook(float look) {
        return Math.round(look) == SPRITE_LOOK;
    }

    /**
     * The play order as the shader holds it: {@code order} as is when it fits, else MAX_ORDER
     * evenly spaced picks from it (see {@link #packedFps}, which keeps the loop's length).
     *
     * @param out MAX_ORDER floats, grid slots
     * @return entries used, 1..MAX_ORDER (0 when {@code order} is empty)
     */
    public static int packOrder(int[] order, float[] out) {
        int len = order.length;
        if (len == 0) return 0;
        int n = Math.min(len, MAX_ORDER);
        for (int i = 0; i < n; i++) out[i] = order[len <= MAX_ORDER ? i : (int) ((long) i * len / MAX_ORDER)];
        return n;
    }

    /**
     * Frames a second for the packed order: the knob's when set (above 0), else the sheet's;
     * slowed by the packing when a long order was thinned, so a loop lasts as long as the sheet's.
     */
    public static float packedFps(int orderLength, float sheetFps, float knobFps) {
        float fps = knobFps > 0f ? knobFps : sheetFps;
        if (orderLength > MAX_ORDER) fps *= (float) MAX_ORDER / orderLength;
        return fps;
    }

    /** The Play knob's mode; a clip made to play back and forth turns a plain loop into one. */
    public static int mode(int knob, boolean sheetPingpong) {
        int m = knob < LOOP || knob > RANDOM_START ? LOOP : knob;
        return m == LOOP && sheetPingpong ? PINGPONG : m;
    }

    private static int clamp(int i, int n) {
        return i < 0 ? 0 : (i > n - 1 ? n - 1 : i);
    }
}

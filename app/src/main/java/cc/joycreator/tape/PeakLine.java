package cc.joycreator.tape;

/**
 * The highest sample of a sound in every short piece of it (1 = the ceiling), and what a tape needs to know of it: whether the
 * sound goes over the ceiling at the volume it is set to, and how high its bands stand when they follow that volume. The bands
 * themselves only say how loud each is on average, which cannot tell a clipped peak. No Android in here.
 */
public final class PeakLine {
    /** Over by less than this is the ceiling itself, not over it. */
    public static final float CEILING = 1.0005f;
    /** Up to here a band that follows the volume stands exactly as high as it is loud; above, it bends so as not to touch. */
    private static final float BEND = 0.7f, ROOM = 0.25f;

    /** [0] is the pieces themselves; each next one holds the higher of every two of the one before. */
    private final float[][] up;

    public PeakLine(float[] pieces) {
        int levels = 1;
        for (int n = pieces.length; n > 64; n = (n + 1) >> 1) levels++;
        up = new float[levels][];
        up[0] = pieces;
        for (int l = 1; l < levels; l++) {
            float[] was = up[l - 1], now = new float[(was.length + 1) >> 1];
            for (int i = 0; i < now.length; i++) now[i] = 2 * i + 1 < was.length ? Math.max(was[2 * i], was[2 * i + 1]) : was[2 * i];
            up[l] = now;
        }
    }

    /** New pieces from {@code from} on, for a sound that is read stretch by stretch. */
    void put(int from, float[] pieces) {
        if (pieces.length == 0) return;
        System.arraycopy(pieces, 0, up[0], from, pieces.length);
        int a = from, b = from + pieces.length - 1;
        for (int l = 1; l < up.length; l++) {
            float[] was = up[l - 1], now = up[l];
            a >>= 1;
            b >>= 1;
            for (int i = a; i <= b; i++) now[i] = 2 * i + 1 < was.length ? Math.max(was[2 * i], was[2 * i + 1]) : was[2 * i];
        }
    }

    /** The pieces, as they are kept on the disk. */
    public float[] pieces() { return up[0]; }

    /** The highest sample of all of it. */
    public float loudest() {
        float m = 0;
        for (float v : up[up.length - 1]) m = Math.max(m, v);
        return m;
    }

    private float full = -1;

    /** What a band at its full height stands for: the loudest of it, or what a tape that is compared with another was made against. */
    public float full() { return full >= 0 ? full : loudest(); }

    void full(float f) { full = f; }

    /** The highest sample from piece {@code from} up to, not with, {@code to}; 0 where there is no sound. */
    public float max(int from, int to) {
        from = Math.max(0, from);
        to = Math.min(up[0].length, to);
        if (to <= from) return 0;
        int l = Math.max(0, Math.min(up.length - 1, 31 - Integer.numberOfLeadingZeros(to - from) - 2));   // a few reads, and hardly past the ends
        float m = 0;
        for (int i = from >> l; i <= (to - 1) >> l; i++) m = Math.max(m, up[l][i]);
        return m;
    }

    /**
     * How high a band stands when the tape follows the volume, 0 to 1 = the ceiling.
     *
     * @param v    as high as it stands without following
     * @param loud the sound's highest sample times its volume here
     * @param over whether the sound is over the ceiling here: only there may a band lie flat against it
     */
    public static float stand(float v, float loud, boolean over) {
        float h = v * loud;
        if (over && h >= 1f) return 1f;
        return h <= BEND ? h : BEND + ROOM * (1f - (float) Math.exp((BEND - h) / ROOM));
    }
}
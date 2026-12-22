package com.fadcam.ui.faditor.audio.fx;

/**
 * One band of the EQ card and the exact maths behind its curve (EQ-1). The graph draws {@link #db} and the processor runs
 * {@link #coefs}: the same numbers, so what is drawn is what is heard. RBJ cookbook shapes; the two cuts are 12 dB an
 * octave, with Q as their bump at the corner. No Android types.
 */
public final class EqBand {
    public static final int PEAK = 0, LOW_SHELF = 1, HIGH_SHELF = 2, LOW_CUT = 3, HIGH_CUT = 4, TYPES = 5;
    public static final int MAX = 8;
    public static final float MIN_HZ = 20f, MAX_HZ = 20000f, MAX_DB = 18f, MIN_Q = 0.3f, MAX_Q = 12f;

    public int type;
    public boolean on;
    public double hz, gainDb, q;

    public EqBand(int type, boolean on, double hz, double gainDb, double q) {
        this.type = type;
        this.on = on;
        this.hz = hz;
        this.gainDb = gainDb;
        this.q = q;
    }

    public EqBand copy() { return new EqBand(type, on, hz, gainDb, q); }

    /** A cut has no gain: up and down on the graph is its bump instead. */
    public static boolean isCut(int type) { return type == LOW_CUT || type == HIGH_CUT; }

    /** Nothing to do: off, or a bell or shelf at 0 dB. */
    public boolean flat() { return !on || (!isCut(type) && Math.abs(gainDb) < 1e-4); }

    /** b0 b1 b2 a1 a2, divided by a0, into {@code c}. */
    public void coefs(double rate, double[] c) { coefs(type, hz, gainDb, q, rate, c); }

    static void coefs(int type, double hz, double gainDb, double q, double rate, double[] c) {
        double w = 2 * Math.PI * Math.max(1, Math.min(hz, rate * 0.49)) / rate;
        double cos = Math.cos(w), sin = Math.sin(w), A = Math.pow(10, gainDb / 40), al = sin / (2 * Math.max(0.05, q));
        double b0, b1, b2, a0, a1, a2;
        switch (type) {
            case LOW_SHELF: {
                double r = 2 * Math.sqrt(A) * al;
                b0 = A * ((A + 1) - (A - 1) * cos + r); b1 = 2 * A * ((A - 1) - (A + 1) * cos); b2 = A * ((A + 1) - (A - 1) * cos - r);
                a0 = (A + 1) + (A - 1) * cos + r; a1 = -2 * ((A - 1) + (A + 1) * cos); a2 = (A + 1) + (A - 1) * cos - r;
                break;
            }
            case HIGH_SHELF: {
                double r = 2 * Math.sqrt(A) * al;
                b0 = A * ((A + 1) + (A - 1) * cos + r); b1 = -2 * A * ((A - 1) + (A + 1) * cos); b2 = A * ((A + 1) + (A - 1) * cos - r);
                a0 = (A + 1) - (A - 1) * cos + r; a1 = 2 * ((A - 1) - (A + 1) * cos); a2 = (A + 1) - (A - 1) * cos - r;
                break;
            }
            case LOW_CUT:
                b0 = (1 + cos) / 2; b1 = -(1 + cos); b2 = b0;
                a0 = 1 + al; a1 = -2 * cos; a2 = 1 - al;
                break;
            case HIGH_CUT:
                b0 = (1 - cos) / 2; b1 = 1 - cos; b2 = b0;
                a0 = 1 + al; a1 = -2 * cos; a2 = 1 - al;
                break;
            default:
                b0 = 1 + al * A; b1 = -2 * cos; b2 = 1 - al * A;
                a0 = 1 + al / A; a1 = -2 * cos; a2 = 1 - al / A;
        }
        c[0] = b0 / a0; c[1] = b1 / a0; c[2] = b2 / a0; c[3] = a1 / a0; c[4] = a2 / a0;
    }

    /** What this band does at {@code f}, dB. */
    public double db(double f, double rate) {
        if (flat()) return 0;
        double[] c = new double[5];
        coefs(rate, c);
        return db(c, f, rate);
    }

    static double db(double[] c, double f, double rate) {
        double w = 2 * Math.PI * f / rate, c1 = Math.cos(w), s1 = Math.sin(w), c2 = Math.cos(2 * w), s2 = Math.sin(2 * w);
        double nr = c[0] + c[1] * c1 + c[2] * c2, ni = c[1] * s1 + c[2] * s2;
        double dr = 1 + c[3] * c1 + c[4] * c2, di = c[3] * s1 + c[4] * s2;
        return 10 * Math.log10(Math.max(1e-20, (nr * nr + ni * ni) / (dr * dr + di * di)));
    }

    /** Every band together at {@code f}: in series, so their dB add. */
    public static double sumDb(EqBand[] bands, double f, double rate) {
        double s = 0;
        for (EqBand b : bands) s += b.db(f, rate);
        return s;
    }

    // ── the card's knobs ──

    /** Where the eight points start: four waiting on the line, four not there yet. */
    static final int[] DEF_TYPE = {LOW_SHELF, PEAK, PEAK, HIGH_SHELF, PEAK, PEAK, LOW_CUT, HIGH_CUT};
    static final float[] DEF_HZ = {120, 400, 2500, 8000, 200, 1000, 80, 14000};

    public static EqBand of(AudioFxCard card, int i) {
        return new EqBand(Math.round(card.get("t" + i)), card.get("o" + i) > 0.5f, card.get("f" + i), card.get("g" + i), card.get("q" + i));
    }

    public static EqBand[] all(AudioFxCard card) {
        EqBand[] b = new EqBand[MAX];
        for (int i = 0; i < MAX; i++) b[i] = of(card, i);
        return b;
    }

    /** The bands as they are at {@code ms} on the clip's own clock (EQ-1b). */
    public static EqBand[] all(AudioFxCard card, double ms) {
        if (!card.hasKeys()) return all(card);
        EqBand[] b = new EqBand[MAX];
        for (int i = 0; i < MAX; i++) b[i] = new EqBand(Math.round(card.get("t" + i)), card.get("o" + i) > 0.5f,
                card.getAt("f" + i, ms), card.getAt("g" + i, ms), card.getAt("q" + i, ms));
        return b;
    }

    /** Write a band back onto its card; with keys, its place, height and width go into the key at {@code ms}. */
    public void to(AudioFxCard card, int i, long ms) {
        card.set("t" + i, type);
        card.set("o" + i, on ? 1 : 0);
        card.setAt("f" + i, (float) hz, ms);
        card.setAt("g" + i, (float) gainDb, ms);
        card.setAt("q" + i, (float) q, ms);
    }

    /** Write a band back onto its card. */
    public void to(AudioFxCard card, int i) {
        card.set("t" + i, type);
        card.set("o" + i, on ? 1 : 0);
        card.set("f" + i, (float) hz);
        card.set("g" + i, (float) gainDb);
        card.set("q" + i, (float) q);
    }

    static AudioFxTypes.Param[] params() {
        AudioFxTypes.Param[] p = new AudioFxTypes.Param[MAX * 5 + 1];
        int n = 0;
        for (int i = 0; i < MAX; i++) {
            p[n++] = new AudioFxTypes.Param("t" + i, 0, TYPES - 1, DEF_TYPE[i]);
            p[n++] = new AudioFxTypes.Param("o" + i, 0, 1, i < 4 ? 1 : 0);
            p[n++] = new AudioFxTypes.Param("f" + i, MIN_HZ, MAX_HZ, DEF_HZ[i]).keyedByRatio();
            p[n++] = new AudioFxTypes.Param("g" + i, -MAX_DB, MAX_DB, 0).keyed();
            p[n++] = new AudioFxTypes.Param("q" + i, MIN_Q, MAX_Q, i == 1 || i == 2 || i == 4 || i == 5 ? 1f : 0.707f).keyedByRatio();
        }
        p[n] = new AudioFxTypes.Param("linear", 0, 1, 0);
        return p;
    }
}

package com.fadcam.ui.faditor.audio.fx;

/**
 * The eight bands of an EQ card with keys, as the sound goes by. The two keys around the present place are looked up once
 * and kept as numbers until the sound has passed one of them: the EQ asks some 700 times a second.
 * It gives what {@link EqBand#all(AudioFxCard, double)} gives, to the last bit. For a card that nobody changes meanwhile,
 * as those in a chain ({@link AudioFxCardChain} has copies of its own).
 */
final class EqKeys {
    private static final String[] NAMES = new String[EqBand.MAX * 3];
    static {
        for (int k = 0; k < NAMES.length; k++) NAMES[k] = "fgq".charAt(k % 3) + "" + k / 3;
    }

    private final AudioFxCard card;
    private final EqBand[] bands;
    /** Pitch, height and width of each band at the key before and at the one after. */
    private final float[] x = new float[EqBand.MAX * 3], y = new float[EqBand.MAX * 3];
    /** The keys' times: what is kept is right from the one up to the other. */
    private long from = 0, to = 0;
    /** Between two keys; else the bands stand still. */
    private boolean between;

    EqKeys(AudioFxCard card) {
        this.card = card;
        bands = EqBand.all(card);
    }

    /** The bands at {@code ms} on the clip's clock. The same objects every time: right until the next call. */
    EqBand[] at(double ms) {
        long at = (long) Math.floor(ms);
        boolean fresh = at < from || at >= to;
        if (fresh) find(at);
        if (!between && !fresh) return bands;
        double u = between ? Math.max(0, Math.min(1, (ms - from) / (to - from))) : 0;
        for (int i = 0, k = 0; i < bands.length; i++, k += 3) {
            EqBand b = bands[i];
            b.hz = ratio(k, u);
            b.gainDb = between ? (float) (x[k + 1] + (y[k + 1] - x[k + 1]) * u) : x[k + 1];
            b.q = ratio(k + 2, u);
        }
        return bands;
    }

    private float ratio(int k, double u) {
        float a = x[k], b = y[k];
        return !between || a == b ? a : (float) (a * Math.pow(b / a, u));   // both are above 0: a pitch, a width
    }

    private void find(long at) {
        Long before = card.keyUpTo(at), after = card.keyAfter(at);
        between = before != null && after != null;
        from = before == null ? Long.MIN_VALUE : before;
        to = after == null ? Long.MAX_VALUE : after;
        for (int k = 0; k < NAMES.length; k++) {
            x[k] = card.atKey(before != null ? before : after, NAMES[k]);
            if (between) y[k] = card.atKey(after, NAMES[k]);
        }
    }
}

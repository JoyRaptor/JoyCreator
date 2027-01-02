package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The land a song has made: bass, mids, highs and loudness averaged over each half second of its last 512 s, newest
 * first, and under that the same again seven times, each smoother than the one above. Every copy looks only backwards
 * from its moment, so land that has been made never changes. Parts that roll past (Snow mountains, Spruce trees) read it
 * with {@code land()} in common.glsl. Before the song began it holds a quiet, made-up past, so a look never starts flat.
 *
 * <p>Live (the room, the recorder) it is fed as the sound is heard ({@link #hear}). In Studio the song is a file, so it is
 * stood at a moment of it ({@link #stand}): the same land playing, scrubbed to or exported.</p>
 *
 * <p>The web pilot's {@code Land} (tools/vislab-web/vislab-engine.js) is the same, step for step. Plain Java:
 * {@code tools/jvm-harness/run-land.sh}.</p>
 */
public final class Land {

    /** Half seconds kept, copies of them, and numbers in each (bass, mids, highs, loudness). */
    public static final int ROWS = 1024, LEVELS = 8, BANDS = 4;
    /** Seconds of song in one row. */
    public static final double STEP = 0.5;

    /** {@link #LEVELS} lines of {@link #ROWS} times {@link #BANDS}: what the picture of it holds. */
    public final float[] rows = new float[ROWS * LEVELS * BANDS];

    private final double[] sum = new double[BANDS];
    private double held;            // seconds since the newest row ended
    private float rate = 1f;        // song seconds in one second of the look
    private boolean fresh;          // the rows changed since somebody took them
    @Nullable private Object stoodIn;
    private long stoodAt = Long.MIN_VALUE;

    public Land() {
        for (int k = 0; k < ROWS; k++) before(k, rows, k * BANDS);
        smooth();
    }

    /** What the row {@code k} rows before the song's start held: slow hills of sound, always the same. */
    static void before(long k, @NonNull float[] out, int o) {
        out[o] = (float) (0.24 + 0.3 * wave(k, 0.37, 1.0) * wave(k, 0.11, 4.0));
        out[o + 1] = (float) (0.22 + 0.3 * wave(k, 0.29, 2.6) * wave(k, 0.13, 0.7));
        out[o + 2] = (float) (0.2 + 0.26 * wave(k, 0.43, 5.1) * wave(k, 0.17, 2.2));
        out[o + 3] = (float) (0.22 + 0.42 * wave(k, 0.19, 0.4) * wave(k, 0.071, 1.9));
    }

    private static double wave(long k, double a, double b) {
        return 0.5 + 0.5 * Math.sin(k * a + b);
    }

    /** The sound goes on: it was {@code f} for {@code dt} seconds. */
    public void hear(@NonNull Features f, double dt) {
        rate = 1f;
        stoodIn = null;
        stoodAt = Long.MIN_VALUE;
        double left = Math.max(0, Math.min(2, dt));
        while (left > 0) {
            double d = Math.min(left, STEP - held);
            sum[0] += f.bass * d;
            sum[1] += f.mid * d;
            sum[2] += f.high * d;
            sum[3] += f.level * d;
            held += d;
            left -= d;
            if (held >= STEP - 1e-6) {
                System.arraycopy(rows, 0, rows, BANDS, (ROWS - 1) * BANDS);
                for (int i = 0; i < BANDS; i++) {
                    rows[i] = (float) (sum[i] / held);
                    sum[i] = 0;
                }
                held = 0;
                smooth();
            }
        }
    }

    /**
     * As it is {@code seconds} into a whole sound.
     *
     * @param halves the sound's half seconds from its start, {@link #BANDS} numbers each; kept by reference and never
     *               changed by its owner. Empty for silence
     * @param speed  song seconds in one second of the look (a clip's speed)
     */
    public void stand(@NonNull float[] halves, double seconds, float speed) {
        rate = speed > 0 ? speed : 1f;
        long done = (long) Math.floor(seconds / STEP + 1e-9);
        held = Math.max(0, seconds - done * STEP);
        if (stoodIn == halves && stoodAt == done) return;
        stoodIn = halves;
        stoodAt = done;
        int n = halves.length / BANDS;
        for (int k = 0; k < ROWS; k++) {
            long half = done - 1 - k;
            if (half < 0) before(-half - 1, rows, k * BANDS);
            else if (half < n) System.arraycopy(halves, (int) half * BANDS, rows, k * BANDS, BANDS);
            else java.util.Arrays.fill(rows, k * BANDS, (k + 1) * BANDS, 0f);
        }
        java.util.Arrays.fill(sum, 0);
        smooth();
    }

    /** Each copy from the one above it, with steps twice as long: a quarter, a half, a quarter, going back in time. */
    private void smooth() {
        float[] a = rows;
        int line = ROWS * BANDS, last = ROWS - 1;
        for (int l = 1; l < LEVELS; l++) {
            int from = (l - 1) * line, to = l * line, s = 1 << (l - 1);
            for (int k = 0; k < ROWS; k++) {
                int x = from + k * BANDS, y = from + Math.min(k + s, last) * BANDS, z = from + Math.min(k + 2 * s, last) * BANDS;
                int o = to + k * BANDS;
                for (int i = 0; i < BANDS; i++) a[o + i] = 0.25f * a[x + i] + 0.5f * a[y + i] + 0.25f * a[z + i];
            }
        }
        fresh = true;
    }

    /** Seconds since the newest row ended. */
    public double held() {
        return held;
    }

    /** Song seconds in one second of the look. */
    public float rate() {
        return rate;
    }

    /** True once after the rows changed. */
    public boolean takeFresh() {
        boolean f = fresh;
        fresh = false;
        return f;
    }

    /** The rows have to be sent again (the GPU lost its copy). */
    public void touch() {
        fresh = true;
    }
}

package com.fadcam.ui.faditor.audio.live;

import java.util.Arrays;

/**
 * Keeps the mixed lanes with the film. A little off (under 20 ms) is eased back by playing at most half a percent faster or
 * slower, which cannot be heard; more is put right at once, with a 5 ms cross-fade. Nothing is stopped or read again for it.
 */
public final class LaneFollower {
    static final int LIMIT = LaneMixer.RATE * 20 / 1000, FADE = LaneMixer.RATE * 5 / 1000;
    private static final int CLOSE = LaneMixer.RATE * 2 / 1000, KEEP = LaneMixer.RATE * 3 / 10, STEP = LaneMixer.RATE / 100;
    private static final double EASE = 0.005;

    private final LaneMixer mixer;
    /** Mixed sound from {@code first} on, {@code held} frames, a little of what has been played kept for going back. */
    private float[] tape = new float[(KEEP + LaneMixer.RATE / 5) * 2];
    private final float[] block = new float[STEP * 2];
    private long first;
    private int held;
    private double place = -1;
    private float loud;
    private int jumps;

    public LaneFollower(LaneMixer mixer) { this.mixer = mixer; }

    /** Times the sound was put right at once instead of eased. */
    public int jumps() { return jumps; }

    /** Where the last block ended on the film's time, or -1. */
    public double place() { return place; }

    /** Forget what is mixed; the next block starts afresh. */
    public void reset() { place = -1; held = 0; loud = 0; }

    /** {@code frames} of stereo whose first is heard when the film is at {@code film} (-1: the film is not playing, silence). */
    public void next(float[] out, int frames, long film) {
        Arrays.fill(out, 0, frames * 2, 0f);
        if (film < 0) {
            if (place >= 0 && loud > 0) read(out, 0, Math.min(frames, FADE), place, 1, loud, 0);
            place = -1;
            loud = 0;
            return;
        }
        if (place < 0) {
            begin(film);
            place = film;
            read(out, 0, Math.min(frames, FADE), place, 1, 0, 1);
            if (frames > FADE) read(out, FADE, frames - FADE, place + FADE, 1, 1, 1);
            place += frames;
            loud = 1;
            return;
        }
        double off = film - place;
        if (Math.abs(off) > LIMIT) {
            jumps++;
            int n = Math.min(frames, FADE);
            read(out, 0, n, place, 1, 1, 0);
            begin(film);
            place = film;
            read(out, 0, n, place, 1, 0, 1);
            if (frames > n) read(out, n, frames - n, place + n, 1, 1, 1);
            place += frames;
            return;
        }
        // close enough: on whole samples, for between two of them the highest tones are dulled
        double pace = Math.abs(off) < CLOSE ? (Math.rint(place) + frames - place) / frames : 1 + Math.max(-EASE, Math.min(EASE, off / LaneMixer.RATE * 2));
        read(out, 0, frames, place, pace, 1, 1);
        place += frames * pace;
    }

    /** Makes sure the tape can be read from {@code frame}. */
    private void begin(long frame) {
        if (held > 0 && frame - 1 >= first && frame <= first + held + LaneMixer.RATE / 2) return;
        held = 0;
        first = Math.max(0, frame - 1);
        mixer.seek(first);
    }

    private void fill(long upTo) {
        while (first + held <= upTo) {
            if ((held + STEP) * 2 > tape.length) {   // let go of the oldest
                int drop = held - KEEP;
                System.arraycopy(tape, drop * 2, tape, 0, (held - drop) * 2);
                held -= drop;
                first += drop;
            }
            mixer.mix(block, STEP);
            System.arraycopy(block, 0, tape, held * 2, STEP * 2);
            held += STEP;
        }
    }

    private float tape(long frame, int ch) {
        long i = frame - first;
        return i < 0 || i >= held ? 0f : tape[(int) i * 2 + ch];
    }

    /** Adds {@code n} frames from {@code from}, {@code pace} apart (1 = as they were mixed), going from loudness {@code a} to {@code b}. */
    private void read(float[] out, int at, int n, double from, double pace, float a, float b) {
        fill((long) (from + (n - 1) * pace) + 2);
        for (int i = 0; i < n; i++) {
            double p = from + i * pace;
            long k = (long) Math.floor(p);
            float f = (float) (p - k), g = a + (b - a) * (i + 1) / n;
            for (int ch = 0; ch < 2; ch++) {
                float y1 = tape(k, ch);
                if (f > 1e-6f) {   // between two samples: a curve through four
                    float y0 = tape(k - 1, ch), y2 = tape(k + 1, ch), y3 = tape(k + 2, ch);
                    float c1 = 0.5f * (y2 - y0), c2 = y0 - 2.5f * y1 + 2 * y2 - 0.5f * y3, c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
                    y1 = ((c3 * f + c2) * f + c1) * f + y1;
                }
                out[(at + i) * 2 + ch] += y1 * g;
            }
        }
    }
}

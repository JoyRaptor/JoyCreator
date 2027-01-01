package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Whether somebody talks into another microphone while the film says "um" (STU-botlanes). In one room a second microphone hears the
 * um too, so that it isn't quiet proves nothing. Somebody talks there when it is about as loud as in its own talk, AND louder against
 * the film's own sound than it is while the film's people talk alone: the room's share of a voice is always about the same.
 *
 * <p>Measured with two made voices, with and without a room's echo, the other voice 6, 12 and 20 dB down and the guest talking 5 to
 * 80 % of the time: of the ums nobody talks over up to 9 % are kept; of those somebody does, up to 14 % are not seen at 6 dB without
 * echo, else up to 4 %. In doubt it says yes: an um too many is heard, a word too few is gone.</p>
 *
 * <p>Pure. Loudness is a peak for each step, in any measure of its own.</p>
 */
public final class TalkOver {

    /** Steps in a second. */
    public static final int PER_SEC = 100;
    private static final int SMOOTH = 10;
    /** As loud as this share of its own talk. */
    private static final double OWN = 0.5;
    /** So many times as loud against the film as usual. */
    private static final double AGAINST_FILM = 1.3;
    /** The film's people talk where it has this share of its usual power. */
    private static final double FILM_TALKS = 0.1;
    /** With less of the film's talk than this to compare with, only the loudness counts. */
    private static final int LEAST_STEPS = 100;

    private TalkOver() { }

    /**
     * @param film  the film's loudness
     * @param other the other microphone's on the same clock; below 0 where it doesn't play
     * @param own   all of the other microphone's, for how loud it usually is; the same measure as {@code other}
     * @param at    the stretches asked about, each [from, to) in steps
     */
    @NonNull
    public static boolean[] at(@NonNull int[] film, @NonNull int[] other, @NonNull int[] own, @NonNull List<int[]> at) {
        boolean[] out = new boolean[at.size()];
        double usual = usual(own);
        if (usual <= 0) return out;
        double[] f = smooth(film), o = smooth(other);
        double talks = usual(film) * FILM_TALKS;
        List<Double> ratios = new ArrayList<>();
        for (int i = 0; i < film.length && i < other.length; i++) if (other[i] >= 0 && f[i] > talks) ratios.add(o[i] / f[i]);
        double typical = -1;
        if (ratios.size() >= LEAST_STEPS) {
            double[] r = new double[ratios.size()];
            for (int i = 0; i < r.length; i++) r[i] = ratios.get(i);
            Arrays.sort(r);
            typical = r[r.length / 2];
        }
        for (int s = 0; s < out.length; s++) {
            double most = 0, sumFilm = 0, sumOther = 0;
            for (int i = Math.max(0, at.get(s)[0]); i < Math.min(other.length, at.get(s)[1]); i++) {
                if (other[i] < 0) continue;
                most = Math.max(most, o[i]);
                sumOther += (double) other[i] * other[i];
                if (i < film.length) sumFilm += (double) film[i] * film[i];
            }
            out[s] = most >= usual * OWN * OWN && (typical < 0 || sumOther >= sumFilm * typical * AGAINST_FILM * AGAINST_FILM);
        }
        return out;
    }

    /** The power its loud parts have: long silence and a soft room do not pull it down. */
    private static double usual(@NonNull int[] level) {
        double sum = 0, square = 0;
        for (int v : level) {
            double p = v < 0 ? 0 : (double) v * v;
            sum += p;
            square += p * p;
        }
        return sum <= 0 ? 0 : square / sum;
    }

    /** The mean power of the tenth of a second around each step. */
    @NonNull
    private static double[] smooth(@NonNull int[] level) {
        double[] sum = new double[level.length + 1], out = new double[level.length];
        for (int i = 0; i < level.length; i++) sum[i + 1] = sum[i] + (level[i] < 0 ? 0 : (double) level[i] * level[i]);
        for (int i = 0; i < level.length; i++) {
            int a = Math.max(0, i - SMOOTH / 2), b = Math.min(level.length, i + SMOOTH / 2);
            out[i] = (sum[b] - sum[a]) / Math.max(1, b - a);
        }
        return out;
    }
}

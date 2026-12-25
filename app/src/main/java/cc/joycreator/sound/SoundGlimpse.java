package cc.joycreator.sound;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.IOException;

import cc.joycreator.film.PieceWindow;

/**
 * The shape of a whole film's sound without waiting for all of it: a short one is listened to from end to end, a long one
 * at as many places as there are bars, first a few far apart and then those between them.
 */
final class SoundGlimpse {
    private static final long SHORT_US = 60_000_000;
    private static final int LISTEN_MS = 80;

    interface Seen {
        /** The bars so far, 0..1; one not listened to yet has its neighbour's height. False: not wanted any more. */
        boolean bars(@NonNull float[] bars);
    }

    private SoundGlimpse() {}

    @WorkerThread
    static void look(@NonNull Context c, @NonNull Uri link, int n, @NonNull Seen seen) throws IOException {
        int[] kept = SoundShape.kept(c, link);
        if (kept != null) {
            seen.bars(Loudness.bars(kept, n));
            return;
        }
        try (SoundDecoder d = SoundDecoder.open(c, link)) {
            if (d == null) {
                seen.bars(new float[n]);
                return;
            }
            try (PieceWindow pieces = PieceWindow.of(c, link)) {
                long far = pieces != null ? pieces.lengthUs() : d.lengthUs;
                if (far > SHORT_US) {
                    places(d, pieces, far, n, seen);
                    return;
                }
            }
        }
        seen.bars(Loudness.bars(SoundShape.now(c, link), n));     // short, or it does not say how long it is
    }

    private static void places(SoundDecoder d, @Nullable PieceWindow pieces, long far, int n, Seen seen) throws IOException {
        float[] bars = new float[n];
        int apart = Integer.highestOneBit(Math.max(1, n / 8));
        for (int from = 0, step = apart, wide = apart; ; from = step / 2, wide = from) {
            for (int i = from; i < n; i += step) {
                float loud = at(d, pieces, (2L * i + 1) * far / (2L * n));
                for (int k = i; k < Math.min(n, i + wide); k++) bars[k] = loud;
            }
            if (!seen.bars(bars.clone())) return;
            if (from > 0) step /= 2;
            if (step == 1) return;
        }
    }

    /** The middle loudness of a moment of it, 0..1. */
    private static float at(SoundDecoder d, @Nullable PieceWindow pieces, long us) throws IOException {
        if (pieces == null) d.jump(us);
        else if (!d.swap(pieces.at(us))) return 0;
        long[] sum = new long[2];
        boolean[] in = new boolean[1];
        d.run((s, samples, at) -> {
            if (!in[0]) return in[0] = true;                 // a decoder that comes in the middle starts with half a sound
            int each = Math.max(1, s.rate * s.channels * SoundShape.STEP_MS / 1000);
            for (int i = 0; i < samples; sum[1]++) {
                int most = 0;
                for (int to = Math.min(samples, i + each); i < to; i++) most = Math.max(most, Math.abs(s.pcm[i]));
                sum[0] += most;
            }
            return sum[1] * SoundShape.STEP_MS < LISTEN_MS;
        });
        return sum[1] == 0 ? 0 : Math.min(1, sum[0] / (float) sum[1] / 32768f);
    }
}

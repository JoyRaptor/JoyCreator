package cc.joycreator.tape;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.BandedWaveformData;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * The last few tapes of each sound as it was heard, on the disk, so that a card that is switched off and on again need not be read
 * again. In the cache folder: they can all be made anew, and the phone may take them. Never more than {@link #ALL} together.
 */
final class HeardStore {
    private static final int EACH = 3, FORMAT = 2;      // 2: holes in a film's sound are kept
    private static final long ALL = 96L << 20;
    private final File dir;

    HeardStore(@NonNull Context c) { dir = new File(c.getCacheDir(), "heard_tapes"); }

    /** Into {@code into}, all of it. False when there is none. */
    boolean read(@NonNull String sound, @NonNull String key, @NonNull TapeGrowth into) {
        File f = new File(dir, sound + "_" + key);
        if (!f.isFile()) return false;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            if (in.readInt() != FORMAT) return false;
            float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
            for (int b = 0; b < rms.length; b++) rms[b] = numbers(in, f);
            float[] peak = numbers(in, f);
            if (peak == null || !into.put(rms, peak)) return false;
            //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis());
            return true;
        } catch (IOException e) {
            FLog.w("HeardStore", "a kept tape cannot be read; it is made again", e);
            return false;
        }
    }

    @Nullable
    private static float[] numbers(@NonNull DataInputStream in, @NonNull File f) throws IOException {
        int n = in.readInt();
        if (n < 0) return null;
        if (n > f.length() / 4) throw new IOException("longer than the file: " + n);
        float[] a = new float[n];
        for (int i = 0; i < n; i++) a[i] = in.readFloat();
        return a;
    }

    void write(@NonNull String sound, @NonNull String key, @NonNull BandedWaveformData d) {
        File f = new File(dir, sound + "_" + key), half = new File(dir, "new_" + key);
        if (d.peaks == null || !dir.isDirectory() && !dir.mkdirs()) return;
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(half), 1 << 16))) {
                out.writeInt(FORMAT);
                for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) numbers(out, d.band(b));
                numbers(out, d.peaks.pieces());
            }
            if (!half.renameTo(f)) throw new IOException("cannot be put in its place");
        } catch (IOException e) {
            FLog.w("HeardStore", "the tape is not kept", e);
            //noinspection ResultOfMethodCallIgnored
            half.delete();
        }
        tidy(sound);
    }

    private static void numbers(@NonNull DataOutputStream out, @Nullable float[] a) throws IOException {
        out.writeInt(a == null ? -1 : a.length);
        if (a != null) for (float v : a) out.writeFloat(v);
    }

    private void tidy(@NonNull String sound) {
        File[] all = dir.listFiles();
        if (all == null) return;
        long[] when = new long[all.length];
        Integer[] order = new Integer[all.length];
        for (int i = 0; i < all.length; i++) {
            when[i] = all[i].lastModified();
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(when[b], when[a]));   // the last used first
        long sum = 0;
        int of = 0;
        for (int i : order) {
            sum += all[i].length();
            boolean one = all[i].getName().startsWith(sound + "_");
            if (one) of++;
            if (sum <= ALL && !(one && of > EACH)) continue;
            sum -= all[i].length();
            if (!all[i].delete()) FLog.w("HeardStore", "an old tape cannot be removed");
        }
    }
}

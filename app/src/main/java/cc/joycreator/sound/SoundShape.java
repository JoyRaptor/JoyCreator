package cc.joycreator.sound;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.util.DurableCache;
import com.fadcam.ui.faditor.waveform.DecodedSound;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * How loud a film or song is, every {@link #STEP_MS} from its start: one number, 0..255. Time is the place in the list, so
 * a film that names a wrong length still lines up. Each file is listened to once and what was heard is kept.
 */
public final class SoundShape {
    private static final String TAG = "SoundShape";
    public static final int STEP_MS = Loudness.STEP_MS;
    private static final int VERSION = 2;                    // 2: songs once misread are read again
    private static final int MOST = 20_000_000;              // some 110 hours

    /** Told on the main thread. */
    public interface Heard {
        /** Empty when there is no sound in it. */
        void ready(@NonNull int[] steps);
        default void failed(@NonNull Exception why) { }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService READERS = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "sound-shape");
        t.setDaemon(true);
        return t;
    });
    /** Who waits for each file: two askers of the same one have it read once. */
    private static final Map<String, List<Heard>> WAITING = new HashMap<>();

    /** What some clip still holds, by link. */
    private static final Map<String, WeakReference<int[]>> IN_USE = new HashMap<>();

    private SoundShape() {}

    public static void of(@NonNull Context context, @NonNull Uri link, @NonNull Heard heard) {
        Context app = context.getApplicationContext();
        String key = name(link);
        synchronized (WAITING) {
            List<Heard> already = WAITING.get(key);
            if (already != null) {
                already.add(heard);
                return;
            }
            WAITING.put(key, new ArrayList<>(java.util.Collections.singletonList(heard)));
        }
        READERS.execute(() -> {
            int[] steps = null;
            Exception why = null;
            try {
                steps = now(app, link);
            } catch (Throwable e) {                          // running out of memory over an odd file too: no picture, no crash
                FLog.w(TAG, "a sound could not be read", e);
                why = e instanceof Exception ? (Exception) e : new IOException(e);
            }
            List<Heard> all;
            synchronized (WAITING) { all = WAITING.remove(key); }
            int[] got = steps;
            Exception not = why;
            MAIN.post(() -> {
                for (Heard h : all) {
                    if (got != null) h.ready(got);
                    else h.failed(not);
                }
            });
        });
    }

    /** The same line in no more than {@code most} numbers, none of its loud moments lost. */
    @NonNull
    public static int[] atMost(@NonNull int[] line, int most) {
        if (line.length <= most) return line;
        int[] less = new int[most];
        for (int i = 0; i < line.length; i++) {
            int at = (int) ((long) i * most / line.length);
            less[at] = Math.max(less[at], line[i]);
        }
        return less;
    }

    /** The same at once; a long film takes minutes the first time. */
    @WorkerThread
    @NonNull
    public static int[] now(@NonNull Context c, @NonNull Uri link) throws IOException {
        int[] kept = kept(c, link);
        if (kept != null) return shared(link, kept);
        Loudness loud = new Loudness();
        File place = place(c, link);                         // before listening: a film still being written changes meanwhile
        try (SoundDecoder d = SoundDecoder.open(c, link)) {
            if (d == null) return new int[0];
            d.run((s, samples, us) -> {
                loud.add(s.pcm, samples, s.channels, s.rate, us);
                return true;
            });
        }
        int[] steps = loud.steps();
        keep(place, steps);
        return shared(link, steps);
    }

    /** Every piece of one recording gets the same list, so a talk cut into hundreds is held and saved once (W1-P014). */
    private static int[] shared(Uri link, int[] steps) {
        synchronized (IN_USE) {
            WeakReference<int[]> r = IN_USE.get(link.toString());
            int[] held = r == null ? null : r.get();
            if (held != null && Arrays.equals(held, steps)) return held;
            IN_USE.values().removeIf(w -> w.get() == null);
            IN_USE.put(link.toString(), new WeakReference<>(steps));
            return steps;
        }
    }

    // ---- what is kept

    /** One for each version of a file. Ask with the clip's own link, not with a copy's. */
    @NonNull
    private static String name(@NonNull Uri link) {
        File f = "file".equals(link.getScheme()) && link.getPath() != null ? new File(link.getPath()) : null;
        return Integer.toHexString(link.toString().hashCode()) + "_" + (f == null ? 0 : f.length()) + "_"
                + Long.toHexString(f == null ? 0 : f.lastModified()) + ".bin";
    }

    @NonNull
    private static File place(@NonNull Context c, @NonNull Uri link) {
        return new File(DurableCache.dir(c, "waveform_legacy"), name(link));
    }

    /** What was heard before; null when this file was not listened to yet. */
    @WorkerThread
    @Nullable
    static int[] kept(@NonNull Context c, @NonNull Uri link) {
        File f = place(c, link);
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (!DecodedSound.stillHolds(c, link, f, in.readInt(), VERSION, 1)) return null;
            int n = in.readInt();
            if (n < 0 || n > MOST) return null;
            int[] steps = new int[n];
            for (int i = 0; i < n; i++) steps[i] = in.readUnsignedByte();
            return steps;
        } catch (IOException e) {
            FLog.w(TAG, "what was kept of a sound cannot be read; it is listened to again", e);
            return null;
        }
    }

    private static void keep(File f, int[] steps) {
        File half = new File(f.getPath() + "." + Thread.currentThread().getId() + ".part");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(half)))) {
            out.writeInt(VERSION);
            out.writeInt(steps.length);
            for (int s : steps) out.writeByte(s);
        } catch (IOException e) {
            FLog.w(TAG, "a sound's shape could not be kept", e);
            half.delete();
            return;
        }
        if (!half.renameTo(f)) half.delete();
    }
}

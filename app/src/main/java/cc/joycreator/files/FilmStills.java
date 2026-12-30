package cc.joycreator.files;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import cc.joycreator.files.FilePickRules.Found;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Stills of films for the chooser (FILES-1): one frame from about 40% of the film (the first is
 * often black), in the film's own shape, never cropped. Kept in the app's own cache folder under
 * a limit, named by the film's address, size and time of change, so nothing is ever written
 * beside a film. Two are made at a time, in reading order: the film nearest the top left first.
 */
final class FilmStills {

    /** Who wants a still: asked again right before the work begins, so what scrolled away is not made. */
    interface Wanted {
        /** Whether the still under this key is still wanted. */
        boolean still(@NonNull String key);

        /** The still, on the main thread. Null when it could not be made. */
        void ready(@NonNull String key, @Nullable Bitmap still);
    }

    /** The most the kept stills may take together. */
    private static final long CAP = 60L * 1024 * 1024;
    private static final String FOLDER = "filepick-stills";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** In reading order. What scrolled away is not made at all (see {@link Wanted#still}), so the screen goes first. */
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
    private static final AtomicLong ASKED = new AtomicLong();

    /** One still to make: the film's place in the list decides its turn, then who asked first. */
    private abstract static class Job implements Runnable, Comparable<Job> {
        private final int place;
        private final long asked = ASKED.incrementAndGet();

        Job(int place) {
            this.place = place;
        }

        @Override public int compareTo(@NonNull Job other) {
            return place != other.place ? Integer.compare(place, other.place) : Long.compare(asked, other.asked);
        }
    }
    private static final LruCache<String, Bitmap> MEMORY =
            new LruCache<String, Bitmap>((int) Math.min(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 10)) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    static {
        WORK.allowCoreThreadTimeOut(true);
    }

    private FilmStills() {}

    /** The name a still is kept under: letters and digits that stand for this film as it is now, at this size. */
    @NonNull static String key(@NonNull Found film, int side) {
        try {
            String what = film.uri + '\n' + film.size + '\n' + film.at + '\n' + side;
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(what.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(32);
            for (int i = 0; i < 16; i++) out.append(String.format(java.util.Locale.ROOT, "%02x", hash[i]));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The still if it is in memory already. */
    @Nullable static Bitmap now(@NonNull String key) {
        return MEMORY.get(key);
    }

    /** Asks for a still no longer than {@code side} on its longest side. {@code place} is the film's place in the list. */
    static void want(@NonNull Context context, @NonNull Found film, int side, int place, @NonNull Wanted who) {
        Context app = context.getApplicationContext();
        String key = key(film, side);
        WORK.execute(new Job(place) {
            @Override public void run() {
                make(app, film, side, key, who);
            }
        });
    }

    private static void make(@NonNull Context app, @NonNull Found film, int side, @NonNull String key, @NonNull Wanted who) {
        {
            if (!who.still(key)) return;
            Bitmap still = null;
            try {
                File kept = new File(folder(app), key + ".jpg");
                if (kept.isFile()) {
                    still = BitmapFactory.decodeFile(kept.getPath());
                    // Counts as used: what is looked at is thrown out last.
                    if (still != null) kept.setLastModified(System.currentTimeMillis());
                }
                if (still == null) {
                    still = frame(app, film, side);
                    if (still != null) keep(app, kept, still);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                FLog.w("FilePick", "no still of a film", e);
            }
            if (still != null) MEMORY.put(key, still);
            Bitmap done = still;
            MAIN.post(() -> who.ready(key, done));
        }
    }

    @NonNull private static File folder(@NonNull Context app) {
        File dir = new File(app.getCacheDir(), FOLDER);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /** One frame from about 40% of the film, scaled to fit {@code side}, in the film's own shape. */
    @Nullable private static Bitmap frame(@NonNull Context app, @NonNull Found film, int side) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(app, Uri.parse(film.uri));
            long ms = film.lengthMs;
            if (ms <= 0) {
                String told = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                try {
                    ms = told == null ? 0 : Long.parseLong(told);
                } catch (NumberFormatException e) {
                    ms = 0;
                }
            }
            long at = Math.max(0, ms) * 400L;   // 40%, in microseconds
            Bitmap frame = Build.VERSION.SDK_INT >= 27
                    ? reader.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, side, side)
                    : reader.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) return null;
            int longest = Math.max(frame.getWidth(), frame.getHeight());
            if (longest <= side) return frame;
            float by = (float) side / longest;
            Bitmap small = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * by)),
                    Math.max(1, Math.round(frame.getHeight() * by)), true);
            if (small != frame) frame.recycle();
            return small;
        } catch (RuntimeException e) {
            // Damaged, gone, or a kind this phone cannot read: it stays a plain tile.
            return null;
        } finally {
            try {
                reader.release();
            } catch (Exception ignored) {
                // Nothing to do about a reader that will not close.
            }
        }
    }

    /** Writes the still beside its final name and puts it in place, then makes room if the folder is over its limit. */
    private static void keep(@NonNull Context app, @NonNull File kept, @NonNull Bitmap still) {
        File half = new File(kept.getPath() + ".new");
        try (OutputStream out = new FileOutputStream(half)) {
            still.compress(Bitmap.CompressFormat.JPEG, 84, out);
        } catch (java.io.IOException e) {
            //noinspection ResultOfMethodCallIgnored
            half.delete();
            return;
        }
        if (!half.renameTo(kept)) {
            //noinspection ResultOfMethodCallIgnored
            half.delete();
            return;
        }
        trim(folder(app));
    }

    /** Removes what was used longest ago until the folder is under its limit. Only the stills' own names are touched. */
    private static synchronized void trim(@NonNull File dir) {
        File[] all = dir.listFiles((d, name) -> name.endsWith(".jpg") || name.endsWith(".new"));
        if (all == null) return;
        long total = 0;
        for (File f : all) total += f.length();
        if (total <= CAP) return;
        Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : all) {
            if (total <= CAP * 3 / 4) break;
            long size = f.length();
            if (f.delete()) total -= size;
        }
    }
}

package com.fadcam.ui.faditor.oldfilm;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.media.OldTakeTimes;
import com.fadcam.playback.FragmentedMp4Remuxer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * AUD-old: a screen recording from before 2026-12-24 shows its pictures up to a second and a half out of place
 * ({@link OldTakeTimes}). When one is brought into a film this says so and offers to put it right, on a copy inside the
 * project; the recording itself is never touched, and nothing happens without the person's tap. Main thread, but for the
 * looking and the copying.
 */
public final class OldRecordings {
    private static final String TAG = "OldRecordings";
    /** Less than this nobody sees; and a few pictures out of place in a long film are not worth a word. */
    private static final int WORTH_MS = 100, WORTH_PICTURES = 5;

    public interface Studio {
        /** Say it, with a button for {@code putRight}. */
        void offer(long worstMs, @NonNull Runnable putRight);
        /** Every clip made from {@code was} plays {@code now}, in one step of Undo. */
        void swap(@NonNull Uri was, @NonNull Uri now);
        void working(boolean on);
        void failed(boolean noRoom);
        /** Where the project keeps its own files; null when it is gone. */
        @Nullable File folder();
    }

    private final Context app;
    private final Executor work;
    private final Studio studio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> seen = new HashSet<>();

    public OldRecordings(@NonNull Context context, @NonNull Executor work, @NonNull Studio studio) {
        app = context.getApplicationContext();
        this.work = work;
        this.studio = studio;
    }

    /** A film was brought in just now. Asked once for each while the editor is open. */
    public void cameIn(@Nullable Uri film) {
        if (film == null || !seen.add(film.toString())) return;
        work.execute(() -> {
            OldTakeTimes.Found f = look(film);
            if (f == null || f.worstMs < WORTH_MS || f.moved < WORTH_PICTURES) return;
            FLog.i(TAG, "an old recording: " + f.moved + " of " + f.pictures + " pictures out of place, the worst by " + f.worstMs + " ms");
            main.post(() -> studio.offer(f.worstMs, () -> putRight(film)));
        });
    }

    @Nullable
    private OldTakeTimes.Found look(@NonNull Uri u) {
        try {
            if ("file".equals(u.getScheme()) && u.getPath() != null) return OldTakeTimes.look(new File(u.getPath()));
            if (!"content".equals(u.getScheme())) return null;
            try (ParcelFileDescriptor d = app.getContentResolver().openFileDescriptor(u, "r")) {
                return d == null ? null : OldTakeTimes.look(new File("/proc/self/fd/" + d.getFd()));
            }
        } catch (IOException | RuntimeException e) {     // gone, or a cloud file that cannot be read out of order
            FLog.d(TAG, "not looked at: " + e);
            return null;
        }
    }

    private void putRight(@NonNull Uri film) {
        File folder = studio.folder();
        if (folder == null) return;
        studio.working(true);
        work.execute(() -> {
            File to = new File(folder, UUID.randomUUID() + ".mp4");
            boolean done = false, noRoom = false;
            try {
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder " + folder);
                noRoom = !copy(film, to);
                done = !noRoom && OldTakeTimes.repair(to) && OldTakeTimes.look(to) == null;
            } catch (IOException | RuntimeException e) {
                FLog.e(TAG, "an old recording could not be put right", e);
            }
            if (done) {
                try {       // the preview jumps about in a version of it made for that, as with every recording of ours
                    new FragmentedMp4Remuxer(app).remuxSync(to);
                } catch (RuntimeException | LinkageError e) {
                    FLog.w(TAG, "the copy plays as it is", e);
                }
            }
            if (!done && to.exists() && !to.delete()) FLog.w(TAG, "a copy was left: " + to.getName());
            final boolean ok = done, room = noRoom;
            main.post(() -> {
                studio.working(false);
                if (ok) studio.swap(film, Uri.fromFile(to)); else studio.failed(room);
            });
        });
    }

    /** False when the phone has no room for it. */
    private boolean copy(@NonNull Uri from, @NonNull File to) throws IOException {
        try (ParcelFileDescriptor d = app.getContentResolver().openFileDescriptor(from, "r")) {
            if (d != null && d.getStatSize() > 0 && d.getStatSize() + (64L << 20) > to.getParentFile().getUsableSpace()) return false;
        }
        try (InputStream in = app.getContentResolver().openInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException("cannot be opened: " + from);
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return true;
    }
}

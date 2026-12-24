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
import java.io.FileInputStream;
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
        /** Every clip made from {@code was} plays {@code now}, in one step of Undo. False when there is none any more. */
        boolean swap(@NonNull Uri was, @NonNull Uri now);
        /** @param percent of the copy; 100 = it is being made ready to play; -1 = done with it */
        void working(int percent);
        void failed(boolean noRoom);
        /** Where the project keeps its own files; null when it is gone. */
        @Nullable File folder();
    }

    private final Context app;
    private final Executor work;
    private final Studio studio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> seen = new HashSet<>();
    private volatile boolean closed;

    public OldRecordings(@NonNull Context context, @NonNull Executor work, @NonNull Studio studio) {
        app = context.getApplicationContext();
        this.work = work;
        this.studio = studio;
    }

    /** The editor closes: a copy on its way is stopped and taken away, and a note still on the screen does nothing more. */
    public void close() { closed = true; }

    /** A film was brought in just now. Asked once for each while the editor is open. */
    public void cameIn(@Nullable Uri film) {
        if (closed || film == null || !seen.add(film.toString())) return;
        work.execute(() -> {
            OldTakeTimes.Found f = look(film);
            if (f == null || f.worstMs < WORTH_MS || f.moved < WORTH_PICTURES) return;
            FLog.i(TAG, "an old recording: " + f.moved + " of " + f.pictures + " pictures out of place, the worst by " + f.worstMs + " ms");
            main.post(() -> { if (!closed) studio.offer(f.worstMs, () -> putRight(film)); });
        });
    }

    @Nullable
    private OldTakeTimes.Found look(@NonNull Uri u) {
        try {
            if ("file".equals(u.getScheme()) && u.getPath() != null) return OldTakeTimes.look(new File(u.getPath()));
            if (!"content".equals(u.getScheme())) return null;
            try (ParcelFileDescriptor d = app.getContentResolver().openFileDescriptor(u, "r")) {
                if (d == null) return null;
                try (FileInputStream in = new FileInputStream(d.getFileDescriptor())) { return OldTakeTimes.look(in.getChannel()); }
            }
        } catch (IOException | RuntimeException e) {     // gone, or a cloud file that cannot be read out of order
            FLog.d(TAG, "not looked at: " + e);
            return null;
        }
    }

    private void putRight(@NonNull Uri film) {
        File folder = closed ? null : studio.folder();
        if (folder == null) return;
        studio.working(0);
        work.execute(() -> {
            File to = new File(folder, UUID.randomUUID() + ".mp4");
            FixedCopy.End end;
            try {
                folder.mkdirs();
                end = FixedCopy.make(new Film(film), to, folder.getUsableSpace(), () -> !closed, p -> main.post(() -> { if (!closed) studio.working(Math.min(99, Math.max(0, p))); }));
            } catch (RuntimeException e) {      // the film's own app is gone, or takes its leave back
                FLog.e(TAG, "an old recording could not be read", e);
                end = FixedCopy.End.FAILED;
            }
            final FragmentedMp4Remuxer ready = new FragmentedMp4Remuxer(app);
            if (end == FixedCopy.End.DONE && !closed) {
                main.post(() -> { if (!closed) studio.working(100); });
                try {       // the preview jumps about in a version of it made for that, as with every recording of ours
                    ready.remuxSync(to);
                } catch (RuntimeException | LinkageError e) {
                    FLog.w(TAG, "the copy plays as it is", e);
                }
            }
            FLog.i(TAG, "a fixed copy: " + end);
            final FixedCopy.End how = end;
            main.post(() -> {
                if (!closed) studio.working(-1);
                boolean plays = how == FixedCopy.End.DONE && !closed && studio.swap(film, Uri.fromFile(to));
                if (how == FixedCopy.End.DONE && !plays) {      // the clip or the editor is gone: so goes the copy
                    ready.getRemuxedFile(to).delete();
                    to.delete();
                }
                if (!closed && (how == FixedCopy.End.NO_ROOM || how == FixedCopy.End.FAILED)) studio.failed(how == FixedCopy.End.NO_ROOM);
            });
        });
    }

    private final class Film implements FixedCopy.Film {
        private final Uri uri;

        Film(Uri uri) { this.uri = uri; }

        @Override public long size() throws IOException {
            try (ParcelFileDescriptor d = app.getContentResolver().openFileDescriptor(uri, "r")) { return d == null ? -1 : d.getStatSize(); }
        }

        @NonNull @Override public InputStream open() throws IOException {
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException("cannot be opened: " + uri);
            return in;
        }
    }
}

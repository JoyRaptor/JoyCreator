package com.fadcam.services;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.RecorderSays;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

/**
 * A take's film from Stop until it is closed (CAP-savedtoosoon). It is called saved then and not before: whoever hears that word
 * leaves the app or films again. After two minutes nobody waits any longer, and the person hears that it is not certain.
 */
public final class ClosingFilm {
    /** Nobody waits longer for a film. */
    public static final long AT_MOST_MS = RecordingService.CLOSES_AT_MOST_MS;
    private static final long LOOK_MS = 500;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context app;
    private final Object job = LiveStrip.JOBS.saving(LiveJobs.Kind.RECORDING);
    private final Runnable unsure = this::unsure;
    private final int failures = FragmentFileWriter.failures();
    @Nullable private final EmptyTake take;
    /** What a take that got nothing at the end is told: of a long one the files before are kept. */
    private final int nothing;
    private boolean over;
    @Nullable private volatile Runnable whenOver;

    /** Stop was pressed. */
    public ClosingFilm(@NonNull Context c, @Nullable EmptyTake take) {
        app = c.getApplicationContext();
        this.take = take;
        nothing = take != null && take.more() ? R.string.record_stopped_write_problem : R.string.record_stopped_nothing_kept;
        MAIN.postDelayed(unsure, AT_MOST_MS);
    }

    /** Told on the main thread, once, when nobody waits for the film any longer, however that came. */
    @NonNull public ClosingFilm whenOver(@NonNull Runnable r) {
        whenOver = r;
        return this;
    }

    /** The recorder has let go of its film; the storage may still be writing it. {@code saved}: who else says so, once it is true. */
    public void closed(boolean kept, @Nullable Runnable saved) {
        if (kept) look(FileLine.asked(), take == null ? null : take.late(), saved);
        else end(false);
    }

    /** No film is left. When the storage took nothing more after Stop nobody else has said so; before it, the recorder has. */
    public void nothing() {
        boolean full = FragmentFileWriter.failures() != failures;
        if (end(false) && full) RecorderSays.warn(app, nothing);
    }

    private void look(long upTo, @Nullable String late, @Nullable Runnable saved) {
        if (!FileLine.written(upTo)) {
            synchronized (this) {
                if (!over) MAIN.postDelayed(() -> look(upTo, late, saved), LOOK_MS);
            }
        } else {
            boolean none = EmptyTake.gotNothing(app, late);
            boolean whole = !none && FragmentFileWriter.failures() == failures;      // its last pieces may not have fitted any more
            if (!end(whole)) return;
            if (!whole) RecorderSays.warn(app, none ? nothing : R.string.record_stopped_write_problem);
            else if (saved != null) {
                try {
                    saved.run();
                } catch (RuntimeException e) {
                    FLog.e("ClosingFilm", "The film is saved; who was to say so could not", e);
                    RecorderSays.warn(app, R.string.library_recording_saved);       // only the screen's recorders have somebody who says it
                }
            }
        }
    }

    private void unsure() {
        if (end(false)) RecorderSays.warn(app, R.string.record_maybe_saved);
    }

    private synchronized boolean end(boolean well) {
        if (over) return false;
        over = true;
        MAIN.removeCallbacks(unsure);
        if (whenOver != null) MAIN.post(whenOver);
        LiveStrip.JOBS.closed(LiveJobs.Kind.RECORDING, job, well, android.os.SystemClock.elapsedRealtime());
        return true;
    }
}

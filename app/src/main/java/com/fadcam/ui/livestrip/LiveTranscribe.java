package com.fadcam.ui.livestrip;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;

/**
 * A transcription reported to the live strip (NAV_SPEC P9): wraps the caller's callback, passing
 * every call through unchanged, and tells {@link LiveStrip#JOBS} it started, how far it is, and how
 * it ended. So a long transcription still shows on the main screens after you leave the editor.
 */
public final class LiveTranscribe implements TranscriptionEngine.Callback {

    private final TranscriptionEngine.Callback inner;

    private LiveTranscribe(@NonNull TranscriptionEngine.Callback inner) {
        this.inner = inner;
        LiveStrip.JOBS.start(LiveJobs.Kind.TRANSCRIBE, SystemClock.elapsedRealtime());
    }

    /** {@code cb}, reporting to the live strip; the job counts as started now. */
    @NonNull
    public static TranscriptionEngine.Callback wrap(@NonNull TranscriptionEngine.Callback cb) {
        return cb instanceof LiveTranscribe ? cb : new LiveTranscribe(cb);
    }

    @Override public void onProgress(@NonNull String status, float fraction) {
        LiveStrip.JOBS.progress(LiveJobs.Kind.TRANSCRIBE, fraction < 0 ? -1 : Math.round(fraction * 100f));
        inner.onProgress(status, fraction);
    }

    @Override public void onResult(@NonNull Transcript transcript) {
        LiveStrip.JOBS.finish(LiveJobs.Kind.TRANSCRIBE, SystemClock.elapsedRealtime());
        inner.onResult(transcript);
    }

    @Override public void onError(@NonNull String message) {
        LiveStrip.JOBS.fail(LiveJobs.Kind.TRANSCRIBE, SystemClock.elapsedRealtime());
        inner.onError(message);
    }

    @Override public void onPartial(@NonNull Transcript transcript) {
        inner.onPartial(transcript);
    }
}

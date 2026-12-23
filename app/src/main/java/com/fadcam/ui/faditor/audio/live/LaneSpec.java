package com.fadcam.ui.faditor.audio.live;

import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.PreviewClock;

/** What a {@link LanePiece} is made of: a stretch of a sound clip, as the export's laneAudioItem lays it. */
final class LaneSpec {
    @NonNull final AudioClip clip;
    @NonNull final Uri uri;
    final long inMs, outMs;
    final float speed, fit;
    /** Where the stretch begins on the clip's own clock, and on the editor's. */
    final long localMs, editorMs;

    LaneSpec(@NonNull AudioClip clip, @NonNull Uri uri, long inMs, long outMs, float speed, float fit, long localMs) {
        this.clip = clip;
        this.uri = uri;
        this.inMs = inMs;
        this.outMs = outMs;
        this.speed = speed;
        this.fit = fit;
        this.localMs = localMs;
        editorMs = clip.getOffsetMs() + localMs;
    }

    /** Two stretches that start at the same place with the same key sound the same, up to the knobs that reach the sound live. */
    @NonNull
    String key() { return clip.getId() + '|' + line(0) + '|' + inMs + '|' + localMs; }

    /** {@link LanePiece#line} when the stretch begins at {@code fileMs} of the film. */
    @NonNull
    String line(long fileMs) { return clip.getLayerId() + '|' + uri + '|' + speed + '|' + fit + '|' + clip.isVoiceFxEnabled() + '|' + (inMs - PreviewClock.mediaSpanRound(speed, fileMs)); }
}

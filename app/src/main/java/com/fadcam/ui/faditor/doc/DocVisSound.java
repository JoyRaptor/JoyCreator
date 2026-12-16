package com.fadcam.ui.faditor.doc;

import com.fadcam.ui.faditor.model.PreviewClock;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * DOC-1m: what a document's VisLab background hears at a moment of the video: the song under that moment, else the
 * sound of the video clip there (not muted, not a picture), else nothing (the look then moves on its own clock, as
 * VisLab's look strip shows it). The preview and the export both ask this, so they hear the same sound at the same
 * place in its file. Pure: no Android drawing, safe on any thread that holds the timeline still.
 */
public final class DocVisSound {

    /** A sound file and where in it the moment falls. */
    public static final class Heard {
        @NonNull public final Uri uri;
        public final long sourceMs;

        Heard(@NonNull Uri uri, long sourceMs) {
            this.uri = uri;
            this.sourceMs = sourceMs;
        }
    }

    private DocVisSound() {}

    /** The sound at {@code timelineMs}, or null when nothing can be heard there. */
    @Nullable
    public static Heard at(@NonNull Timeline tl, long timelineMs) {
        for (AudioClip ac : tl.getAudioClips()) {
            if (ac == null || ac.getSourceUri() == null) continue;
            if (timelineMs < ac.getOffsetMs() || timelineMs >= ac.getEndOnTimelineMs()) continue;
            return new Heard(ac.getSourceUri(), ac.timelineToSourceMs(timelineMs));
        }
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (c == null || c.isImageClip() || c.isAudioMuted() || c.getSourceUri() == null) continue;
            long start = tl.getClipStartMs(i);
            long dur = c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
            if (timelineMs < start || timelineMs >= start + dur) continue;
            long into = PreviewClock.mediaSpan(c.getSpeedMultiplier(), (timelineMs - start));
            long span = c.getOutPointMs() - c.getInPointMs();
            if (c.hasLoopExtension() && span > 0) into %= span;   // a looped clip plays its part again
            return new Heard(c.getSourceUri(), c.getInPointMs() + into);
        }
        return null;
    }
}

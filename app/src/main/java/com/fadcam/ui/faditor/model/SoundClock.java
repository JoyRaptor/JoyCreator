package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

/**
 * Where on the timeline a sound's own clock starts, which is what its keys count from in the preview and in the film. A film
 * clip does not know this itself ({@link Clip#getOffsetMs()} is always 0): its start is worked out from what stands before it.
 */
public final class SoundClock {
    private SoundClock() {}

    public static long startOf(@NonNull Timeline timeline, @NonNull AudioParams sound) {
        if (!(sound instanceof Clip)) return sound.getOffsetMs();
        Clip c = (Clip) sound;
        if (c.isOverlayClip()) return c.getOverlayStartMs();
        for (int i = 0; i < timeline.getClipCount(); i++) {   // by name: an Undo may have put another copy of it there
            if (timeline.getClip(i).getId().equals(c.getId())) return timeline.getClipStartMs(i);
        }
        return 0;
    }
}

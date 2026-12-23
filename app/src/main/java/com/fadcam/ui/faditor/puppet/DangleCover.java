package com.fadcam.ui.faditor.puppet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * A puppet's tail swings for as long as the puppet is on screen. The swing is baked into keys for the length the item
 * had, so an item made longer (an edge dragged, a length typed, Joybot, an undo) stood still in the added time until
 * the next puppet edit. Every edit ends in the editor's save, which asks here; items already covered cost a glance.
 */
public final class DangleCover {

    private DangleCover() {}

    /** @return true when some tail was swung on into added time. */
    public static boolean extend(@Nullable Timeline timeline) {
        if (timeline == null) return false;
        boolean any = false;
        for (TextOverlayItem o : timeline.getTextOverlays()) {
            if (o.getPuppet() != null && o.getMesh() != null) any |= extend(PuppetSubjects.of(o));
        }
        for (Clip c : timeline.getOverlayClips()) {
            if (c.getPuppet() != null && c.getMesh() != null) any |= extend(PuppetSubjects.of(c));
        }
        return any;
    }

    private static boolean extend(@NonNull PuppetSubject s) {
        return PuppetDangleBake.cover(s.getMesh(), s.getPuppet(), Math.max(0L, s.getEndMs() - s.getStartMs()));
    }
}

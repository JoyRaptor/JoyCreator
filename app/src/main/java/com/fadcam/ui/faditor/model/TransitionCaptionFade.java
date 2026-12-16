package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

/**
 * STU-5g (orchestrator decided 12-16; owner can change): how strongly clip {@code i}'s own captions show at an editor
 * moment while clips overlap at the transition after it. The one rule the live preview (GL and Canvas) and the export
 * all ask, so they cannot part.
 *
 * <p>Outside the blend window {@code [end - T, end)} of the transition after the clip, 1. Inside it: with the default
 * (fade), a straight fade from 1 at the cut to 0 at the clip's end; with "end at the cut", 0. At or after the clip's end,
 * 0. End to end (no overlap) nothing changes: always 1, as before.</p>
 */
public final class TransitionCaptionFade {

    private TransitionCaptionFade() {}

    /** Clip {@code i}'s caption strength at editor moment {@code editorMs}: 1 shown, 0 gone. */
    public static float alpha(@NonNull Timeline tl, @NonNull TimeMap m, int i, long editorMs) {
        if (!tl.isClipsOverlapAtTransitions()) return 1f;
        return alpha(m.seamMs(i), m.clipEditorEndMs(i), editorMs, tl.isCaptionsEndAtCut());
    }

    /** The rule on plain numbers: a transition of {@code t} ms ending with the clip at {@code endMs}. */
    public static float alpha(long t, long endMs, long editorMs, boolean endAtCut) {
        if (t <= 0L) return 1f;
        long cut = endMs - t;
        if (editorMs < cut) return 1f;
        if (editorMs >= endMs || endAtCut) return 0f;
        return (endMs - editorMs) / (float) t;
    }

    /** The index of {@code clip} on the master track, or -1. */
    public static int indexOf(@NonNull Timeline tl, @NonNull Clip clip) {
        for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i) == clip) return i;
        for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(clip.getId())) return i;
        return -1;
    }
}

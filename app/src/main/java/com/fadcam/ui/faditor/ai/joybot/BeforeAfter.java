package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * When Joybot's result card shows a "Before" and "After" picture, and which moment of the video
 * they show (BOT-4 M6).
 *
 * <p>Only a change you can SEE earns pictures: a visualizer, a title, a text or picture layer, a
 * transition, captions switched on, a new clip or slide, a different canvas. A transcript, a cut
 * or a sound change would give two identical frames, which says nothing, so the card stays text.
 * Plain Java so the rule runs in the JVM harness; {@link JoybotEyes} draws the frames.</p>
 */
public final class BeforeAfter {

    private BeforeAfter() {}

    /** How far past a new thing's first frame to look, so a fade-in has started. */
    static final long SETTLE_MS = 300;

    /** True when the two projects would look different in a frame. */
    public static boolean visible(@NonNull ProjectFacts before, @NonNull ProjectFacts after) {
        if (after.visualizers != before.visualizers) return true;
        if (after.transitions != before.transitions) return true;
        if (after.textOverlays != before.textOverlays) return true;
        if (after.overlayClips != before.overlayClips) return true;
        if (after.titleAtStart != before.titleAtStart) return true;
        if (after.spine.size() != before.spine.size()) return true;
        if (!after.canvasPreset.equals(before.canvasPreset)) return true;
        Map<String, ProjectFacts.ClipFacts> was = new HashMap<>();
        for (ProjectFacts.ClipFacts c : before.spine) was.put(c.id, c);
        for (ProjectFacts.ClipFacts c : after.spine) {
            ProjectFacts.ClipFacts b = was.get(c.id);
            if (b != null && c.captionsOn != b.captionsOn) return true;
        }
        return false;
    }

    /**
     * The timeline moment both pictures show: just after the start of the new thing when the run
     * added one ({@code newItemStartMs}), else the middle. Always inside the video.
     */
    public static long momentMs(@Nullable Long newItemStartMs, @NonNull ProjectFacts after) {
        long last = Math.max(0, after.totalMs - 1);
        if (newItemStartMs == null) return Math.min(last, Math.max(0, after.totalMs / 2));
        return Math.min(last, Math.max(0, newItemStartMs) + SETTLE_MS);
    }
}

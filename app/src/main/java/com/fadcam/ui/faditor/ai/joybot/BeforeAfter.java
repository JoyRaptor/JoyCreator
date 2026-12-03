package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which moment of the video a result card shows as "Before" and "After" (BOT-4 M6).
 *
 * <p>Pure measurement, like {@link Outcome}: it compares two {@link ProjectFacts} snapshots and
 * answers with a timeline position, or {@link #NONE} when the change is not something one frame
 * shows (a transcript, a cut, a filler removed). The card then simply has no thumbnails.</p>
 */
public final class BeforeAfter {

    public static final long NONE = -1;

    private BeforeAfter() {}

    public static long pick(@NonNull ProjectFacts before, @NonNull ProjectFacts after) {
        if (after.totalMs <= 0) return NONE;

        // 1. Something new on the main line: a slide or a clip.
        Set<String> was = new HashSet<>();
        for (ProjectFacts.ClipFacts c : before.spine) was.add(c.id);
        for (ProjectFacts.ClipFacts c : after.spine) {
            if (!was.contains(c.id)) return clamp(c.startMs + Math.min(700, c.durationMs / 2), after);
        }
        // 2. A new layer (text, picture, visualizer): the first start time with more of them now.
        long layer = firstExtra(before.layerStarts, after.layerStarts);
        if (layer != NONE) return clamp(layer + 300, after);
        // 3. A new transition: at its seam.
        long seam = firstExtra(before.seamMs, after.seamMs);
        if (seam != NONE) return clamp(seam, after);
        // 4. A title now opens the video.
        if (after.titleAtStart && !before.titleAtStart) return clamp(500, after);
        // 5. Captions turned on for a clip.
        Set<String> had = new HashSet<>();
        for (ProjectFacts.ClipFacts c : before.spine) if (c.captionsOn) had.add(c.id);
        for (ProjectFacts.ClipFacts c : after.spine) {
            if (c.captionsOn && !had.contains(c.id)) {
                return clamp(c.startMs + Math.min(1500, c.durationMs / 2), after);
            }
        }
        return NONE;
    }

    /** The earliest value that occurs more often in {@code now} than in {@code was}, or NONE. */
    private static long firstExtra(@NonNull List<Long> was, @NonNull List<Long> now) {
        List<Long> left = new ArrayList<>(was);
        long best = NONE;
        for (Long v : now) {
            if (!left.remove(v) && (best == NONE || v < best)) best = v;
        }
        return best;
    }

    private static long clamp(long ms, @NonNull ProjectFacts after) {
        return Math.max(0, Math.min(ms, after.totalMs - 1));
    }
}

package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Which moment of the video a result card should show twice, before and after (BOT-4 M6).
 *
 * <p>Pure logic over two {@link ProjectFacts} snapshots, so it runs in the JVM harness. It answers
 * only "where do I look, and is there anything to see?". A change you can't see (a transcript, a
 * silence marker, an audio edit) gives {@code null}: no thumbnails, rather than two identical
 * pictures that suggest nothing happened.</p>
 */
public final class BeforeAfter {

    private BeforeAfter() {}

    /** The two project times to grab a frame at. {@code beforeMs} is -1 when the project had no picture. */
    public static final class Plan {
        public final long beforeMs;
        public final long afterMs;
        /** Plain words under the pair: "At the start" or "At 0:30". */
        @NonNull public final String label;

        Plan(long beforeMs, long afterMs, @NonNull String label) {
            this.beforeMs = beforeMs;
            this.afterMs = afterMs;
            this.label = label;
        }
    }

    /** The plan, or null when nothing you can see changed (or there is no picture to show). */
    @Nullable
    public static Plan plan(@NonNull ProjectFacts before, @NonNull ProjectFacts after) {
        if (after.spine.isEmpty()) return null; // nothing to draw (audio only, or emptied out)

        boolean startLook = after.textOverlays != before.textOverlays
                || after.overlayClips != before.overlayClips
                || after.visualizers != before.visualizers
                || after.transitions != before.transitions
                || after.titleAtStart != before.titleAtStart
                || !after.canvasPreset.equals(before.canvasPreset)
                || captionsChanged(before.spine, after.spine);

        int d = firstDifference(before.spine, after.spine);
        long at;
        if (d >= 0) {
            // The first clip that is new, moved or a different length, where it starts in whichever
            // video has it. A title or canvas change still wins: that is seen on frame one.
            at = startLook && (after.titleAtStart != before.titleAtStart
                    || !after.canvasPreset.equals(before.canvasPreset)) ? 0
                    : d < after.spine.size() ? after.spine.get(d).startMs : before.spine.get(d).startMs;
        } else if (startLook) {
            at = 0;
        } else {
            return null;
        }
        long afterMs = clamp(at, after.totalMs);
        long beforeMs = before.spine.isEmpty() ? -1 : clamp(at, before.totalMs);
        String label = at <= 0 ? "At the start" : "At " + clock(at);
        return new Plan(beforeMs, afterMs, label);
    }

    private static int firstDifference(List<ProjectFacts.ClipFacts> a, List<ProjectFacts.ClipFacts> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            ProjectFacts.ClipFacts x = a.get(i), y = b.get(i);
            if (!x.id.equals(y.id) || x.startMs != y.startMs || x.durationMs != y.durationMs
                   ) {
                return i;
            }
        }
        return a.size() == b.size() ? -1 : n;
    }

    private static boolean captionsChanged(List<ProjectFacts.ClipFacts> a, List<ProjectFacts.ClipFacts> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) if (a.get(i).captionsOn != b.get(i).captionsOn) return true;
        return false;
    }

    /** Into [0, total - 1]; the very last millisecond is the last frame. */
    private static long clamp(long ms, long total) {
        return Math.max(0, Math.min(ms, Math.max(0, total - 1)));
    }

    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}

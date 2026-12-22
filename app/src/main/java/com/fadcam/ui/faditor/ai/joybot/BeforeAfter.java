package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Which two pictures a result card shows as "Before" and "After" (BOT-4 M6).
 *
 * <p>Plain Java, so the harness checks it. It compares the video spine of two {@link ProjectFacts} snapshots, finds the
 * first place the picture differs, and names one source frame for each side. The app turns each into a thumbnail. Only
 * the spine is compared: a change to sound, text or a layer gives no pair (no strip is better than a wrong picture).</p>
 */
public final class BeforeAfter {
    private BeforeAfter() { }

    /** One source frame: a media source and the time in it. */
    public static final class Shot {
        @NonNull public final String uri;
        public final long ms;

        Shot(@NonNull String uri, long ms) {
            this.uri = uri;
            this.ms = Math.max(0L, ms);
        }

        boolean same(@Nullable Shot o) {
            return o != null && uri.equals(o.uri) && ms == o.ms;
        }
    }

    /** The two sides. A side is null when there was nothing there (a clip was added or removed). */
    public static final class Pair {
        @Nullable public final Shot before, after;

        Pair(@Nullable Shot before, @Nullable Shot after) {
            this.before = before;
            this.after = after;
        }
    }

    /** The pair to show, or null when the picture did not visibly change or cannot be shown. */
    @Nullable
    public static Pair plan(@NonNull ProjectFacts before, @NonNull ProjectFacts after) {
        // Compare what plays, not which objects play it: a split hands both halves new ids (W1-P072, "split + delete").
        List<ProjectFacts.ClipFacts> was = joined(before.spine), now = joined(after.spine);
        int n = Math.max(was.size(), now.size());
        for (int i = 0; i < n; i++) {
            ProjectFacts.ClipFacts b = i < was.size() ? was.get(i) : null;
            ProjectFacts.ClipFacts a = i < now.size() ? now.get(i) : null;
            if (sameClip(b, a)) continue;
            Shot sb, sa;
            if (b != null && a != null && b.sourceUri.equals(a.sourceUri) && b.inMs == a.inMs) {
                // A still picture shown longer or shorter looks the same on both sides.
                if (b.still && a.still) continue;
                // Cut or extended at the end: the shorter side's last frame against the first frame past it.
                long lo = Math.min(b.durationMs, a.durationMs);
                long inMs = b.inMs;
                Shot kept = shot(b.sourceUri, inMs + Math.max(0L, lo - 1));
                Shot past = shot(b.sourceUri, inMs + lo);
                boolean beforeLonger = b.durationMs > a.durationMs;
                sb = beforeLonger ? past : kept;
                sa = beforeLonger ? kept : past;
            } else {
                sb = b == null ? null : shot(b.sourceUri, b.inMs);
                sa = a == null ? null : shot(a.sourceUri, a.inMs);
            }
            if (sb == null && sa == null) return null;
            if (sb != null && sb.same(sa)) return null;
            return new Pair(sb, sa);
        }
        return null;
    }

    /** The spine with neighbouring pieces that carry straight on in the same source read as one. */
    @NonNull
    private static List<ProjectFacts.ClipFacts> joined(@NonNull List<ProjectFacts.ClipFacts> spine) {
        List<ProjectFacts.ClipFacts> out = new ArrayList<>(spine.size());
        for (ProjectFacts.ClipFacts c : spine) {
            ProjectFacts.ClipFacts last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && !c.sourceUri.isEmpty() && c.sourceUri.equals(last.sourceUri)
                    && Math.abs(c.inMs - (last.inMs + last.durationMs)) <= 2) {
                last.durationMs += c.durationMs;
                continue;
            }
            ProjectFacts.ClipFacts copy = new ProjectFacts.ClipFacts();
            copy.sourceUri = c.sourceUri;
            copy.inMs = c.inMs;
            copy.durationMs = c.durationMs;
            copy.still = c.still;
            out.add(copy);
        }
        return out;
    }

    private static boolean sameClip(@Nullable ProjectFacts.ClipFacts b, @Nullable ProjectFacts.ClipFacts a) {
        if (b == null || a == null) return false;
        return b.sourceUri.equals(a.sourceUri) && b.inMs == a.inMs && b.durationMs == a.durationMs;
    }

    @Nullable
    private static Shot shot(@NonNull String uri, long ms) {
        return uri.isEmpty() ? null : new Shot(uri, ms);
    }
}

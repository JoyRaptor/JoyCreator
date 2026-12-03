package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
        int n = Math.max(before.spine.size(), after.spine.size());
        for (int i = 0; i < n; i++) {
            ProjectFacts.ClipFacts b = i < before.spine.size() ? before.spine.get(i) : null;
            ProjectFacts.ClipFacts a = i < after.spine.size() ? after.spine.get(i) : null;
            if (sameClip(b, a)) continue;
            Shot sb, sa;
            if (b != null && a != null && b.id.equals(a.id) && b.sourceUri.equals(a.sourceUri) && b.inMs == a.inMs) {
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

    @Nullable
    private static Shot shot(@NonNull String uri, long ms) {
        return uri.isEmpty() ? null : new Shot(uri, ms);
    }

    private static boolean sameClip(@Nullable ProjectFacts.ClipFacts b, @Nullable ProjectFacts.ClipFacts a) {
        if (b == null || a == null) return false;
        return b.id.equals(a.id) && b.sourceUri.equals(a.sourceUri) && b.inMs == a.inMs && b.durationMs == a.durationMs;
    }
}

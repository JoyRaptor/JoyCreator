package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * STU-8p, a sound clip's own speed (owner, 12-12: "the audio clip would not sound faster and appear same length"). A
 * clip at speed s plays its trimmed source s times as fast, pitch kept, and lasts (out - in) / s on the timeline, in the
 * preview and in the export alike.
 *
 * <p>Slowing a clip makes it longer. It may not run into the next clip on its own lane (the lane rule: objects on a
 * lane never overlap), so the slowest speed it may take is its source span over the room it has before that clip.
 * Speeding up always fits.</p>
 */
public final class SoundSpeed {

    private SoundSpeed() {}

    /** The slowest and fastest speeds a sound clip may take, as for a film clip. */
    public static final float MIN = 0.1f, MAX = 10f;

    /**
     * The speed {@code clip} may take when {@code wanted} is asked for: {@code wanted} within MIN..MAX, raised as far as
     * needed for the clip to end where the next clip on its lane starts. {@code all} is every sound clip of the project.
     */
    public static float allowed(@NonNull AudioClip clip, @NonNull List<AudioClip> all, float wanted) {
        float s = Math.max(MIN, Math.min(MAX, wanted));
        long room = roomMs(clip, all);
        if (room == Long.MAX_VALUE) return s;
        long span = clip.getSourceSpanMs();
        if (room <= 0L || span <= 0L) return Math.max(s, clip.getSpeed());
        float slowest = (float) (span / (double) room);
        if (s < slowest) {
            // Round up a hair so the length (span / speed, rounded down) never passes the next clip's start.
            s = Math.min(MAX, slowest * 1.0001f);
        }
        return s;
    }

    /** Whether asking {@code wanted} was held back by the next clip on the lane. */
    public static boolean heldBack(@NonNull AudioClip clip, @NonNull List<AudioClip> all, float wanted) {
        float w = Math.max(MIN, Math.min(MAX, wanted));
        return allowed(clip, all, wanted) > w;
    }

    /** The room before the next clip on the same lane, from {@code clip}'s start; MAX_VALUE when none follows. */
    static long roomMs(@NonNull AudioClip clip, @NonNull List<AudioClip> all) {
        String lane = laneOf(clip);
        long start = clip.getOffsetMs();
        long next = Long.MAX_VALUE;
        for (AudioClip o : all) {
            if (o == clip || !lane.equals(laneOf(o))) continue;
            if (o.getOffsetMs() >= start && o.getOffsetMs() < next) next = o.getOffsetMs();
        }
        return next == Long.MAX_VALUE ? Long.MAX_VALUE : next - start;
    }

    private static String laneOf(@NonNull AudioClip c) {
        return c.getLayerId() != null ? c.getLayerId() : "audio";
    }
}

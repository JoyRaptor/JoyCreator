package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.Map;

/**
 * A film clip's start dragged in or out (STU-startdrag): the clip begins where it did, but its footage has moved under what
 * lies over it, and that goes along. What lay over the part cut away begins at the clip's new start and keeps its length; the
 * place it had is remembered, so a start dragged out again puts it back exactly where it was. Known limit: carried away by
 * hand and put back exactly on the clip's start, it cannot be told from one that never left it, and goes to that place too.
 */
final class StartDrag {
    /** By clip, its start in the footage and its speed, and what lies over it: how far before the clip's start that belongs. */
    private final Map<String, Long> cut = new HashMap<>();

    static String key(String clip, long in, float speed, String rider) { return clip + '|' + in + '|' + speed + '|' + rider; }

    /**
     * How far the footage moved on the timeline. Each start is rounded for itself, not their distance: so the sum of many
     * small drags is the one long drag.
     */
    private static long front(float speed, long in, long now) {
        return SpeedSpan.editorRound(speed, now) - SpeedSpan.editorRound(speed, in);
    }

    /**
     * How far {@code rider}, {@code at} ms into the clip, goes when the clip's start goes from {@code in} to {@code now}.
     * {@code lead}: how long the clip loops before its footage (that part keeps its time); {@code was}, {@code is}: how long
     * its footage lasted and lasts. What lies past it keeps its distance from its end.
     */
    long shift(@NonNull String clip, @NonNull String rider, float speed, long in, long now, long at, long lead, long was, long is) {
        long x = at - lead;
        if (x < 0) return 0L;
        if (x >= was) return is - was;
        if (x == 0) x = cut.getOrDefault(key(clip, in, speed, rider), 0L);
        long to = x - front(speed, in, now);
        if (to < 0) {
            cut.put(key(clip, now, speed, rider), to);
            to = 0;
        } else {
            cut.remove(key(clip, now, speed, rider));   // from an earlier drag, undone since
        }
        return lead + to - at;
    }

    /** Whether the moment {@code at} ms into the clip lay in the part cut away. */
    static boolean cutAway(float speed, long in, long now, long at, long lead) {
        return at >= lead && at - lead < front(speed, in, now);
    }
}

package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Map;

/**
 * Where the film clips started before an edit, and how far each that is still there has moved: asked once for every layer
 * of the film, so it is laid out in order once and searched. (Each layer went through all the clips twice: an hour of film
 * under 20 lanes stood still at every edit.) The rule is {@link Timeline#unanchoredDeltaAt}'s: the last clip still there
 * that started at or before the moment; of two at the same moment, the one that comes first in the map.
 */
final class MovedStarts {
    private final long[] was, by;
    private final String[] ids;
    private final int size;
    /** Some clip changed its speed, or had its own start dragged, too. */
    final boolean retimed;

    MovedStarts(@NonNull Map<String, Long> before, @NonNull Map<String, Long> after, boolean retimed) {
        this.retimed = retimed;
        Object[][] all = new Object[before.size()][];
        int n = 0;
        for (Map.Entry<String, Long> e : before.entrySet()) {
            Long now = after.get(e.getKey());
            if (now != null) all[n++] = new Object[]{e.getValue(), now - e.getValue(), e.getKey()};
        }
        Arrays.sort(all, 0, n, (x, y) -> Long.compare((Long) x[0], (Long) y[0]));   // stable: the first stays first
        was = new long[n];
        by = new long[n];
        ids = new String[n];
        int kept = 0;
        for (int i = 0; i < n; i++) {
            long at = (Long) all[i][0];
            if (kept > 0 && was[kept - 1] == at) continue;
            was[kept] = at;
            by[kept] = (Long) all[i][1];
            ids[kept++] = (String) all[i][2];
        }
        size = kept;
    }

    private int at(long ms) {
        int i = Arrays.binarySearch(was, 0, size, ms);
        return i >= 0 ? i : -i - 2;
    }

    /** How far what starts at {@code ms} goes with the film; 0 before the first clip. */
    long deltaAt(long ms) {
        int i = at(ms);
        return i < 0 ? 0L : by[i];
    }

    /** The clip {@code ms} lay over, or null. */
    @Nullable String clipAt(long ms) {
        int i = at(ms);
        return i < 0 ? null : ids[i];
    }

    /** Where {@link #clipAt} started before the edit. */
    long startAt(long ms) {
        int i = at(ms);
        return i < 0 ? 0L : was[i];
    }
}

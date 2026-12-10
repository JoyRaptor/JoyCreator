package com.fadcam.ui.lobby;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Which cards the lobby's Recent work row shows (DOOR-2, DR2-c).
 *
 * <p>Before, the row was the ten newest things of every kind, so a week of recordings pushed every sprite sheet,
 * character and look off it. {@link Mode#PER_KIND} (the default) first gives the newest thing of each kind that
 * exists a slot, then fills the rest with the newest of anything; {@link Mode#NEWEST} is the old row, kept
 * selectable in Settings. Either way the row stays newest first.
 *
 * <p>Plain Java, tested off the phone by {@code tools/jvm-harness/run-recentslots.sh}.</p>
 */
public final class RecentSlots {

    /** How the row is filled. */
    public enum Mode {
        /** The newest of each kind gets a slot, the rest are the newest of anything. */
        PER_KIND,
        /** The newest {@link #CAP} of all kinds, as the row was before 12-09. */
        NEWEST
    }

    /** How many cards the row shows. */
    public static final int CAP = 10;

    private RecentSlots() {}

    /** A saved mode name, or the default ({@link Mode#PER_KIND}) when it is missing or unknown. */
    public static Mode mode(String saved) {
        if (saved != null) {
            for (Mode m : Mode.values()) if (m.name().equals(saved)) return m;
        }
        return Mode.PER_KIND;
    }

    /**
     * The cards to show, newest first.
     *
     * @param newestFirst every candidate, already sorted newest first
     * @param cap         at most this many come back
     * @param kindOf      the kind a candidate counts as (equal keys share a slot); never null for a candidate
     */
    public static <T> List<T> pick(List<T> newestFirst, int cap, Function<T, ?> kindOf, Mode mode) {
        int n = newestFirst.size();
        if (cap <= 0 || n == 0) return new ArrayList<>();
        if (mode == Mode.NEWEST || n <= cap) return new ArrayList<>(newestFirst.subList(0, Math.min(cap, n)));

        // First pass: the newest of each kind (in order, so if there are more kinds than slots the newest kinds win).
        boolean[] take = new boolean[n];
        Set<Object> seen = new HashSet<>();
        int taken = 0;
        for (int i = 0; i < n && taken < cap; i++) {
            if (seen.add(kindOf.apply(newestFirst.get(i)))) { take[i] = true; taken++; }
        }
        // Second pass: the rest of the slots go to the newest of anything not already in.
        for (int i = 0; i < n && taken < cap; i++) {
            if (!take[i]) { take[i] = true; taken++; }
        }
        List<T> out = new ArrayList<>(taken);
        for (int i = 0; i < n; i++) if (take[i]) out.add(newestFirst.get(i));
        return out;
    }
}

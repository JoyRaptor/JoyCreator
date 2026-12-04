package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Selection rules for the "merge in" rail of the Bake group: which sheets go into the bake.
 *
 * <p>Pure, and never changes its input: each call returns the new set. A tap toggles one sheet,
 * a long-press takes the whole stretch from the last tapped sheet to this one, and All / None /
 * Flip cover the rest.</p>
 */
public final class SourcesRail {
    private SourcesRail() {}

    /** The set with [id] added if absent, removed if present. */
    @NonNull
    public static Set<String> toggle(@NonNull Set<String> included, @NonNull String id) {
        Set<String> out = new HashSet<>(included);
        if (!out.remove(id)) out.add(id);
        return out;
    }

    /**
     * Adds every sheet between [anchor] and [target] in rail order, both ends included. With no
     * anchor, or one no longer on the rail, just [target] is added. An unknown target changes
     * nothing.
     */
    @NonNull
    public static Set<String> range(@NonNull List<String> order, @Nullable String anchor,
                                    @NonNull String target, @NonNull Set<String> included) {
        Set<String> out = new HashSet<>(included);
        int to = order.indexOf(target);
        if (to < 0) return out;
        int from = anchor == null ? -1 : order.indexOf(anchor);
        if (from < 0) from = to;
        for (int i = Math.min(from, to); i <= Math.max(from, to); i++) out.add(order.get(i));
        return out;
    }

    /** Every sheet on the rail. */
    @NonNull
    public static Set<String> all(@NonNull List<String> order) {
        return new HashSet<>(order);
    }

    /** No sheet. */
    @NonNull
    public static Set<String> none() {
        return new HashSet<>();
    }

    /** Every sheet that was out comes in, and every sheet that was in goes out. */
    @NonNull
    public static Set<String> flip(@NonNull List<String> order, @NonNull Set<String> included) {
        Set<String> out = new HashSet<>();
        for (String id : new ArrayList<>(order)) if (!included.contains(id)) out.add(id);
        return out;
    }

    /** The selection without sheets that are no longer on the rail. */
    @NonNull
    public static Set<String> prune(@NonNull List<String> order, @NonNull Set<String> included) {
        Set<String> out = new HashSet<>(included);
        out.retainAll(order);
        return out;
    }
}

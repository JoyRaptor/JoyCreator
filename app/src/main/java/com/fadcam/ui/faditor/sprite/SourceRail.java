package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Bake rail's sheet chips: which merged sheets are lit. Tap toggles one, All / None set every chip, and a
 * long press on a chip sets the whole span from the last-tapped chip to it (range select). Every method returns a
 * new set and never touches the one passed in. Pure Java.
 */
public final class SourceRail {
    private SourceRail() { }

    @NonNull
    public static Set<String> toggle(@NonNull Set<String> lit, @NonNull String id) {
        Set<String> out = new HashSet<>(lit);
        if (!out.remove(id)) out.add(id);
        return out;
    }

    @NonNull
    public static Set<String> all(@NonNull List<String> order) {
        return new HashSet<>(order);
    }

    @NonNull
    public static Set<String> none() {
        return new HashSet<>();
    }

    /** What a range press should do: light the span unless the pressed chip is already lit, then grey it. */
    public static boolean rangeOn(@NonNull Set<String> lit, @NonNull String target) {
        return !lit.contains(target);
    }

    /**
     * Set every chip from {@code anchor} to {@code target} (either order, both included) on or off.
     * No (or an unknown) anchor means just the target chip; an unknown target changes nothing.
     */
    @NonNull
    public static Set<String> range(@NonNull List<String> order, @Nullable String anchor, @NonNull String target,
                                    boolean on, @NonNull Set<String> lit) {
        Set<String> out = new HashSet<>(lit);
        int t = order.indexOf(target);
        if (t < 0) return out;
        int a = anchor == null ? -1 : order.indexOf(anchor);
        if (a < 0) a = t;
        List<String> span = new ArrayList<>(order.subList(Math.min(a, t), Math.max(a, t) + 1));
        if (on) out.addAll(span); else out.removeAll(span);
        return out;
    }
}

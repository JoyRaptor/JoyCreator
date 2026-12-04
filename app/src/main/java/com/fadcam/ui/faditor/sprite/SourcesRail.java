package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Set;

/**
 * The SpriteLab Sources rail's rules, with no views in them so a plain JVM can test them.
 *
 * <p>The rail is the strip of sheet chips in the Bake group. A lit chip is merged into the
 * bake; a grey chip is left out but can be restored with one tap. Tap toggles one chip,
 * a long-press lights the whole run from the last tapped chip to this one, and All / None
 * do the lot.</p>
 */
public final class SourcesRail {
    private SourcesRail() {}

    /** Number of source colours (cyan, violet, yellow, pink). */
    public static final int COLOURS = 4;

    /** Flip one sheet between lit and grey. */
    public static void tap(@NonNull Set<String> lit, @NonNull List<String> ids, @NonNull String id) {
        if (!ids.contains(id)) return;
        if (!lit.remove(id)) lit.add(id);
    }

    /**
     * Light every sheet from {@code anchor} to {@code target} inclusive, in rail order, either way.
     * With no usable anchor (never tapped, or its sheet was removed) only the target lights.
     */
    public static void rangeTo(@NonNull Set<String> lit, @NonNull List<String> ids,
                               @Nullable String anchor, @NonNull String target) {
        int to = ids.indexOf(target);
        if (to < 0) return;
        int from = anchor == null ? -1 : ids.indexOf(anchor);
        if (from < 0) from = to;
        for (int i = Math.min(from, to); i <= Math.max(from, to); i++) lit.add(ids.get(i));
    }

    public static void all(@NonNull Set<String> lit, @NonNull List<String> ids) {
        lit.clear();
        lit.addAll(ids);
    }

    public static void none(@NonNull Set<String> lit, @NonNull List<String> ids) {
        lit.clear();
    }

    /** Forget ids whose sheet has left the project, so a stale id never reaches the bake. */
    public static void prune(@NonNull Set<String> lit, @NonNull List<String> ids) {
        lit.retainAll(ids);
    }

    /** Which of the four source colours a rail position wears. */
    public static int colourIndex(int position) {
        return position < 0 ? 0 : position % COLOURS;
    }

    public static String summary(int lit, int total) {
        return lit + " of " + total + (total == 1 ? " sheet" : " sheets");
    }
}

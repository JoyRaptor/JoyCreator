package com.fadcam.ui.faditor.player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Which views take Studio's picture slide. The backdrop is the workspace and never moves, but it sits inside the
 * wrapper adjustment layers grade, so the wrapper is opened and its layers slide one by one. Sliding the wrapper
 * took the backdrop with it, leaving a black strip behind, and moved the black canvas rect twice.
 */
public final class PictureShift {
    private PictureShift() {}

    public static <V> List<V> movers(V container, Function<V, List<V>> children, Predicate<V> holds, Predicate<V> wraps) {
        List<V> out = new ArrayList<>();
        for (V child : children.apply(container)) {
            if (holds.test(child)) continue;
            if (wraps.test(child)) out.addAll(movers(child, children, holds, wraps));
            else out.add(child);
        }
        return out;
    }
}

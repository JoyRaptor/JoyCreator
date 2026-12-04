package com.fadcam.vislab.studio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;

/**
 * When a visualizer's VisLab look cannot be drawn (it was deleted, its file cannot be read, or this
 * phone cannot draw it) the preview and the export both fall back to the classic style (VL-01).
 * That is the right picture, but it used to happen silently. This says WHY, in rules a test can
 * check; the preview chip and the export log use the answer.
 */
public final class LookFallback {
    private LookFallback() {}

    public enum Reason { NONE, MISSING, CANNOT_DRAW }

    /**
     * @param looksLoaded the person's own looks have been read from their folder
     * @param lookId      the look the item names now, null when it uses a plain style
     * @param json        that look's text, null when no such look is known
     * @param cannotDraw  VisLab tried and could not draw it
     */
    @NonNull
    public static Reason why(boolean looksLoaded, @Nullable String lookId, @Nullable String json, boolean cannotDraw) {
        if (lookId == null) return Reason.NONE;
        if (json != null && cannotDraw) return Reason.CANNOT_DRAW;
        if (json == null && looksLoaded) return Reason.MISSING;
        return Reason.NONE;   // still loading, or fine: stay quiet
    }

    /** One line for the export log / report naming each missing look once, or null if none. */
    @Nullable
    public static String exportLine(@NonNull Collection<String> missingIds) {
        if (missingIds.isEmpty()) return null;
        StringBuilder b = new StringBuilder("Look not found, drew the classic style: ");
        boolean first = true;
        for (String id : new LinkedHashSet<>(missingIds)) {
            if (!first) b.append(", ");
            b.append(id);
            first = false;
        }
        return b.toString();
    }
}

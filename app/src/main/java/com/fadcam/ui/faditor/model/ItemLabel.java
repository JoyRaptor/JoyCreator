package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a timeline bar says about an item (NAMING_DESIGN 2026-10-14): the person's own name when it
 * has one, else the automatic label it always had ("IMG", "VIZ", a text's words). A name is a pure
 * label, so an empty or blank one means "no name" and the automatic label stays. Pure Java so the
 * harness pins the rule ({@code run-itemname.sh}).
 */
public final class ItemLabel {
    private ItemLabel() {}

    @NonNull
    public static String of(@Nullable String name, @NonNull String automatic) {
        if (name == null) return automatic;
        String t = name.trim();
        return t.isEmpty() ? automatic : t;
    }

    /** Longest name kept; a chip on a timeline bar has no room for more. */
    public static final int MAX_NAME = 40;

    /** What a typed name becomes: trimmed, runs of whitespace as one space, cut to {@link #MAX_NAME}; blank is null (no name). */
    @Nullable
    public static String clean(@Nullable String typed) {
        if (typed == null) return null;
        String t = typed.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return null;
        return t.length() > MAX_NAME ? t.substring(0, MAX_NAME).trim() : t;
    }

    /** Would typing {@code typed} over {@code current} change anything? (No change records no undo step.) */
    public static boolean changed(@Nullable String current, @Nullable String typed) {
        String a = clean(current), b = clean(typed);
        return a == null ? b != null : !a.equals(b);
    }
}

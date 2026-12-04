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

    /** The name as it is kept: trimmed, and null when blank (= no name, the automatic label stays). */
    @Nullable
    public static String clean(@Nullable String name) {
        if (name == null) return null;
        String t = name.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * The person's name for an item whose name field always holds something (audio, adjustment layers): null while it
     * still holds the automatic label.
     */
    @Nullable
    public static String ownName(@Nullable String stored, @NonNull String automatic) {
        String t = clean(stored);
        return t == null || t.equals(automatic) ? null : t;
    }

    /** What to store back in such a field: the typed name, or the automatic label when cleared. */
    @NonNull
    public static String keptAs(@Nullable String typed, @NonNull String automatic) {
        String t = clean(typed);
        return t == null ? automatic : t;
    }

    /** Drawer header: "Cat 1 \u00b7 Image" (the name, then the kind), or just the kind with no name. */
    @NonNull
    public static String drawerTitle(@Nullable String name, @NonNull String kind) {
        String n = clean(name);
        return (n == null || n.equalsIgnoreCase(kind)) ? kind : n + " \u00b7 " + kind;
    }

    /** "Cat 2 (IMG_0042.jpg) is missing": the person's name and the file, each only when it adds something. */
    @NonNull
    public static String missingText(@Nullable String name, @Nullable String file) {
        String n = clean(name), f = clean(file);
        if (n == null && f == null) return "A file is missing";
        if (n == null) return f + " is missing";
        if (f == null || f.equalsIgnoreCase(n)) return n + " is missing";
        return n + " (" + f + ") is missing";
    }

    /**
     * What a missing-file list calls an item: the person's name with the file in brackets ("Cat 2 (IMG_0042.jpg)"), or the
     * automatic position label it always had ("Overlay 1") when the item has no name.
     */
    @NonNull
    public static String where(@Nullable String name, @Nullable String file, @NonNull String automatic) {
        String n = clean(name), f = clean(file);
        if (n == null) return automatic;
        return (f == null || f.equalsIgnoreCase(n)) ? n : n + " (" + f + ")";
    }

    /** The bar of a sprite nobody has named: its sheet's name, with the frame-key count when it has several. */
    @NonNull
    public static String spriteAuto(@Nullable String sheetName, int keys) {
        String count = keys > 1 ? "✦ " + keys : "✦";
        String sheet = clean(sheetName);
        if (sheet == null) return count;
        return keys > 1 ? sheet + " " + count : sheet;
    }

    /**
     * What a picked sound is called: its file name without the ending. A name that says nothing (a bare number,
     * a random id) keeps the automatic label.
     */
    @NonNull
    public static String audioFileName(@Nullable String file, @NonNull String automatic) {
        String f = clean(file);
        if (f == null) return automatic;
        int dot = f.lastIndexOf('.');
        String stem = clean(dot >= 0 ? f.substring(0, dot) : f);
        if (stem == null || stem.matches("[0-9]+")
                || stem.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            return automatic;
        }
        return stem;
    }

    /** A long name cut with an ellipsis for a bar or chip; the drawer shows it whole. */
    @NonNull
    public static String cut(@NonNull String s, int max) {
        return s.length() <= max || max < 2 ? s : s.substring(0, max - 1) + "\u2026";
    }

    /**
     * One rename as one undo step: applies the new name now (blank clears it) through {@code setter} and returns the
     * Runnable that puts the old name back. The setter is the item's own name field, never Clip.displayName.
     */
    @NonNull
    public static Runnable renameStep(@Nullable String before, @Nullable String after,
                                      @NonNull java.util.function.Consumer<String> setter) {
        final String was = clean(before);
        setter.accept(clean(after));
        return () -> setter.accept(was);
    }
}

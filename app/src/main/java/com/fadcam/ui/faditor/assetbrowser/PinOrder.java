package com.fadcam.ui.faditor.assetbrowser;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * W1-P024 (media browser pin): the pure rules behind {@link AssetPins}, so the phone-free harness checks them
 * (AssetPinsTest). Pinned things come first, in the order they were pinned; everything else keeps its order.
 */
public final class PinOrder {
    private PinOrder() { }

    /** {@code list} with {@code key} added at the end when absent, or removed when present. */
    @NonNull
    public static List<String> toggled(@NonNull List<String> list, @NonNull String key) {
        List<String> out = new ArrayList<>(list);
        if (!out.remove(key)) out.add(key);
        return out;
    }

    /** Pinned items first (stable), then the rest (stable). */
    @NonNull
    public static <T> List<T> pinnedFirst(@NonNull List<T> items, @NonNull Predicate<T> pinned) {
        List<T> first = new ArrayList<>(), rest = new ArrayList<>();
        for (T t : items) (pinned.test(t) ? first : rest).add(t);
        first.addAll(rest);
        return first;
    }

    /** The list stored as one string, a line per entry (a folder or file address has no line breaks). */
    @NonNull
    public static String join(@NonNull List<String> list) {
        return String.join("\n", list);
    }

    @NonNull
    public static List<String> split(@NonNull String stored) {
        List<String> out = new ArrayList<>();
        for (String s : stored.split("\n")) if (!s.isEmpty() && !out.contains(s)) out.add(s);
        return out;
    }

    /** A folder's short name for its chip: the last part of its display path. */
    @NonNull
    public static String shortName(@NonNull String displayPath) {
        String p = displayPath;
        while (p.endsWith("/") && p.length() > 1) p = p.substring(0, p.length() - 1);
        int cut = Math.max(p.lastIndexOf('/'), p.lastIndexOf(':'));
        String s = cut >= 0 && cut < p.length() - 1 ? p.substring(cut + 1) : p;
        return s.isEmpty() ? displayPath : s;
    }
}

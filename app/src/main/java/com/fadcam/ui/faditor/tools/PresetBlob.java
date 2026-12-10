package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * P017 "Save as preset, everywhere": the one shape every tool's saved presets share — a JSON
 * object of name → that tool's own settings. The same shape the grade and FX looks already use
 * ({@code GradePresetStore}, {@code FxPresetStore}), pulled out once so the next tool reuses it
 * instead of copying a third store.
 *
 * <p>Works on the stored text so it is Android-free; {@link UserPresets} keeps the text per
 * tool. Tested by {@code tools/jvm-harness/PresetBlobTest}.</p>
 */
public final class PresetBlob {

    /** Longest preset name kept; longer names are cut, not refused. */
    public static final int MAX_NAME = 40;

    private PresetBlob() { }

    @NonNull
    static JsonObject parse(@Nullable String blob) {
        if (blob == null || blob.trim().isEmpty()) return new JsonObject();
        try {
            JsonElement e = JsonParser.parseString(blob);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException bad) {
            return new JsonObject();   // a damaged store reads as empty, never crashes a drawer
        }
    }

    /** The saved names, sorted case-insensitively. */
    @NonNull
    public static List<String> names(@Nullable String blob) {
        List<String> out = new ArrayList<>(parse(blob).keySet());
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** A cleaned name (trimmed, cut to {@link #MAX_NAME}), or null when nothing is left. */
    @Nullable
    public static String cleanName(@Nullable String raw) {
        if (raw == null) return null;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() > MAX_NAME) s = s.substring(0, MAX_NAME).trim();
        return s.isEmpty() ? null : s;
    }

    /** The blob with {@code settings} saved under {@code name} (replacing one of that name). */
    @NonNull
    public static String put(@Nullable String blob, @NonNull String name, @NonNull JsonObject settings) {
        JsonObject o = parse(blob);
        o.add(name, settings.deepCopy());
        return o.toString();
    }

    @Nullable
    public static JsonObject get(@Nullable String blob, @NonNull String name) {
        JsonElement e = parse(blob).get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject().deepCopy() : null;
    }

    @NonNull
    public static String remove(@Nullable String blob, @NonNull String name) {
        JsonObject o = parse(blob);
        o.remove(name);
        return o.toString();
    }
}

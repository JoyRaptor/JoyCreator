package com.fadcam.vislab.room;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * Which files in the looks folder are only the app's own copies of its built-in looks (or a look
 * nothing was ever put in). MusicScape copies its 46 looks into the Joy Creator folder the first
 * time it opens, and the Library then said "50 items" to someone who had made two. They are still
 * under Supplies and presets; they are just not counted, or shown, as the person's own.
 *
 * <p>A file is remembered with its length: change a look and it is the person's from that moment.</p>
 */
public final class BuiltInFiles {

    private BuiltInFiles() {}

    private static final String PREFS = "vislab", KEY = "built_in_files";

    /** The files as last written, "path|length". */
    public static Set<String> read(Context c) {
        return read(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
    }

    static Set<String> read(SharedPreferences p) {
        return new HashSet<>(p.getStringSet(KEY, new HashSet<>()));
    }

    /** True when the file at {@code path} is still the untouched copy that was remembered. */
    public static boolean has(Set<String> known, String path, long length) {
        return known.contains(path + "|" + length);
    }

    /** What the file at {@code rel} holds now: remembered when it is nobody's work, forgotten when it is somebody's. */
    static void note(Set<String> known, String rel, String text, String factoryText) {
        known.removeIf(k -> k.startsWith(rel + "|"));
        if (text.equals(factoryText) || BlankLook.is(text)) {
            known.add(rel + "|" + text.getBytes(StandardCharsets.UTF_8).length);
        }
    }

    static void write(SharedPreferences.Editor ed, Set<String> known) {
        ed.putStringSet(KEY, known);
    }
}

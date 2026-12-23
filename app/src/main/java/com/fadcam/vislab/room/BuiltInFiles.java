package com.fadcam.vislab.room;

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

    private static final String KEY = "built_in_files";

    /** "path|length" for every path whose file name is a look of {@code texts} (name -> its text). */
    static Set<String> byName(Iterable<String> paths, java.util.Map<String, String> texts) {
        java.util.Map<String, Integer> lengths = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, String> e : texts.entrySet()) {
            lengths.put(com.fadcam.joyfolder.ReadableNames.sanitize(e.getKey()) + LookFiles.ENDING, bytes(e.getValue()));
        }
        Set<String> out = new HashSet<>();
        for (String path : paths) {
            Integer n = lengths.get(path.substring(path.lastIndexOf('/') + 1));
            if (n != null) out.add(path + "|" + n);
        }
        return out;
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /** The files as last written, "path|length"; null when MusicScape has not looked since this install. */
    static Set<String> read(SharedPreferences p) {
        return p.contains(KEY) ? new HashSet<>(p.getStringSet(KEY, new HashSet<>())) : null;
    }

    /** True when the file at {@code path} is still the untouched copy that was remembered. */
    public static boolean has(Set<String> known, String path, long length) {
        return known.contains(path + "|" + length);
    }

    /** What the file at {@code rel} holds now: remembered when it is nobody's work, forgotten when it is somebody's. */
    static void note(Set<String> known, String rel, String text, String factoryText) {
        known.removeIf(k -> k.startsWith(rel + "|"));
        if (text.equals(factoryText) || BlankLook.is(text)) {
            known.add(rel + "|" + bytes(text));
        }
    }

    static void write(SharedPreferences.Editor ed, Set<String> known) {
        ed.putStringSet(KEY, known);
    }
}

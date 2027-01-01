package com.fadcam.ui.faditor.gif;

import java.io.File;
import java.util.Map;
import java.util.function.Predicate;

/** The films an export made of GIFs, kept under a name of their own, so that the next one makes none (STU-giftrack). Pure Java. */
public final class KeptFilms {
    private static final String STILL = "single.png";

    private KeptFilms() { }

    /** What is kept for {@code key}, or null. A half or broken one that {@code reads} cannot open is none: it is made anew. */
    public static File find(File dir, String key, Predicate<File> reads) {
        // One that stood still ("still.png") is tried again: the phone may only have been short of room or memory then.
        File[] had = dir.listFiles((d, name) -> name.startsWith(key) && (name.endsWith(".mp4") || name.endsWith(STILL)));
        if (had != null) for (File f : had) if (f.length() > 0 && reads.test(f)) return f;
        return null;
    }

    /** How long the kept film is; 0 for a picture. */
    public static long ms(File kept, String key) {
        String name = kept.getName();
        return name.endsWith(STILL) ? 0 : Long.parseLong(name.substring(key.length(), name.length() - 4));
    }

    /**
     * The room an export still needs for its GIFs: each film, and one round of it beside that while it is made. One that is kept
     * takes none (STU-gifroom).
     *
     * @param lasts how long each film is, by its key
     */
    public static long room(File dir, Map<String, Long> lasts, long bitsPerSecond, Predicate<File> reads) {
        long bytes = 0;
        for (Map.Entry<String, Long> e : lasts.entrySet()) {
            if (find(dir, e.getKey(), reads) == null) bytes += 2 * e.getValue() * bitsPerSecond / 8000;
        }
        return bytes;
    }
}

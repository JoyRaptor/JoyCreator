package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import java.util.List;
import java.util.Locale;

/**
 * P002 lecture mode: the words and the place of a chapter title card. Pure, so the JVM harness checks it.
 *
 * <p>Offline there is no model to name a topic, so a title is the first few words the speaker says in that
 * chapter ("Now the second law"), cleaned of ums and trailing punctuation, which is how a person skimming a
 * talk finds their place. Joybot with a key can rename them.</p>
 */
public final class ChapterTitles {

    private ChapterTitles() {}

    /** How long a chapter title stays on screen. */
    public static final long SHOW_MS = 3500;
    /** Words in a title at most. */
    public static final int MAX_WORDS = 5;

    /** "now the second law" from {"um", "now,", "the", "second", "law", "says"...} → "Now the second law says". */
    @NonNull
    public static String titleFrom(@NonNull List<String> words) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String raw : words) {
            if (n >= MAX_WORDS) break;
            String w = raw == null ? "" : raw.trim();
            if (w.isEmpty() || Fillers.isFiller(w)) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
            n++;
            if (w.endsWith(".") || w.endsWith("?") || w.endsWith("!")) break;   // a title stops at its sentence's end
        }
        String t = sb.toString().replaceAll("[\\s.,;:!?…-]+$", "").replaceAll("^[\\s,;:…-]+", "");
        if (t.isEmpty()) return "";
        return t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
    }

    /**
     * Where a moment of a spine clip's source (ms) sits on the timeline, or -1 outside the clip. Cut spans stay on
     * the timeline (playback jumps them), so this is the plain trim-and-speed mapping, the inverse of
     * {@code Clip.mapToSourceMs}.
     */
    public static long toTimeline(long clipStartMs, long loopBeforeMs, long inMs, long outMs, float speed, long srcMs) {
        if (srcMs < inMs || srcMs >= outMs) return -1;
        float s = speed > 0 ? speed : 1f;
        return clipStartMs + loopBeforeMs + (long) ((srcMs - inMs) / s);
    }
}

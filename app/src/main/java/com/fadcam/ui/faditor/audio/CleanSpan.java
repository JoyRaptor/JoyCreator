package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which stretch of a recording a clean-up's copy holds. A sound clip is cleaned from edge to edge, and outside that the
 * copy is empty: a cleaned piece dragged wider played silence there (12-22). A little is cleaned past each edge, and
 * when that is not enough the clip's card offers to clean the rest. Read from the copy's name ({@link BakedAudioCache}
 * writes {@code chain-start-end-key.m4a}), so clips cleaned before this are covered as well.
 */
public final class CleanSpan {
    /** Cleaned past each edge, so moving an edge a little needs nothing. */
    public static final long SPARE_MS = 5000;
    /** An edge this far out is rounding, not a gap anyone hears. */
    private static final long SLACK_MS = 50;
    /** Before the name of a copy whose film has holes in its sound, when they were kept (STU-cleanholes). Older ones have them closed. */
    static final String IN_TIME = "intime-";
    private static final Pattern NAME = Pattern.compile("(?:unlevelled-)?(?:intime-)?([a-z0-9_]+)-(\\d+)-(\\d+)-[0-9a-f]{16}\\.m4a");

    @NonNull public final String chain;
    public final long startMs, endMs;

    private CleanSpan(String chain, long startMs, long endMs) { this.chain = chain; this.startMs = startMs; this.endMs = endMs; }

    /** What the copy at {@code path} holds, or null when its name does not say (Studio Voice's copies). */
    @Nullable
    public static CleanSpan of(@Nullable String path) {
        if (path == null) return null;
        Matcher m = NAME.matcher(path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1));
        if (!m.matches()) return null;
        try {
            return new CleanSpan(m.group(1), Long.parseLong(m.group(2)), Long.parseLong(m.group(3)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether the copy at {@code path} was made with the holes of its film kept. */
    public static boolean inTime(@Nullable String path) {
        if (path == null) return false;
        String n = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        return n.startsWith(IN_TIME) || n.startsWith("unlevelled-" + IN_TIME);
    }

    /** Whether a clip playing {@code [inMs, outMs]} of the recording reaches past the copy, into silence. */
    public boolean misses(long inMs, long outMs) { return inMs < startMs - SLACK_MS || outMs > endMs + SLACK_MS; }

    /** Where to start cleaning for a clip that starts at {@code inMs}. */
    public static long from(long inMs) { return Math.max(0, inMs - SPARE_MS); }

    /** Where to stop, for a clip that ends at {@code outMs} of a recording {@code sourceMs} long (0 = not known). */
    public static long to(long outMs, long sourceMs) { return sourceMs > 0 ? Math.max(outMs, Math.min(sourceMs, outMs + SPARE_MS)) : outMs; }
}

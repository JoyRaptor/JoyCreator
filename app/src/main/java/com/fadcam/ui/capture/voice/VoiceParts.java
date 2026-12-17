package com.fadcam.ui.capture.voice;

import java.util.Collection;
import java.util.Locale;

/** Names and lengths of a recording's part files ("part-001.wav", ...). Pure. */
public final class VoiceParts {
    /** The recording's saved state, next to its parts. */
    public static final String JSON = "voice.json";
    private static final String PREFIX = "part-", SUFFIX = ".wav";
    /** A plain WAV header, as Studio's VoiceoverRecorder writes it. */
    public static final int WAV_HEADER = 44;

    private VoiceParts() {}

    /** The next free part name after the highest one already there. */
    public static String nextName(Collection<String> existing) {
        int max = 0;
        for (String n : existing) {
            if (n == null || !n.startsWith(PREFIX) || !n.endsWith(SUFFIX)) continue;
            try {
                max = Math.max(max, Integer.parseInt(n.substring(PREFIX.length(), n.length() - SUFFIX.length())));
            } catch (NumberFormatException ignored) {
                // not one of ours
            }
        }
        return String.format(Locale.ROOT, "%s%03d%s", PREFIX, max + 1, SUFFIX);
    }

    /** One of a recording's part files ("part-001.wav"). */
    public static boolean isPart(String name) {
        if (name == null || !name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return false;
        String mid = name.substring(PREFIX.length(), name.length() - SUFFIX.length());
        if (mid.isEmpty()) return false;
        for (int i = 0; i < mid.length(); i++) if (!Character.isDigit(mid.charAt(i))) return false;
        return true;
    }

    /**
     * LIB-v2: the paths the Library leaves out of a list of folder files: in a folder that holds a recording's
     * {@link #JSON}, its parts and the JSON itself (the recording shows as its one sound file, {@link VoiceBounce}).
     * A part-001.wav anywhere else is a file like any other.
     */
    public static java.util.Set<String> hiddenInLibrary(Collection<String> paths) {
        java.util.Set<String> takes = new java.util.HashSet<>();
        for (String p : paths) if (p != null && nameOf(p).equals(JSON)) takes.add(parentOf(p));
        java.util.Set<String> out = new java.util.HashSet<>();
        if (takes.isEmpty()) return out;
        for (String p : paths) {
            if (p == null || !takes.contains(parentOf(p))) continue;
            String n = nameOf(p);
            if (n.equals(JSON) || isPart(n) || n.endsWith(".tmp")) out.add(p);
        }
        return out;
    }

    private static String nameOf(String p) { int i = p.lastIndexOf('/'); return i < 0 ? p : p.substring(i + 1); }

    private static String parentOf(String p) { int i = p.lastIndexOf('/'); return i < 0 ? "" : p.substring(0, i); }

    /** Length of a 16-bit mono WAV of {@code bytes} at {@code rate}. */
    public static long wavMs(long bytes, int rate) {
        if (rate <= 0) return 0;
        return Math.max(0, bytes - WAV_HEADER) * 1000L / (2L * rate);
    }
}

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

    /** Length of a 16-bit mono WAV of {@code bytes} at {@code rate}. */
    public static long wavMs(long bytes, int rate) {
        if (rate <= 0) return 0;
        return Math.max(0, bytes - WAV_HEADER) * 1000L / (2L * rate);
    }
}

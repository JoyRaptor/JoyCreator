package com.fadcam.ui.faditor.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/** Times in the editor's own words: written for the clocks on screen, and read back from what a person types. */
public final class TimeFormatter {

    private static final long HOUR_MS = 3_600_000L;

    private TimeFormatter() {}

    /** 01:23, and 01:02:03 from an hour on. */
    @NonNull
    public static String formatAuto(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        if (ms < HOUR_MS) return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    /** 01:23.4: minutes however many, and tenths. */
    @NonNull
    public static String formatMmSsTenths(long ms) {
        long tenths = Math.max(0L, ms) / 100L;
        return String.format(Locale.US, "%02d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }

    /**
     * SPEC_C: a time somebody typed, in milliseconds: {@code [h:]mm:ss[.fff]} or plain seconds ({@code 4.5}, {@code 90},
     * with or without an {@code s}). A comma counts as a point. Anything else is -1, so the caller can say so instead of quietly using another time.
     *
     * <p>Held by {@code bash tools/jvm-harness/run-frame-time.sh}.</p>
     */
    public static long parseTimecodeMs(@Nullable String raw) {
        if (raw == null) return -1L;
        String s = raw.trim().toLowerCase(Locale.US).replace(',', '.');
        if (s.isEmpty()) return -1L;
        if (s.endsWith("s")) s = s.substring(0, s.length() - 1).trim();
        if (s.isEmpty() || s.contains("-")) return -1L;
        try {
            String[] parts = s.split(":");
            if (parts.length > 3) return -1L;
            String secPart = parts[parts.length - 1].trim();
            String secDigits = secPart;
            String fracDigits = null;
            int dot = secPart.indexOf('.');
            if (dot >= 0) {
                secDigits = secPart.substring(0, dot);
                fracDigits = secPart.substring(dot + 1);
            }
            if (secDigits.isEmpty()) return -1L;
            long seconds = Long.parseLong(secDigits);
            if (seconds < 0) return -1L;
            int fracMs = 0;
            if (fracDigits != null) {
                if (fracDigits.isEmpty()) return -1L;
                if (fracDigits.length() > 3) fracDigits = fracDigits.substring(0, 3);
                while (fracDigits.length() < 3) fracDigits = fracDigits + "0";
                fracMs = Integer.parseInt(fracDigits);
            }
            long minuteTotal = 0;
            for (int i = 0; i < parts.length - 1; i++) {
                long v = Long.parseLong(parts[i].trim());
                if (v < 0) return -1L;
                minuteTotal = minuteTotal * 60 + v;
            }
            return (minuteTotal * 60 + seconds) * 1000 + fracMs;
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /**
     * STU-8c: the time a one-frame export takes from its time field.
     *
     * <p>The field is filled in with the playhead in TENTHS of a second ("00:05.5"). Read back as text, a playhead
     * at 5570 ms became 5500 ms: up to 99 ms early, which is three frames at 30 a second and six at 60, so the
     * image was not the frame on screen (emulator run 49582524637: playhead's frame 168, exported frame 165).
     * Left as it was filled in, the field stands for the playhead itself, to the millisecond. A time the user
     * typed is taken as typed.</p>
     *
     * @param typed           the field's text when Export is pressed
     * @param filledIn        the text the field was opened with
     * @param filledInExactMs the playhead that text was made from
     * @return milliseconds, or -1 when the typed text is not a time ({@link #parseTimecodeMs})
     */
    public static long frameTimeFromField(@Nullable String typed, @Nullable String filledIn,
                                          long filledInExactMs) {
        if (typed != null && filledIn != null && filledInExactMs >= 0L
                && typed.trim().equals(filledIn.trim())) {
            return filledInExactMs;
        }
        return parseTimecodeMs(typed);
    }
}

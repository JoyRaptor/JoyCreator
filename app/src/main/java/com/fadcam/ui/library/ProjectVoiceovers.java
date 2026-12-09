package com.fadcam.ui.library;

import java.util.Locale;

/**
 * Which of a project's sounds is a voiceover, so the Library can show a project's voiceovers with it
 * (FILE-1 FILE-d, second half; owner ruling d: a voiceover belongs with its project). Pure Java.
 *
 * <p>The Studio's recorder names its file {@code voiceover_<time>.wav} and labels the clip "Voiceover"
 * (VoiceoverRecorder, FaditorEditorActivity). Either is enough: a renamed clip keeps its file, and a file
 * the folder copy renamed keeps its label.</p>
 */
public final class ProjectVoiceovers {

    private ProjectVoiceovers() {}

    public static boolean isVoiceover(String label, String source) {
        if (label != null && label.trim().toLowerCase(Locale.ROOT).startsWith("voiceover")) return true;
        if (source == null) return false;
        String s = source;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        s = s.replace("%2F", "/").replace("%2f", "/").replace("%3A", ":").replace("%3a", ":");
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf(':'));
        String name = (slash >= 0 ? s.substring(slash + 1) : s).toLowerCase(Locale.ROOT);
        return name.startsWith("voiceover_") || name.startsWith("voiceover ");
    }
}

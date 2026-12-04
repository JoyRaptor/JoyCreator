package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The text behind the export-failure dialog's Copy button: a short plain report (what went wrong, whether trying
 * again helps, which build and phone, how big the project was, the engine's own words) that a person can paste
 * into a message. Private places are scrubbed: folders and content addresses shrink to the file name.
 * Pure Java, tested off the phone ({@code tools/jvm-harness/run-exportfailreport.sh}).
 */
public final class ExportFailureReport {
    private ExportFailureReport() {}

    /** What the editor knew when the export failed. A field left at its default is left out of the report. */
    public static final class Context {
        @Nullable public String appVersion;
        public int apiLevel = -1;
        @Nullable public String device;
        public int clipCount = -1;
        public long totalMs = -1;
        public boolean hasAudio, hasPip, hasText, audioOnly;
    }

    private static final int MAX_MESSAGE = 1500;

    @NonNull
    public static String build(@NonNull ExportFailureCause cause, @Nullable String errorClass,
                               @Nullable String errorMessage, @NonNull Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Joy Creator export failure\n");
        sb.append("Cause: ").append(cause.name()).append(" - ").append(cause.userMessage).append('\n');
        sb.append(cause.retryable ? "Retry: worth trying again\n" : "Retry: not worth repeating as it is\n");
        if (c.audioOnly) sb.append("Audio only export\n");
        StringBuilder app = new StringBuilder();
        if (c.appVersion != null && !c.appVersion.isEmpty()) app.append("Joy Creator ").append(c.appVersion);
        if (c.apiLevel >= 0) app.append(app.length() > 0 ? ", " : "").append("Android API ").append(c.apiLevel);
        if (c.device != null && !c.device.isEmpty()) app.append(app.length() > 0 ? ", " : "").append(c.device);
        if (app.length() > 0) sb.append("App: ").append(app).append('\n');
        if (c.clipCount >= 0 && c.totalMs >= 0) {
            sb.append("Project: ").append(c.clipCount).append(c.clipCount == 1 ? " clip, " : " clips, ")
                    .append(clock(c.totalMs))
                    .append("; sound: ").append(yn(c.hasAudio))
                    .append(", pip: ").append(yn(c.hasPip))
                    .append(", text: ").append(yn(c.hasText)).append('\n');
        }
        sb.append("Error: ").append(errorClass == null || errorClass.isEmpty() ? "Unknown" : errorClass).append('\n');
        String m = scrub(errorMessage);
        if (m.length() > MAX_MESSAGE) m = m.substring(0, MAX_MESSAGE) + "...";
        if (!m.isEmpty()) sb.append(m).append('\n');
        return sb.toString();
    }

    private static String yn(boolean b) { return b ? "yes" : "no"; }

    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Folders and content addresses shrink to their last part; runs of space tidy up. */
    static String scrub(@Nullable String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?:content|file)://\\S*", "<file>");
        // A path: a slash-led run whose parts may hold single spaces; keep only the last part.
        t = t.replaceAll("(?:/[^/\\s][^/\\n]*?)+/([^/\\s]+\\.[A-Za-z0-9]{1,5})\\b", "$1");
        t = t.replaceAll("(?:/[\\w.\\-]+){2,}", "<folder>");
        return t.replaceAll("[\\r\\n]+", " ").replaceAll("\\s+", " ").trim();
    }
}

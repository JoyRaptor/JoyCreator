package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Classified cause of an export failure — the first stone of the bug-reporting pipeline.
 * Retry is per-cause, decided here, not globally.
 */
public enum ExportFailureCause {
    STORAGE_FULL("Not enough space to save the export. Free up some room and try again.", true),
    SOURCE_MISSING("One of the clips can't be found. It may have been moved or deleted.", false),
    CODEC_FAILURE("This video couldn't be encoded. Try a different quality setting.", false),
    /** STU-exportretry: the phone's video encoder stopped while the film was made, and no second try was made. */
    ENCODER_STOPPED("The phone stopped while making this film. Close other apps that play or record video,"
            + " then try again. Your project is safe.", true),
    /** STU-exportretry: it stopped in the second try as well. */
    ENCODER_GAVE_UP("The phone stopped twice while making this film. Close other apps that play or record video,"
            + " then try again. Your project is safe.", true),
    /** STU-exportretry: it stopped once, and there was no second try because the first one's file would not go. */
    HALF_FILE_STAYS("The phone stopped while making this film, and the unfinished file is still in the way."
            + " Wait a moment, then try again. Your project is safe.", true),
    TRANSIENT_IO("The export was interrupted. Your project is safe.", true),
    /**
     * FIX-5 (2026-09-21): the app's own helper copy was lost mid-export (cache eviction
     * pre-fix-1, or a failed warm remux). Retrying recreates it — this is never the
     * user's clips going missing, so it must not read as SOURCE_MISSING.
     */
    HELPER_LOST("A helper file the export was using went missing — it is recreated on"
            + " retry. Your project is safe.", true),
    /**
     * FIX-5: the pre-flight decode probe found a clip window no frame comes out of.
     * Retrying is cheap (the probe re-runs in about a minute, cool phone) and may pass
     * after a cool-down; the dialog shows the service's message verbatim (clip + source
     * time) rather than this template.
     */
    PREFLIGHT_UNREADABLE("A clip could not be read. Your project is safe.", true),
    /**
     * FIX-5: Media3's muxer watchdog ("no output sample written in N ms") — the pipeline
     * stalled, typically at a clip seam deep in a long export. Deliberately NOT
     * retryable: this exact stall failed twice at the identical 30:35 seam, and each
     * blind retry costs another hour on a hotter phone. The dialog offers options
     * (cool down, split, lower resolution) instead of a Retry loop.
     */
    SEAM_STALL("The export stalled while reading the video and had to stop. Let the phone"
            + " cool down with the app closed, keep it plugged in, then try again — if it"
            + " stops at the same place, trim around that spot. Your project is safe.", false),
    /**
     * STU-1n (12-09): the export's own process died mid-way (Kaleidoscope did on the Note 9) and
     * never said why. The project is untouched, so another go is offered.
     */
    PROCESS_DIED("The export stopped before it finished. Your project is safe, so you can try"
            + " again. The finished parts of a long film are kept, so it carries on from there.", true),
    /**
     * STU-8j: the export service could not use the project file it was handed (none, missing,
     * unreadable, or it held no project). The failure's message says which. The file is kept and a
     * new go writes a fresh one, so another try is offered.
     */
    SNAPSHOT_UNREADABLE("The export could not start because it could not read your project."
            + " Your project is safe, so you can try again.", true),
    /**
     * STU-8j: the export was started again after the app was closed, and the project file it was
     * handed had already been used.
     */
    SNAPSHOT_INTERRUPTED("The export was interrupted when the app was closed. Your project is safe;"
            + " start it again.", true),
    UNKNOWN("Export failed. Your project is safe — nothing was lost.", false);

    /** The error "class" the editor reports for a dead export process (no real exception exists). */
    public static final String PROCESS_DIED_CLASS = "ExportProcessDied";
    /** 12-23: the class the service reports when the phone has no room (before or partway). */
    public static final String NO_ROOM_CLASS = "ExportNoRoom";
    /** STU-8j: the classes the service reports for the two project-file failures above. */
    public static final String SNAPSHOT_UNREADABLE_CLASS = "ExportSnapshotUnreadable";
    public static final String SNAPSHOT_INTERRUPTED_CLASS = "ExportSnapshotInterrupted";
    /** STU-exportretry: the classes the service reports for the three encoder endings above. */
    public static final String ENCODER_STOPPED_CLASS = "ExportEncoderStopped";
    public static final String ENCODER_GAVE_UP_CLASS = "ExportEncoderGaveUp";
    public static final String HALF_FILE_STAYS_CLASS = "ExportHalfFileStays";

    @NonNull public final String userMessage;
    public final boolean retryable;

    ExportFailureCause(@NonNull String userMessage, boolean retryable) {
        this.userMessage = userMessage;
        this.retryable = retryable;
    }

    /**
     * Classify a throwable into a cause. Conservative: loose substring matching is avoided;
     * unrecognized errors fall through to UNKNOWN rather than a confident wrong diagnosis.
     */
    @NonNull
    public static ExportFailureCause classify(@Nullable Throwable error, @Nullable String message) {
        String msg = message != null ? message : "";
        String lower = msg.toLowerCase(java.util.Locale.ROOT);
        String className = error != null ? error.getClass().getName() : "";
        String lowerClass = className.toLowerCase(java.util.Locale.ROOT);

        // FIX-5: check the app-specific failures BEFORE the generic buckets below —
        // a remux ENOENT is a FileNotFoundException too, but it is OUR helper, not the
        // user's missing clip, and the watchdog text deserves its own non-retryable cause.
        // Watchdog stall: "no output sample written in the last N milliseconds".
        if (lower.contains("no output sample written")) {
            return SEAM_STALL;
        }
        // Pre-flight probe failure (service-authored "clip N could not be read at M:SS").
        if (lowerClass.contains("windowprobefailure") || lower.contains("could not be read at")) {
            return PREFLIGHT_UNREADABLE;
        }
        // Helper lost: the warm-phase message ("helper file for X") or an ENOENT on a
        // remuxed copy (pre-fix-1 cache eviction, e.g. the 2026-09-21 11:32 failure).
        if (lower.contains("helper file")
                || ((lower.contains("-remuxed-") || lower.contains("remuxed"))
                    && (lower.contains("enoent") || lower.contains("no such file")))) {
            return HELPER_LOST;
        }

        // Storage full — ENOSPC / No space left
        if (lower.contains("enospc") || lower.contains("no space") || lower.contains("not enough space") || lower.contains("storage full")) {
            return STORAGE_FULL;
        }
        if (error instanceof java.io.IOException && lower.contains("space")) {
            // Conservative: only if message clearly indicates space
            return STORAGE_FULL;
        }

        // Source missing — FileNotFoundException is the clear signal
        if (error instanceof java.io.FileNotFoundException) return SOURCE_MISSING;
        if (lowerClass.contains("filenotfoundexception")) return SOURCE_MISSING;
        if (lower.contains("file not found") || lower.contains("enoent") || lower.contains("can't be found") || lower.contains("source file missing")) {
            return SOURCE_MISSING;
        }

        // Interrupted / transient I/O — InterruptedException, FileLock, etc.
        if (error instanceof InterruptedException) return TRANSIENT_IO;
        if (lowerClass.contains("interruptedexception") || lower.contains("interrupted") || lower.contains("file locked") || lower.contains("transient")) {
            return TRANSIENT_IO;
        }
        // IOException with interruption hint
        if (error instanceof java.io.IOException && (lower.contains("interrupted") || lower.contains("locked"))) {
            return TRANSIENT_IO;
        }

        // Codec / format failure — IllegalStateException from encoder, or explicit codec/format text
        if (lower.contains("codec") || lower.contains("encoder") || lower.contains("format") || lower.contains("mime")) {
            // Be conservative: only if message explicitly mentions codec/format, not generic IllegalState
            return CODEC_FAILURE;
        }
        if (error instanceof IllegalStateException && (lower.contains("codec") || lower.contains("encode"))) {
            return CODEC_FAILURE;
        }

        return UNKNOWN;
    }

    @NonNull
    public static ExportFailureCause classify(@Nullable String errorClass, @Nullable String message) {
        // errorClass is a String class name from ExportService broadcast (no Throwable object in UI process)
        String className = errorClass != null ? errorClass : "";
        String lowerClass = className.toLowerCase(java.util.Locale.ROOT);
        String msg = message != null ? message : "";
        String lower = msg.toLowerCase(java.util.Locale.ROOT);
        if (PROCESS_DIED_CLASS.equals(className)) return PROCESS_DIED;
        if (NO_ROOM_CLASS.equals(className)) return STORAGE_FULL;
        // STU-8j: by class first; the message carries a file's own error text that must not steer this.
        if (SNAPSHOT_UNREADABLE_CLASS.equals(className)) return SNAPSHOT_UNREADABLE;
        if (SNAPSHOT_INTERRUPTED_CLASS.equals(className)) return SNAPSHOT_INTERRUPTED;
        if (ENCODER_STOPPED_CLASS.equals(className)) return ENCODER_STOPPED;
        if (ENCODER_GAVE_UP_CLASS.equals(className)) return ENCODER_GAVE_UP;
        if (HALF_FILE_STAYS_CLASS.equals(className)) return HALF_FILE_STAYS;
        if (lower.contains("no output sample written")) return SEAM_STALL;
        if (lowerClass.contains("windowprobefailure") || lower.contains("could not be read at"))
            return PREFLIGHT_UNREADABLE;
        if (lower.contains("helper file")
                || ((lower.contains("-remuxed-") || lower.contains("remuxed"))
                    && (lower.contains("enoent") || lower.contains("no such file"))))
            return HELPER_LOST;
        if (lowerClass.contains("filenotfoundexception")) return SOURCE_MISSING;
        if (lowerClass.contains("interruptedexception")) return TRANSIENT_IO;
        // Delegate to main classifier with a synthetic throwable for class-based checks
        // For string-only, we still want the same substring logic — reuse via null throwable + message
        // but also allow class name to trigger codec etc. via lowerClass
        if (lower.contains("enospc") || lower.contains("no space") || lower.contains("not enough space") || lower.contains("storage full")) return STORAGE_FULL;
        if (lower.contains("file not found") || lower.contains("enoent") || lower.contains("can't be found") || lower.contains("source file missing")) return SOURCE_MISSING;
        if (lower.contains("interrupted") || lower.contains("file locked") || lower.contains("transient")) return TRANSIENT_IO;
        if (lower.contains("codec") || lower.contains("encoder") || lower.contains("format") || lower.contains("mime")) return CODEC_FAILURE;
        return classify((Throwable) null, message);
    }

    @NonNull
    public static ExportFailureCause classify(@Nullable String message) {
        return classify((Throwable) null, message);
    }
}

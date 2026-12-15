package com.fadcam.ui.faditor.export;

/**
 * STU-8j: what the export service does when the project snapshot it was handed cannot be used.
 * Pure Java (no Android), tested off the phone ({@code tools/jvm-harness/run-snapshotfail.sh}).
 *
 * <p>It used to say one thing for every case ("could not read your project"), file the failure as
 * UNKNOWN (so no Retry button while the text said "try again"), and delete the snapshot either way,
 * so the evidence was gone. Now each case is named, the failure can be retried, and the snapshot is
 * kept unless it was read and used. A kept snapshot is swept after a day by the editor when it
 * writes its next one.</p>
 */
public final class SnapshotFailurePolicy {
    private SnapshotFailurePolicy() {}

    /** The "error class" the failure carries; {@link ExportFailureCause} maps it to its cause. */
    public static final String CLASS_UNREADABLE = "ExportSnapshotUnreadable";
    public static final String CLASS_INTERRUPTED = "ExportSnapshotInterrupted";

    /** The names of the two causes ({@link ExportFailureCause#name()}). */
    public static final String CAUSE_UNREADABLE = "SNAPSHOT_UNREADABLE";
    public static final String CAUSE_INTERRUPTED = "SNAPSHOT_INTERRUPTED";

    /** Which case it is, for logs and tests. */
    public static final String CASE_OK = "ok";
    public static final String CASE_NO_PATH = "no_path";
    public static final String CASE_FILE_MISSING = "file_missing";
    public static final String CASE_READ_FAILED = "read_failed";
    public static final String CASE_PARSED_NOTHING = "parsed_nothing";
    public static final String CASE_INTERRUPTED = "interrupted";

    /** The verdict. {@code detail} is plain words for the failure report (empty when ok). */
    public static final class Decision {
        public final boolean ok;
        public final String caseId;
        public final String causeId;
        public final String errorClass;
        public final String detail;
        public final boolean retryable;
        public final boolean deleteSnapshot;

        Decision(boolean ok, String caseId, String causeId, String errorClass, String detail,
                 boolean retryable, boolean deleteSnapshot) {
            this.ok = ok;
            this.caseId = caseId;
            this.causeId = causeId;
            this.errorClass = errorClass;
            this.detail = detail;
            this.retryable = retryable;
            this.deleteSnapshot = deleteSnapshot;
        }
    }

    /**
     * @param pathNull        the start request carried no snapshot path
     * @param fileExists      the file at that path is there (checked before reading)
     * @param readErrorClass  class name of what reading threw, or null if nothing was thrown
     * @param readErrorMessage its message (may be null)
     * @param parsedNull      the file was read and no project came out of it
     * @param redelivered     Android handed the start request again after the process died
     */
    public static Decision decide(boolean pathNull, boolean fileExists, String readErrorClass,
                                  String readErrorMessage, boolean parsedNull, boolean redelivered) {
        if (pathNull) {
            return new Decision(false, CASE_NO_PATH, CAUSE_UNREADABLE, CLASS_UNREADABLE,
                    "No project file was handed to the export: the start request carried none.",
                    true, false);
        }
        if (!fileExists) {
            if (redelivered) {
                return new Decision(false, CASE_INTERRUPTED, CAUSE_INTERRUPTED, CLASS_INTERRUPTED,
                        "The export was started again after the app was closed, and its project"
                                + " file had already been used.", true, false);
            }
            return new Decision(false, CASE_FILE_MISSING, CAUSE_UNREADABLE, CLASS_UNREADABLE,
                    "The project file for this export was not there when the export started.",
                    true, false);
        }
        if (readErrorClass != null) {
            String m = readErrorMessage == null || readErrorMessage.isEmpty()
                    ? "" : ": " + readErrorMessage;
            return new Decision(false, CASE_READ_FAILED, CAUSE_UNREADABLE, CLASS_UNREADABLE,
                    "The project file could not be read (" + readErrorClass + m + ").",
                    true, false);
        }
        if (parsedNull) {
            return new Decision(false, CASE_PARSED_NOTHING, CAUSE_UNREADABLE, CLASS_UNREADABLE,
                    "The project file was read, but no project could be made from it.",
                    true, false);
        }
        return new Decision(true, CASE_OK, null, null, "", false, true);
    }
}

import com.fadcam.ui.faditor.export.ExportFailureCause;
import com.fadcam.ui.faditor.export.ExportFailureReport;
import com.fadcam.ui.faditor.export.SnapshotFailurePolicy;
import com.fadcam.ui.faditor.export.SnapshotFailurePolicy.Decision;

/**
 * STU-8j: "could not read your project". Every way the project file handed to the export can fail
 * names itself, can be retried, and keeps the file; the old code said UNKNOWN, not retryable, and
 * deleted the file in every case.
 */
public class SnapshotFailureTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    public static void main(String[] a) {
        // ---- the owner's report, as the OLD code produced it ----
        String oldMessage = "The export could not start because it could not read your project."
                + " Please try again. Your project is safe.";
        ExportFailureCause old = ExportFailureCause.classify((String) null, oldMessage);   // no class was sent
        System.out.println("OLD code, owner's case: cause=" + old + " retryable=" + old.retryable
                + " snapshotDeleted=true (a finally block deleted it in every case)");
        check("(control: the old code classed it UNKNOWN)", old == ExportFailureCause.UNKNOWN);
        check("(control: ... and not retryable, so no Retry button beside \"try again\")", !old.retryable);

        // ---- the owner's case now: a file that was handed over but could not be read ----
        Decision d = SnapshotFailurePolicy.decide(false, true, "java.io.IOException", "Stale file handle", false, false);
        ExportFailureCause now = ExportFailureCause.classify(d.errorClass, d.detail);
        System.out.println("NEW code, unreadable file: case=" + d.caseId + " cause=" + now + " retryable="
                + now.retryable + " deleteSnapshot=" + d.deleteSnapshot + "\n  detail: " + d.detail);
        check("read failure: not ok", !d.ok);
        check("read failure: cause is SNAPSHOT_UNREADABLE", now == ExportFailureCause.SNAPSHOT_UNREADABLE);
        check("read failure: retryable", now.retryable && d.retryable);
        check("read failure: snapshot kept", !d.deleteSnapshot);
        check("read failure: detail names the exception class and message",
                d.detail.contains("java.io.IOException") && d.detail.contains("Stale file handle"));
        check("read failure: case id", SnapshotFailurePolicy.CASE_READ_FAILED.equals(d.caseId));

        // ---- the other cases ----
        Decision noPath = SnapshotFailurePolicy.decide(true, false, null, null, false, false);
        check("no path: its own case, retryable, nothing to delete",
                SnapshotFailurePolicy.CASE_NO_PATH.equals(noPath.caseId) && noPath.retryable && !noPath.deleteSnapshot);
        check("no path: classifies as SNAPSHOT_UNREADABLE",
                ExportFailureCause.classify(noPath.errorClass, noPath.detail) == ExportFailureCause.SNAPSHOT_UNREADABLE);
        check("no path: says nothing was handed over", noPath.detail.contains("No project file was handed"));

        Decision gone = SnapshotFailurePolicy.decide(false, false, null, null, false, false);
        check("file missing: its own case, retryable",
                SnapshotFailurePolicy.CASE_FILE_MISSING.equals(gone.caseId) && gone.retryable && !gone.deleteSnapshot);
        check("file missing: SNAPSHOT_UNREADABLE",
                ExportFailureCause.classify(gone.errorClass, gone.detail) == ExportFailureCause.SNAPSHOT_UNREADABLE);

        Decision parsed = SnapshotFailurePolicy.decide(false, true, null, null, true, false);
        check("parsed to nothing: its own case, retryable, file kept",
                SnapshotFailurePolicy.CASE_PARSED_NOTHING.equals(parsed.caseId) && parsed.retryable && !parsed.deleteSnapshot);
        check("parsed to nothing: SNAPSHOT_UNREADABLE",
                ExportFailureCause.classify(parsed.errorClass, parsed.detail) == ExportFailureCause.SNAPSHOT_UNREADABLE);

        Decision again = SnapshotFailurePolicy.decide(false, false, null, null, false, true);
        ExportFailureCause againCause = ExportFailureCause.classify(again.errorClass, again.detail);
        check("redelivered after the file was used: interrupted case", SnapshotFailurePolicy.CASE_INTERRUPTED.equals(again.caseId));
        check("redelivered: SNAPSHOT_INTERRUPTED and retryable", againCause == ExportFailureCause.SNAPSHOT_INTERRUPTED && againCause.retryable && again.retryable);
        check("redelivered: tells the person to start it again", againCause.userMessage.contains("start it again"));
        check("redelivered but the file IS there: read as normal",
                SnapshotFailurePolicy.decide(false, true, null, null, false, true).ok);

        // ---- success is untouched ----
        Decision ok = SnapshotFailurePolicy.decide(false, true, null, null, false, false);
        check("success: ok", ok.ok);
        check("success: the snapshot is deleted after the read, as before", ok.deleteSnapshot);
        check("success: nothing to report", ok.causeId == null && ok.errorClass == null && ok.detail.isEmpty());

        // ---- every failure: retryable and no file deleted (exhaustive over the inputs) ----
        int cases = 0, bad = 0;
        boolean[] bs = {false, true};
        String[] errs = {null, "java.io.IOException"};
        for (boolean pathNull : bs) for (boolean exists : bs) for (String err : errs)
            for (boolean parsedNull : bs) for (boolean redelivered : bs) {
                Decision x = SnapshotFailurePolicy.decide(pathNull, exists, err, err == null ? null : "m", parsedNull, redelivered);
                cases++;
                if (x.ok) {
                    // only a real file that read and parsed
                    if (pathNull || !exists || err != null || parsedNull || !x.deleteSnapshot) bad++;
                    continue;
                }
                ExportFailureCause c = ExportFailureCause.classify(x.errorClass, x.detail);
                boolean named = c == ExportFailureCause.SNAPSHOT_UNREADABLE || c == ExportFailureCause.SNAPSHOT_INTERRUPTED;
                if (!named || !c.retryable || !x.retryable || x.deleteSnapshot || x.detail.isEmpty()
                        || !c.name().equals(x.causeId)) bad++;
            }
        check("every input mix (" + cases + "): a failure is named, retryable, keeps the file, never UNKNOWN (" + bad + " bad)", bad == 0);

        // ---- the exception text must not steer the classification ----
        Decision tricky = SnapshotFailurePolicy.decide(false, true, "java.io.IOException", "No space left on device (ENOSPC), codec format", false, false);
        check("an error text that mentions space or codec still reads as the snapshot failure",
                ExportFailureCause.classify(tricky.errorClass, tricky.detail) == ExportFailureCause.SNAPSHOT_UNREADABLE);

        // ---- the constants agree with the enum ----
        check("class constants agree with the enum",
                SnapshotFailurePolicy.CLASS_UNREADABLE.equals(ExportFailureCause.SNAPSHOT_UNREADABLE_CLASS)
                        && SnapshotFailurePolicy.CLASS_INTERRUPTED.equals(ExportFailureCause.SNAPSHOT_INTERRUPTED_CLASS));
        check("cause names agree with the enum",
                SnapshotFailurePolicy.CAUSE_UNREADABLE.equals(ExportFailureCause.SNAPSHOT_UNREADABLE.name())
                        && SnapshotFailurePolicy.CAUSE_INTERRUPTED.equals(ExportFailureCause.SNAPSHOT_INTERRUPTED.name()));

        // ---- wording: "try again" only where Retry is offered; house style ----
        for (ExportFailureCause c : new ExportFailureCause[]{ExportFailureCause.SNAPSHOT_UNREADABLE,
                ExportFailureCause.SNAPSHOT_INTERRUPTED}) {
            String m = c.userMessage.toLowerCase();
            if (m.contains("try again") || m.contains("start it again")) {
                check(c.name() + ": says try again only when Retry is offered", c.retryable);
            }
            check(c.name() + ": no exclamation mark", !c.userMessage.contains("!"));
        }

        // ---- the report the owner copies ----
        ExportFailureReport.Context ctx = new ExportFailureReport.Context();
        String report = ExportFailureReport.build(now, d.errorClass, d.detail, ctx);
        System.out.println("---- report ----\n" + report + "----");
        check("report: names the cause, not UNKNOWN", report.contains("Cause: SNAPSHOT_UNREADABLE") && !report.contains("UNKNOWN"));
        check("report: says Retry is worth trying", report.contains("Retry: worth trying again"));
        check("report: carries the real error class and message", report.contains("Error: ExportSnapshotUnreadable")
                && report.contains("java.io.IOException") && report.contains("Stale file handle"));

        // The editor reads its snapshot back before the hand-over (12-16): a file that does not read fails in the editor,
        // named and with Retry, and is never handed to the export process.
        try {
            String ed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), "UTF-8");
            int write = ed.indexOf("private String writeExportSnapshotFile(@Nullable String preparedJson)");
            int readBack = ed.indexOf("readBackExportSnapshot(storage, out)", write);
            int ret = ed.indexOf("return out.getAbsolutePath();", write);
            check("editor: the snapshot is read back before its path is handed over", write > 0 && readBack > write && readBack < ret);
            check("editor: the read-back parses as ExportService does (ProjectStorage.fromJson on the file's bytes)",
                    ed.contains("if (storage.fromJson(new String(bytes, java.nio.charset.StandardCharsets.UTF_8)) == null)"));
            check("editor: a failed read-back shows the export failure report as SNAPSHOT_UNREADABLE",
                    ed.contains("com.fadcam.ui.faditor.export.SnapshotFailurePolicy.CLASS_UNREADABLE);"));
        } catch (java.io.IOException e) {
            check("editor source readable: " + e, false);
        }
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

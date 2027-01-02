import com.fadcam.ui.faditor.export.ExportLiveness;

import java.io.File;
import java.nio.file.Files;

/**
 * STU-1n (Note 9, 2026-12-09): an export whose process died left "Exporting... 33%" in the editor
 * and the Library's Exporting pill up forever. The export runs in its own process and reports by
 * broadcast; a process that dies outright broadcasts nothing.
 *
 * <p>Part one runs {@link ExportLiveness}, the two decisions the watchers use: a short silence is
 * not a death (grace), and the service's ledger (last start vs last ending) tells a death from an
 * export that ended. Part two pins the wiring in the source: the service writes the start before
 * any work and a cancel as an ending, the editor watches while its progress shows and turns a
 * death into the usual failure dialog with Retry, and the Library's pill watches on its tick.</p>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-exportdeath.sh}</p>
 */
public class ExportDeathTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), "UTF-8");
    }

    /** The body of the first method whose declaration contains {@code signature} (brace matched). */
    static String body(String src, String signature) {
        int at = src.indexOf(signature);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        if (open < 0) return "";
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    public static void main(String[] args) throws Exception {
        // ── Part one: the decisions ──
        check(ExportLiveness.verdict(0L, 0L, false) == ExportLiveness.Verdict.ENDED,
                "no export ever started is not a death");
        check(ExportLiveness.verdict(1000L, 2000L, false) == ExportLiveness.Verdict.ENDED,
                "an export that recorded its ending is not a death");
        check(ExportLiveness.verdict(1000L, 1000L, false) == ExportLiveness.Verdict.ENDED,
                "an ending in the same millisecond as the start counts as an ending");
        check(ExportLiveness.verdict(2000L, 1000L, true) == ExportLiveness.Verdict.RUNNING,
                "started after the last ending and alive is running");
        check(ExportLiveness.verdict(2000L, 1000L, false) == ExportLiveness.Verdict.DIED,
                "started after the last ending and gone is a death (the Kaleidoscope case)");
        check(ExportLiveness.verdict(2000L, 0L, false) == ExportLiveness.Verdict.DIED,
                "the first export ever, gone with no ending, is a death");

        // STU-exportkilled: asked for, and killed before the service had run a line (cloud run 52926319382)
        long wait = ExportLiveness.START_GRACE_MS;
        check(ExportLiveness.verdict(3000L, 1000L, 2000L, 3000L + wait, false, false) == ExportLiveness.Verdict.DIED,
                "asked for, never begun and its process gone is a death");
        check(ExportLiveness.verdict(3000L, 0L, 0L, 3000L + wait, false, false) == ExportLiveness.Verdict.DIED,
                "the first export ever, killed before it began, is a death");
        check(ExportLiveness.verdict(3000L, 1000L, 2000L, 3000L + wait - 1L, false, false) == ExportLiveness.Verdict.RUNNING,
                "a process Android has not made yet is given its time");
        check(ExportLiveness.verdict(3000L, 1000L, 2000L, 3000L + 20L * wait, false, true) == ExportLiveness.Verdict.RUNNING,
                "a slow start whose process is still loading is never called dead, however long it takes");
        check(ExportLiveness.verdict(3000L, 1000L, 2000L, 3000L + 20L * wait, true, true) == ExportLiveness.Verdict.RUNNING,
                "one waiting behind a running export is not dead");
        check(ExportLiveness.verdict(3000L, 3100L, 9000L, 99_000L, false, false) == ExportLiveness.Verdict.ENDED,
                "asked for, begun and ended is an ending");
        check(ExportLiveness.verdict(3000L, 3100L, 2000L, 99_000L, false, true) == ExportLiveness.Verdict.DIED,
                "once begun, the old rule holds");
        check(ExportLiveness.verdict(3000L, 1000L, 3500L, 99_000L, false, false) == ExportLiveness.Verdict.ENDED,
                "cancelled or told before it began is an ending");
        check(ExportLiveness.verdict(0L, 0L, 0L, 99_000L, false, false) == ExportLiveness.Verdict.ENDED,
                "nothing ever asked for is not a death");
        check(wait >= 30_000L, "the wait is no shorter than Android's own longest limit for coming to the front");

        ExportLiveness l = new ExportLiveness();
        check(!l.goneFor(true, 0L), "alive is never gone");
        check(!l.goneFor(false, 1000L), "the first silent look is not a death");
        check(!l.goneFor(false, 1000L + ExportLiveness.GRACE_MS - 1L), "silence just under the grace is not a death");
        check(l.goneFor(false, 1000L + ExportLiveness.GRACE_MS), "silence for the whole grace is a death");
        check(!l.goneFor(true, 1000L + ExportLiveness.GRACE_MS + 1L), "one live look clears it");
        check(!l.goneFor(false, 20_000L), "the count starts again after a live look");
        check(!l.goneFor(false, 20_000L + ExportLiveness.GRACE_MS - 1L), "and needs the whole grace again");
        l.reset();
        check(!l.goneFor(false, 90_000L), "reset forgets the silence");
        check(ExportLiveness.GRACE_MS >= 5_000L && ExportLiveness.GRACE_MS <= 30_000L,
                "the grace covers a slow service start but is short enough to notice a death");

        // ── Part two: the wiring ──
        String svc = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportService.java");
        String onStart = body(svc, "public int onStartCommand(");
        check(onStart.contains("recordExportStarted("), "the service marks an export started on the request, before any work");
        check(body(svc, "private void startExportForProject(").contains("recordExportStarted(runningProjectId)"),
                "the service marks the export's project when it starts (a queued one too)");
        check(body(svc, "private void recordExportStarted(").contains(".commit()"),
                "the start mark is committed, not left to a process that may die");
        check(body(svc, "public void cancelExport(").contains("recordTerminalResult(\"cancelled\""),
                "a cancel is written as an ending, so it never reads as a death");
        check(body(svc, "public static ExportLiveness.Verdict lastExportVerdict(").contains("MODE_MULTI_PROCESS")
                || (body(svc, "public static ExportLiveness.Verdict lastExportVerdict(").contains("freshLedger(")
                    && body(svc, "private static android.content.SharedPreferences freshLedger(").contains("MODE_MULTI_PROCESS")),
                "the ledger is read fresh from disk (another process writes it)");
        String isAlive = body(svc, "public static boolean isAlive(") + body(svc, "private static Boolean processThere(");
        check(isAlive.contains(":export") && isAlive.contains("return true"),
                "alive asks for the :export process and never calls an export dead when it cannot tell");

        // STU-exportkilled: to the front first, and the asking side leaves the mark the killed service never could
        int front = onStart.indexOf("ensureForeground()");
        for (String slow : new String[]{"recordExportStarted(", "ExportSpace.hold(", "ExportCarryOn.add(", "getSharedPreferences(", "startExportInternal("}) {
            check(front >= 0 && front < onStart.indexOf(slow), "the service comes to the front before " + slow + ")");
        }
        check(!body(svc, "public void onCreate(").contains("fromJson") && !body(svc, "private void ensureForeground(").contains("fromJson"),
                "and nothing before that reads the project");
        String ask = body(svc, "public static void ask(");
        check(ask.contains(".commit()") && ask.indexOf(".commit()") < ask.indexOf("startForegroundService("),
                "asking for an export is written down before Android is asked");
        check(ask.contains("catch (RuntimeException") && ask.contains("throw "), "a refusal takes the mark back and is passed on");
        check(!body(svc, "private void recordExportStarted(").contains("ASKED") && !body(svc, "private void recordTerminalResult(").contains("ASKED"),
                "the export's own process never writes the asking side's file");

        String cause = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportFailureCause.java");
        int pd = cause.indexOf("PROCESS_DIED(");
        String pdDecl = pd < 0 ? "" : cause.substring(pd, cause.indexOf("),", pd) + 2);
        check(pdDecl.contains("true)") && pdDecl.contains("Your project is safe"),
                "a dead export is a retryable cause with a plain, reassuring message");
        check(body(cause, "public static ExportFailureCause classify(@Nullable String errorClass").contains("PROCESS_DIED_CLASS"),
                "the editor's dead-export report classifies as that cause");

        String ed = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check(body(ed, "private void showExportProgressStripe(").contains("startExportDeathWatch()"),
                "the editor watches while its export progress shows");
        check(body(ed, "private void hideExportProgressStripe(").contains("stopExportDeathWatch()"),
                "and stops when it hides");
        String hidden = ed.substring(ed.indexOf("Runnable exportDeathWatch"), ed.indexOf("private void startExportDeathWatch("));
        check(hidden.contains("Lifecycle.State.RESUMED") && hidden.indexOf("Lifecycle.State.RESUMED") < hidden.indexOf("onExportProcessDied()"),
                "an editor behind Home leaves the death to be told when the person is back");
        String died = body(ed, "private void onExportProcessDied(");
        check(died.contains("exportUiOnError(") && died.contains("PROCESS_DIED"),
                "a death in the editor becomes the usual failure dialog (it holds Retry)");
        check(died.contains("recordDiedExportSeen("), "and is written down so no other screen tells it again");
        check(body(ed, "private void checkRunningExportState(").contains("diedExportProjectId("),
                "an editor opened after the death still says the export did not finish");

        for (String how : new String[]{"private void doStartOutOfProcessExport(boolean audioOnly,\n                                           @Nullable Long frameTimeMs, boolean frameJpeg,\n                                           boolean queued,\n", "private void doStartNamedRegionExports(", "private void doStartStemExports("}) {
            String start = body(ed, how);
            check(start.contains("ExportService.ask(") && !start.contains("startForegroundService("), how + ") asks through the mark");
        }
        check(body(ed, "private void doStartOutOfProcessExport(boolean audioOnly,\n                                           @Nullable Long frameTimeMs, boolean frameJpeg,\n                                           boolean queued,\n").contains("faditor_export_needs_app_open"),
                "a start Android refuses is told, and does not close the editor");
        check(hidden.contains("Verdict.RUNNING"), "a start still loading keeps its progress up");
        check(body(read("app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java"), "private void startExportFromCard(").contains("ExportService.ask("),
                "Joybot's Export now asks through the mark too");

        String strip = read("app/src/main/java/com/fadcam/ui/livestrip/LiveStrip.java");
        check(body(strip, "public void run(").contains("watchExport()"), "the Library's pill watches on its tick");
        String watch = body(strip, "private void watchExport(");
        check(watch.contains("JOBS.fail(LiveJobs.Kind.EXPORT"), "a death turns the pill to failed");
        check(watch.contains("JOBS.dismiss(LiveJobs.Kind.EXPORT)"), "an ending it missed takes the pill down");
        check(body(strip, "private void onPillTapped(").contains("openEditorOn("),
                "tapping a dead export's pill opens the project, whose editor offers Retry");
        check(ask.contains("LiveStrip.exportAsked()") && ask.indexOf("throw ") < ask.indexOf("LiveStrip.exportAsked()"),
                "the pill knows of an export from the asking on, and of no refused one");
        check(body(strip, "public static void exportAsked(").contains("JOBS.start(LiveJobs.Kind.EXPORT"), "and shows it, so it is watched");
        check(watch.contains("diedExportProjectId != null") && watch.indexOf("JOBS.dismiss(") < watch.indexOf("JOBS.fail("),
                "a death Studio has told leaves the pill");

        System.out.println("ExportDeathTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

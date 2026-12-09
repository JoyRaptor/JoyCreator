import com.fadcam.ui.faditor.export.DeadExportRule;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * STU-1n: a dead {@code :export} process must end the export in plain words, not leave
 * "Exporting... 33%" and the Library pill up forever. Checks the staleness rule
 * ({@link DeadExportRule}) and that the watch is actually wired in.
 */
public class DeadExportTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS  " + name); }
        else { fail++; System.out.println("FAIL  " + name); }
    }

    static String read(String p) {
        try {
            return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    static int count(String hay, String needle) {
        int n = 0, i = 0;
        while ((i = hay.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }

    public static void main(String[] args) {
        final long G = DeadExportRule.START_GRACE_MS, T = DeadExportRule.CHECK_EVERY_MS;

        // ── The rule ──
        DeadExportRule r = new DeadExportRule();
        check("not watching: never dead", !r.check(10 * G, false) && !r.check(11 * G, false));

        r = new DeadExportRule();
        r.arm(0);
        boolean any = false;
        for (long t = 0; t <= 4L * 3600_000L; t += T) any |= r.check(t, true);
        check("slow but alive export (4 h of checks) is never dead", !any && r.isWatching());

        r = new DeadExportRule();
        r.arm(0);
        any = false;
        for (long t = 0; t < G; t += T) any |= r.check(t, false);
        check("absent while the process may still be starting: not dead", !any);

        r = new DeadExportRule();
        r.arm(0);
        any = false;
        for (long t = G; t <= 50 * G; t += T) any |= r.check(t, null);
        check("Android cannot say (null): never dead", !any);

        r = new DeadExportRule();
        r.arm(0);
        boolean first = r.check(G, false);
        boolean second = r.check(G + T, false);
        boolean third = r.check(G + 2 * T, false);
        check("one absence is not enough", !first);
        check("two absences in a row: dead", second);
        check("dead is reported once, then the watch stops", !third && !r.isWatching());

        r = new DeadExportRule();
        r.arm(0);
        r.check(G, false);
        r.check(G + T, true);
        check("an alive answer between absences resets the count", !r.check(G + 2 * T, false));

        r = new DeadExportRule();
        r.arm(0);
        r.arm(G);   // a later broadcast while already watching keeps the original start
        r.check(G, false);
        check("arming again keeps the start time", r.check(G + T, false));

        r = new DeadExportRule();
        r.arm(0);
        r.disarm();
        check("disarmed (export said it ended): never dead", !r.check(G, false) && !r.check(G + T, false));
        r.arm(5 * G);
        check("re-armed for the next export starts a new grace", !r.check(5 * G + T, false) && !r.check(5 * G + 2 * T, false));

        // ── The wiring ──
        String base = "app/src/main/java/com/fadcam/";
        String watch = read(base + "ui/faditor/export/ExportDeathWatch.java");
        String service = read(base + "ui/faditor/export/ExportService.java");
        String parts = read(base + "ui/faditor/export/ExportSheetParts.java");
        String strip = read(base + "ui/livestrip/LiveStrip.java");
        String editor = read(base + "ui/faditor/FaditorEditorActivity.java");

        check("ExportDeathWatch exists and uses DeadExportRule", watch.contains("DeadExportRule"));
        check("the watch looks for the :export process", watch.contains("\":export\""));
        check("the watch disarms on completed/error/cancelled", watch.contains("ACTION_EXPORT_COMPLETED")
                && watch.contains("ACTION_EXPORT_ERROR") && watch.contains("ACTION_EXPORT_CANCELLED"));
        check("a dead export goes through ExportService.reportDeadExport", watch.contains("ExportService.reportDeadExport("));
        int rde = service.indexOf("public static void reportDeadExport(");
        String body = rde < 0 ? "" : service.substring(rde, Math.min(service.length(), rde + 2500));
        check("reportDeadExport broadcasts the existing error action", body.contains("ACTION_EXPORT_ERROR"));
        check("reportDeadExport writes the result ledger (editor reopened later)", body.contains("last_export_status"));
        check("reportDeadExport clears the stale running notice", body.contains("cancel(NOTIFICATION_ID)"));
        check("reportDeadExport reuses the plain retryable text", body.contains("ExportFailureCause.TRANSIENT_IO")
                && body.contains("InterruptedException"));
        check("export sheet listeners install the watch", parts.contains("ExportDeathWatch.install("));
        check("the Library pill installs the watch", strip.contains("ExportDeathWatch.install("));
        check("Stop disarms the watch", parts.contains("ExportDeathWatch.disarm("));
        check("the editor arms the watch when it starts or returns to an export",
                count(editor, "ExportDeathWatch.expect(") >= 3);
        check("cancel always tells the screens (no silent cancel left to read as a death)",
                count(service, "new Intent(ACTION_EXPORT_CANCELLED)") >= 3);

        System.out.println("DeadExportTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}

import com.fadcam.ui.faditor.export.ExportFailureCause;
import com.fadcam.ui.faditor.export.ExportFailureReport;

/** Export failure report: a plain, copyable text a person can paste to the owner, with no private paths. */
public class ExportFailureReportTest {
    static int fails = 0;
    static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL: " + n); } else System.out.println("ok: " + n); }

    public static void main(String[] a) {
        ExportFailureReport.Context c = new ExportFailureReport.Context();
        c.appVersion = "1.2.3"; c.apiLevel = 28; c.device = "Galaxy Note9";
        c.clipCount = 4; c.totalMs = 125_000; c.hasAudio = true; c.hasPip = false; c.hasText = true;
        c.audioOnly = false;
        String r = ExportFailureReport.build(ExportFailureCause.STORAGE_FULL, "java.io.IOException",
                "write failed: ENOSPC at /storage/emulated/0/Movies/JoyCreator/My Holiday/clip1.mp4 and content://media/external/video/media/42?x=1", c);

        check("names the cause", r.contains("STORAGE_FULL"));
        check("has plain message", r.contains(ExportFailureCause.STORAGE_FULL.userMessage));
        check("says whether retry helps", r.contains("Retry: worth trying again"));
        check("app version", r.contains("1.2.3"));
        check("android level", r.contains("Android API 28"));
        check("device", r.contains("Galaxy Note9"));
        check("project shape", r.contains("4 clips") && r.contains("2:05"));
        check("audio and text noted", r.contains("sound: yes") && r.contains("pip: no") && r.contains("text: yes"));
        check("error class kept", r.contains("java.io.IOException"));
        check("keeps the file name", r.contains("clip1.mp4"));
        check("folder path scrubbed", !r.contains("/storage/emulated") && !r.contains("My Holiday"));
        check("content uri scrubbed", !r.contains("content://") );
        check("non-retryable wording", ExportFailureReport.build(ExportFailureCause.SEAM_STALL, "X", "y", c).contains("Retry: not worth repeating"));
        check("audio-only noted", reportAudio(c).contains("Audio only export"));
        check("null message safe", ExportFailureReport.build(ExportFailureCause.UNKNOWN, null, null, c).contains("UNKNOWN"));
        check("unknown project shape safe", !ExportFailureReport.build(ExportFailureCause.UNKNOWN, null, null, new ExportFailureReport.Context()).contains("-1"));
        check("long message is capped", ExportFailureReport.build(ExportFailureCause.UNKNOWN, "X", new String(new char[5000]).replace('\0', 'z'), c).length() < 2500);
        check("single clip wording", ExportFailureReport.build(ExportFailureCause.UNKNOWN, "X", "y", one()).contains("1 clip,"));

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
    static ExportFailureReport.Context one() { ExportFailureReport.Context c = new ExportFailureReport.Context(); c.clipCount = 1; c.totalMs = 5000; return c; }
    static String reportAudio(ExportFailureReport.Context c) {
        ExportFailureReport.Context d = new ExportFailureReport.Context(); d.audioOnly = true; d.clipCount = 2; d.totalMs = 1000;
        return ExportFailureReport.build(ExportFailureCause.UNKNOWN, "X", "y", d);
    }
}

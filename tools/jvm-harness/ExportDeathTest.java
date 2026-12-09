import com.fadcam.ui.faditor.export.ExportDeathCheck;
import com.fadcam.ui.faditor.export.ExportFailureCause;

/** STU-1n: a silently dead export process is called dead once, and offered a Retry. */
public class ExportDeathTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    public static void main(String[] a) {
        ExportDeathCheck c = new ExportDeathCheck();
        check("not armed: a dead process is not news", !c.look(false, false) && !c.look(false, false));

        c.arm();
        check("process alive: running", !c.look(true, false));
        check("notice up without a process (Android's view lags): running", !c.look(false, true));
        check("one miss alone is not death (finish and broadcast in flight)", !c.look(false, false));
        check("two misses in a row: dead", c.look(false, false));
        check("dead is announced once", !c.armed() && !c.look(false, false));

        c.arm();
        c.look(false, false);
        c.look(true, false);
        check("a sign of life between misses starts the count again", !c.look(false, false));
        check("then two in a row again: dead", c.look(false, false));

        c.arm();
        c.look(false, false);
        c.disarm();
        check("finished/failed/cancelled broadcast disarms", !c.look(false, false) && !c.look(false, false));

        c.arm();
        c.look(false, false);
        c.arm();
        check("fresh progress resets the count", !c.look(false, false));

        ExportFailureCause d = ExportFailureCause.classify(ExportFailureCause.PROCESS_DIED_CLASS,
                "The export stopped unexpectedly. Your project is safe; try again.");
        check("the watch's report classifies as PROCESS_DIED", d == ExportFailureCause.PROCESS_DIED);
        check("PROCESS_DIED offers Retry", d.retryable);
        check("an ordinary unknown failure is not PROCESS_DIED",
                ExportFailureCause.classify("java.lang.RuntimeException", "boom") != ExportFailureCause.PROCESS_DIED);

        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}

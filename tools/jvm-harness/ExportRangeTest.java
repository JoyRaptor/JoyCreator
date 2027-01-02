import com.fadcam.ui.faditor.export.ExportRange;
import com.fadcam.ui.faditor.export.ExportRange.Mode;
import com.fadcam.ui.faditor.export.ExportRange.Result;

/** Job 05: the export sheet's Range choices, pure logic. */
public class ExportRangeTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }
    static Result r(Mode m, long head, long total, long in, long out, String f, String t) {
        return ExportRange.resolve(m, head, total, in, out, f, t);
    }
    public static void main(String[] a) {
        long T = 30000;
        Result w = r(Mode.WHOLE, 5000, T, 0, 0, "", "");
        check("whole ok", w.ok && w.startMs == -1 && w.endMs == -1 && w.lengthMs(T) == T);

        Result p = r(Mode.PLAYHEAD_TO_END, 12500, T, 0, 0, "", "");
        check("head->end", p.ok && p.startMs == 12500 && p.endMs == T && p.lengthMs(T) == 17500);
        check("head at 0 = whole length", r(Mode.PLAYHEAD_TO_END, 0, T, 0, 0, "", "").lengthMs(T) == T);
        check("head at end rejected", !r(Mode.PLAYHEAD_TO_END, T, T, 0, 0, "", "").ok);
        check("head past end rejected", !r(Mode.PLAYHEAD_TO_END, T + 99, T, 0, 0, "", "").ok);
        check("negative head clamps to 0", r(Mode.PLAYHEAD_TO_END, -5, T, 0, 0, "", "").startMs == 0);

        Result s = r(Mode.START_TO_PLAYHEAD, 12500, T, 0, 0, "", "");
        check("start->head", s.ok && s.startMs == 0 && s.endMs == 12500);
        check("start->head at 0 rejected", !r(Mode.START_TO_PLAYHEAD, 0, T, 0, 0, "", "").ok);
        check("start->head past end clamps", r(Mode.START_TO_PLAYHEAD, T + 5, T, 0, 0, "", "").endMs == T);

        Result g = r(Mode.REGION, 0, T, 4000, 9000, "", "");
        check("region", g.ok && g.startMs == 4000 && g.endMs == 9000);
        Result g2 = r(Mode.REGION, 0, T, 25000, 99000, "", "");
        check("region clamps", g2.ok && g2.endMs == T && g2.lengthMs(T) == 5000);
        check("empty region rejected", !r(Mode.REGION, 0, T, 9000, 9000, "", "").ok);
        check("region wholly past end rejected", !r(Mode.REGION, 0, T, 31000, 40000, "", "").ok);

        Result c = r(Mode.CUSTOM, 0, T, 0, 0, "0:02.500", "0:10");
        check("custom m:ss.mmm", c.ok && c.startMs == 2500 && c.endMs == 10000);
        Result c2 = r(Mode.CUSTOM, 0, T, 0, 0, "2.5", "10");
        check("custom seconds", c2.ok && c2.startMs == 2500 && c2.endMs == 10000);
        Result c3 = r(Mode.CUSTOM, 0, T, 0, 0, "0:01,2", "3,5");
        check("custom with commas", c3.ok && c3.startMs == 1200 && c3.endMs == 3500);
        check("custom clamps to", r(Mode.CUSTOM, 0, T, 0, 0, "5", "99").endMs == T);
        check("to == from rejected", r(Mode.CUSTOM, 0, T, 0, 0, "5", "5").error == ExportRange.Error.NOT_AFTER);
        check("to < from rejected", r(Mode.CUSTOM, 0, T, 0, 0, "9", "5").error == ExportRange.Error.NOT_AFTER);
        check("garbage rejected", r(Mode.CUSTOM, 0, T, 0, 0, "abc", "5").error == ExportRange.Error.BAD_TIME);
        check("blank rejected", r(Mode.CUSTOM, 0, T, 0, 0, "1", "").error == ExportRange.Error.BAD_TIME);
        check("from past end rejected", !r(Mode.CUSTOM, 0, T, 0, 0, "40", "50").ok);

        check("prefill", ExportRange.prefill(12500).equals("0:12.500") && ExportRange.prefill(75250).equals("1:15.250"));
        System.out.println(failed == 0 ? "ALL GREEN (" + passed + ")" : "FAILURES: " + failed);
        if (failed > 0) System.exit(1);
    }
}

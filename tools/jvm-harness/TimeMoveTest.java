import com.fadcam.ui.faditor.move.TimeMove;

/** Job 20 (Studio time scrubber for sprites, sound, picture-in-picture): the shared move maths. */
public class TimeMoveTest {
    static int fail = 0;
    static void eq(String what, long want, long got) {
        if (want == got) System.out.println("PASS  " + what);
        else { fail++; System.out.println("FAIL  " + what + " want=" + want + " got=" + got); }
    }
    static final class Fake implements TimeMove.Target {
        long s, e;
        Fake(long s, long e) { this.s = s; this.e = e; }
        public String id() { return "x"; }
        public long startMs() { return s; }
        public long endMs() { return e; }
        public void setSpan(long a, long b) { s = a; e = b; }
    }
    public static void main(String[] a) {
        long[] r = TimeMove.shifted(1000, 4000, 2500);
        eq("closed span keeps its length: start", 2500, r[0]);
        eq("closed span keeps its length: end", 5500, r[1]);
        r = TimeMove.shifted(1000, Long.MAX_VALUE, 2500);
        eq("open-ended stays open-ended", Long.MAX_VALUE, r[1]);
        r = TimeMove.shifted(1000, 1001, 0);
        eq("one-ms span stays at least 1 ms", 1, r[1]);
        eq("negative start clamps to 0", 0, TimeMove.shifted(1000, 2000, -50)[0]);
        eq("negative start keeps length", 1000, TimeMove.shifted(1000, 2000, -50)[1]);
        eq("closed duration", 3000, TimeMove.spanMs(1000, 4000, 10000));
        eq("open duration runs to the end", 9000, TimeMove.spanMs(1000, Long.MAX_VALUE, 10000));
        eq("degenerate duration runs to the end", 9000, TimeMove.spanMs(1000, 1000, 10000));
        eq("duration never below 1", 1, TimeMove.spanMs(5000, Long.MAX_VALUE, 5000));
        Fake f = new Fake(1000, 4000);
        TimeMove.apply(f, 2000);
        eq("apply moves start", 2000, f.s);
        eq("apply moves end", 5000, f.e);
        // end-derived target (audio): setSpan receives both, honours start only
        long[] before = TimeMove.snapshot(f);
        eq("snapshot start", 2000, before[0]);
        eq("snapshot end", 5000, before[1]);
        TimeMove.restore(f, before[0] + 700, before[1] + 700);
        eq("restore sets span", 2700, f.s);
        System.out.println(fail == 0 ? "ALL PASS" : fail + " FAILED");
        if (fail != 0) System.exit(1);
    }
}

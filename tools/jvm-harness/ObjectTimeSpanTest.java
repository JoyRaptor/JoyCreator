import com.fadcam.ui.faditor.move.ObjectTimeSpan;

public class ObjectTimeSpanTest {
    static int pass = 0, fail = 0;
    static void eq(String w, String want, String got) {
        if (want.equals(got)) { pass++; System.out.println("PASS  " + w); }
        else { fail++; System.out.println("FAIL  " + w + " want=" + want + " got=" + got); }
    }
    static String s(long[] a) { return a[0] + ".." + a[1]; }
    public static void main(String[] x) {
        eq("whole span shifts later", "5000..7000", s(ObjectTimeSpan.shift(1000, 3000, 5000)));
        eq("whole span shifts earlier", "0..2000", s(ObjectTimeSpan.shift(1000, 3000, 0)));
        eq("negative start clamps to 0, length kept", "0..2000", s(ObjectTimeSpan.shift(1000, 3000, -400)));
        eq("open end stays open", "5000.." + Long.MAX_VALUE, s(ObjectTimeSpan.shift(1000, Long.MAX_VALUE, 5000)));
        eq("never zero length", "10..11", s(ObjectTimeSpan.shift(10, 10, 10)));
        eq("open length runs to total", "7000", "" + ObjectTimeSpan.displayLength(3000, Long.MAX_VALUE, 10000));
        eq("closed length", "2000", "" + ObjectTimeSpan.displayLength(1000, 3000, 10000));
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

import com.fadcam.ui.faditor.move.SpanShift;

/** Audit #11: the span maths behind Move in time for sprites, sound, PiP, visualizers. */
public class TimedItemMoveTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL " + n); } }

    public static void main(String[] a) {
        long O = SpanShift.OPEN;
        check("window moves whole", SpanShift.end(1000, 4000, 5000) == 8000);
        check("start clamps at 0", SpanShift.start(-50) == 0);
        check("clamped window keeps length", SpanShift.end(1000, 4000, -50) == 3000);
        check("open end stays open", SpanShift.end(2000, O, 7000) == O);
        check("1 ms window survives", SpanShift.end(10, 11, 99) == 100);
        check("window duration", SpanShift.duration(1000, 4000, 30000) == 3000);
        check("open duration runs to total", SpanShift.duration(7000, O, 30000) == 23000);
        check("inverted end runs to total", SpanShift.duration(7000, 5000, 30000) == 23000);
        check("never zero", SpanShift.duration(30000, O, 30000) == 1);
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

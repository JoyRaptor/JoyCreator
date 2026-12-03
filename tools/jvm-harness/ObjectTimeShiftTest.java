import com.fadcam.ui.faditor.move.ObjectTimeShift;

/** Whole-span move maths shared by text, sticker, sprite and visualizer time-scrub. */
public class ObjectTimeShiftTest {
    static int pass = 0, fail = 0;
    static void eq(String what, long want, long got) {
        if (want == got) { pass++; System.out.println("PASS  " + what + " -> " + got); }
        else { fail++; System.out.println("FAIL  " + what + " want=" + want + " got=" + got); }
    }
    public static void main(String[] a) {
        long open = Long.MAX_VALUE;
        eq("later keeps length", 5000, ObjectTimeShift.newEnd(1000, 3000, 3000));
        eq("earlier keeps length", 2500, ObjectTimeShift.newEnd(1000, 3000, 500));
        eq("to zero keeps length", 2000, ObjectTimeShift.newEnd(1000, 3000, 0));
        eq("open end stays open", open, ObjectTimeShift.newEnd(1000, open, 4000));
        eq("end <= start counts as open", open, ObjectTimeShift.newEnd(1000, 1000, 4000));
        eq("negative start clamps to 0", 2000, ObjectTimeShift.newEnd(1000, 3000, -900));
        eq("start clamp", 0, ObjectTimeShift.clampStart(-5));
        eq("start kept", 7, ObjectTimeShift.clampStart(7));
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

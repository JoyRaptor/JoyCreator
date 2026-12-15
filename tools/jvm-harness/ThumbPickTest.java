import com.fadcam.ui.faditor.timeline.ThumbPick;

/** STU-8r: each piece of a cut clip picks its own first frame from the whole-source thumbnail strip. */
public class ThumbPickTest {
    static int passed = 0, total = 0;

    static void eq(String name, int want, int got) {
        total++;
        boolean ok = want == got;
        if (ok) passed++;
        System.out.println((ok ? "ok   " : "FAIL ") + name + " want " + want + " got " + got);
    }

    public static void main(String[] a) {
        eq("piece 1 in-point 0 s of 30 s, 10 thumbs", 0, ThumbPick.indexFor(0, 30000, 10));
        eq("piece 2 in-point 10 s", 3, ThumbPick.indexFor(10000, 30000, 10));
        eq("piece 3 in-point 20 s", 6, ThumbPick.indexFor(20000, 30000, 10));
        eq("in-point at the very end clamps", 9, ThumbPick.indexFor(30000, 30000, 10));
        eq("in-point past the end clamps", 9, ThumbPick.indexFor(45000, 30000, 10));
        eq("zero duration", 0, ThumbPick.indexFor(10000, 0, 10));
        eq("negative duration", 0, ThumbPick.indexFor(10000, -5, 10));
        eq("count 0", 0, ThumbPick.indexFor(10000, 30000, 0));
        eq("negative in-point", 0, ThumbPick.indexFor(-100, 30000, 10));
        if (passed != total) { System.out.println("FAIL " + passed + "/" + total); System.exit(1); }
        System.out.println("PASS " + passed + "/" + total);
    }
}

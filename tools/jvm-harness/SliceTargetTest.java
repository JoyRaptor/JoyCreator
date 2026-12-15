import com.fadcam.ui.faditor.timeline.SliceTarget;

/** STU-8q: the dotted cut line marks the object the Cut button would cut. */
public class SliceTargetTest {
    static int passed = 0, total = 0;

    static void eq(String name, int want, int got) {
        total++;
        boolean ok = want == got;
        if (ok) passed++;
        System.out.println((ok ? "ok   " : "FAIL ") + name + " want " + want + " got " + got);
    }

    public static void main(String[] a) {
        eq("PiP selected, playhead inside, film fallback set: PiP, not film",
                SliceTarget.LAYER, SliceTarget.mark(true, 2000, 8000, 5000, 0));
        eq("PiP selected, playhead before it: nothing", SliceTarget.NONE, SliceTarget.mark(true, 2000, 8000, 1000, 0));
        eq("PiP selected, playhead at its end: nothing", SliceTarget.NONE, SliceTarget.mark(true, 2000, 8000, 8000, 0));
        eq("PiP selected, playhead at its start: PiP", SliceTarget.LAYER, SliceTarget.mark(true, 2000, 8000, 2000, 0));
        eq("no layer item, film clip selected: film", SliceTarget.FILM, SliceTarget.mark(false, 0, 0, 5000, 2));
        eq("nothing selected: nothing", SliceTarget.NONE, SliceTarget.mark(false, 0, 0, 5000, -1));
        if (passed != total) { System.out.println("FAIL " + passed + "/" + total); System.exit(1); }
        System.out.println("PASS " + passed + "/" + total);
    }
}

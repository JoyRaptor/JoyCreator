import com.fadcam.ui.faditor.tools.KnobFollow;

/** W1-P007: a knob baked to follow an object's reading. */
public class KnobFollowTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] a) {
        // A title gliding from x 0.2 to 0.8 over 0..2000 ms, straight line.
        KnobFollow.Keys k = KnobFollow.bake(t -> 0.2f + 0.6f * (t / 2000f), 0, 2000, 10f, 40f, 0.02f);
        check("a moving object gives keys", k != null);
        check("a straight glide thins to its two ends", k.size() == 2);
        check("starts at the knob's value", near(k.value[0], 10f) && k.ms[0] == 0);
        check("ends half way along", near(k.value[k.size() - 1], 40f) && k.ms[k.size() - 1] == 2000);

        // Out and back: up to the middle, down again. The peak must survive thinning.
        KnobFollow.Keys b = KnobFollow.bake(t -> t < 1000 ? t / 1000f : 2f - t / 1000f, 0, 2000, 0f, 1f, 0.02f);
        boolean peak = false;
        for (int i = 0; i < b.size(); i++) if (near(b.value[i], 1f) && Math.abs(b.ms[i] - 1000) <= 40) peak = true;
        check("the turn-around keeps its peak", peak);
        check("and stays sparse", b.size() <= 5);

        // A still object: nothing to follow.
        check("a still object gives null", KnobFollow.bake(t -> 0.5f, 0, 2000, 0f, 1f, 0.02f) == null);

        // An object running to the end of the project bakes a bounded stretch.
        KnobFollow.Keys open = KnobFollow.bake(t -> t / 1000f, 500, Long.MAX_VALUE, 0f, 1f, 0.02f);
        check("an open end is bounded", open != null && open.ms[open.size() - 1] == 500 + KnobFollow.OPEN_END_MS);

        // Where the knob heads.
        check("from the low end it rises half the range", near(KnobFollow.target(0f, 0f, 100f), 50f));
        check("from the high end it falls", near(KnobFollow.target(90f, 0f, 100f), 40f));
        check("never past the top", KnobFollow.target(40f, 0f, 100f) <= 100f);

        System.out.println(failed == 0 ? "KnobFollowTest: all passed" : "KnobFollowTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

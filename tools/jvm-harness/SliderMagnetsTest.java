import com.fadcam.ui.faditor.tools.SliderMagnets;

/** W1-P008: the one Studio slider's soft magnets (zero, every 45 degrees, where the drag started). */
public class SliderMagnetsTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-4f; }

    public static void main(String[] a) {
        // An angle row, -180..180, the drag started at 30 degrees.
        SliderMagnets m = SliderMagnets.forRange(-180f, 180f, 45f, 30f);
        float zero = 0.5f, deg45 = (45f + 180f) / 360f, start = (30f + 180f) / 360f;
        check("zero, nine 45-degree marks (zero shared) and the start", m.count() == 10);
        int hit = m.pull(zero + 0.01f);
        check("near zero: caught by zero", hit >= 0 && near(m.pos(hit), zero));
        check("first catch ticks once", m.entered());
        m.pull(zero + 0.012f);
        check("still on it: no second tick", !m.entered());
        check("the grip holds a little further out", m.pull(zero - 0.03f) >= 0);
        check("and lets go past that", m.pull(zero - 0.06f) < 0);
        hit = m.pull(deg45 - 0.02f);
        check("45 degrees is a magnet", hit >= 0 && near(m.pos(hit), deg45));
        hit = m.pull(start + 0.005f);
        check("where the drag started is a magnet", hit >= 0 && near(m.pos(hit), start));
        check("in between stays free", m.pull(0.45f) < 0);

        // A plain row, 0..100, started at 0: zero and the start are one magnet.
        SliderMagnets p = SliderMagnets.forRange(0f, 100f, 0f, 0f);
        check("plain row started at zero: one magnet", p.count() == 1);
        // A range not containing zero: only the start.
        SliderMagnets q = SliderMagnets.forRange(10f, 400f, 0f, 100f);
        check("zero off the track is left out", q.count() == 1 && near(q.pos(0), 90f / 390f));
        // Empty range: nothing.
        check("empty range: no magnets", SliderMagnets.forRange(5f, 5f, 45f, 5f).count() == 0);
        // release() clears the held magnet, so the next drag's first catch ticks again.
        m.pull(zero);
        m.release();
        m.pull(zero);
        check("after release, a catch ticks again", m.entered());

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}

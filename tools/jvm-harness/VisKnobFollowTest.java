import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.VisLabKeys;
import com.fadcam.ui.faditor.tools.KnobFollow;
import com.fadcam.vislab.studio.VisKnobFollow;

/** W1-P007 in the visualizer drawer: a look's knob baked to follow an object, in the visualizer's own time. */
public class VisKnobFollowTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    static KnobFollow.Source glide(long from, long to) {
        // across from 0.2 to 0.8 over [from, to]; up, size, turn still
        return new KnobFollow.Source("Title", from, to,
                t -> 0.2f + 0.6f * Math.max(0f, Math.min(1f, (t - from) / (float) (to - from))),
                t -> 0.5f, t -> 0.3f, t -> 0f);
    }

    public static void main(String[] a) {
        // A visualizer from 4 s to 10 s; a title gliding across from 5 s to 7 s.
        VisLabKeys k = new VisLabKeys();
        int n = VisKnobFollow.apply(k, VisLabKeys.SIZE, VisLabKeys.minOf(VisLabKeys.SIZE), VisLabKeys.maxOf(VisLabKeys.SIZE),
                glide(5000, 7000), 0, 4000, 10000);
        KeyframeTrack tr = k.keys().get(VisLabKeys.SIZE);
        check("keys were written", n >= 2 && tr != null && !tr.isEmpty());
        check("in the visualizer's own time: the first key at 1 s, not 5 s", near(k.at(VisLabKeys.SIZE, 1000), 1f)
                && k.keys().valueAt(VisLabKeys.SIZE, 1000, -9f) != -9f && tr.keyframes.get(0).timeMs == 1000);
        check("the last key at 3 s (the title's end, 7 s, less the visualizer's start)",
                tr.keyframes.get(tr.keyframes.size() - 1).timeMs == 3000);
        check("starts at the knob's value (Size 100%)", near(k.at(VisLabKeys.SIZE, 1000), 1f));
        check("ends half the range up (Size 100% + 1.125 = 212.5%)", near(k.at(VisLabKeys.SIZE, 3000), 2.125f));
        check("half way along the glide, half way up", near(k.at(VisLabKeys.SIZE, 2000), 1.5625f));

        // Only the stretch both are on screen: a title from 2 s to 6 s on a visualizer from 4 s.
        VisLabKeys k2 = new VisLabKeys();
        VisKnobFollow.apply(k2, VisLabKeys.REACT, 0f, 2f, glide(2000, 6000), 0, 4000, 10000);
        KeyframeTrack t2 = k2.keys().get(VisLabKeys.REACT);
        check("an object that starts earlier is baked from the visualizer's start (local 0)",
                t2 != null && t2.keyframes.get(0).timeMs == 0);

        // Never together: nothing written, the knob keeps its keys.
        VisLabKeys k3 = new VisLabKeys();
        k3.keys().getOrCreate(VisLabKeys.FADE).put(500, 0.4f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        int apart = VisKnobFollow.apply(k3, VisLabKeys.FADE, 0f, 1f, glide(11000, 12000), 0, 4000, 10000);
        check("apart: nothing written", apart == VisKnobFollow.APART && k3.keys().get(VisLabKeys.FADE).keyframes.size() == 1);

        // A still reading: nothing written.
        VisLabKeys k4 = new VisLabKeys();
        int still = VisKnobFollow.apply(k4, VisLabKeys.FADE, 0f, 1f, glide(5000, 7000), 1, 4000, 10000);
        check("a still reading: nothing written", still == VisKnobFollow.STILL && k4.keys().get(VisLabKeys.FADE) == null);

        // A look's own knob, replacing keys it had.
        VisLabKeys k5 = new VisLabKeys();
        String knob = VisLabKeys.knobKey("bars.density");
        k5.keys().getOrCreate(knob).put(100, 0.3f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        k5.keys().getOrCreate(knob).put(5900, 1.7f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        VisKnobFollow.apply(k5, knob, 0f, 2f, glide(5000, 7000), 0, 4000, 10000);
        KeyframeTrack t5 = k5.keys().get(knob);
        boolean oldGone = true;
        for (int i = 0; i < t5.keyframes.size(); i++) if (t5.keyframes.get(i).timeMs == 5900) oldGone = false;
        check("a look's own knob: its old keys replaced", oldGone && t5.keyframes.get(0).timeMs == 1000);
        check("and its reading reaches the picture (knobsAt)", k5.knobsAt(3000) != null
                && near(k5.knobsAt(3000).get("bars.density"), k5.at(knob, 3000)));

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed != 0) System.exit(1);
    }
}

import com.fadcam.ui.faditor.sprite.FeatureBenchJudge;

/**
 * P058 / P060 / P061 device checks' verdicts (SpriteLabBenchActivity modes onion, swipe, undo, reopen). Must pass as
 * built; run with "fault" the judge's planted loose rules are switched on and these checks must then FAIL.
 */
public class SpriteLabFeatureJudgeTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    /** A grey checker with a ghost-tinted patch over this share of it. */
    static int[] preview(double ghostShare) {
        int[] px = new int[10000];
        int ghost = (int) Math.round(ghostShare * px.length);
        for (int i = 0; i < px.length; i++) {
            int grey = (i / 7) % 2 == 0 ? 0x2A : 0x1E;
            px[i] = 0xFF000000 | grey << 16 | grey << 8 | grey;
        }
        // A78BFA at 40 % over grey 0x2A: what the pinned ghost draws.
        int r = (int) (0.6 * 0x2A + 0.4 * 0xA7), g = (int) (0.6 * 0x2A + 0.4 * 0x8B), b = (int) (0.6 * 0x2A + 0.4 * 0xFA);
        for (int i = 0; i < ghost; i++) px[i] = 0xFF000000 | r << 16 | g << 8 | b;
        return px;
    }

    public static void main(String[] a) {
        boolean fault = a.length > 0 && "fault".equals(a[0]);
        FeatureBenchJudge.benchFaultLooseRules = fault;
        System.out.println(fault ? "PLANTED FAULT: loose rules (these checks must fail)" : "the judge as built");

        // pixels
        check("ghost pixel is violet", FeatureBenchJudge.violet(preview(1)[0]));
        check("grey is not", !FeatureBenchJudge.violet(0xFF2A2A2A));
        check("white spot is not", !FeatureBenchJudge.violet(0xFFE0E0E0));
        check("cyan control is not", !FeatureBenchJudge.violet(0xFF22D3EE));
        check("share of a 6 % ghost", Math.abs(FeatureBenchJudge.share(preview(0.06)) - 0.06) < 0.001);
        check("share of nothing is 0", FeatureBenchJudge.share(new int[0]) == 0);

        // P058 onion
        check("onion: ghost only with the pin -> PASS", "PASS".equals(FeatureBenchJudge.onion(0, 0.06, 0)));
        check("onion: no ghost with the pin -> FAIL", "FAIL".equals(FeatureBenchJudge.onion(0, 0.0002, 0)));
        check("onion: violet with no pin too -> FAIL", "FAIL".equals(FeatureBenchJudge.onion(0.05, 0.06, 0)));
        check("onion: ghost stays after letting go -> FAIL", "FAIL".equals(FeatureBenchJudge.onion(0, 0.06, 0.06)));

        // P060 swipe
        check("pane: slice -> play as expected -> PASS", "PASS".equals(FeatureBenchJudge.pane("slice", "play", "play")));
        check("pane: did not move -> FAIL", "FAIL".equals(FeatureBenchJudge.pane("play", "play", "play")));
        check("pane: stayed on slice -> FAIL", "FAIL".equals(FeatureBenchJudge.pane("slice", "slice", "play")));
        check("pane: wrong way -> FAIL", "FAIL".equals(FeatureBenchJudge.pane("play", "clips", "slice")));
        check("pane: nothing read -> FAIL", "FAIL".equals(FeatureBenchJudge.pane("slice", null, "play")));

        // P061 undo
        check("undo: second gone, first kept -> PASS", "PASS".equals(FeatureBenchJudge.undo(0, 1, 1, 0)));
        check("undo: nothing to undo (no file) -> FAIL", "FAIL".equals(FeatureBenchJudge.undo(0, 1, 1, 1)));
        check("undo: went past the first edit -> FAIL", "FAIL".equals(FeatureBenchJudge.undo(0, 1, 1, -1)));
        check("undo: second edit never landed -> FAIL", "FAIL".equals(FeatureBenchJudge.undo(0, 1, 0, -1)));
        check("undo: two same edits prove nothing -> FAIL", "FAIL".equals(FeatureBenchJudge.undo(1, 1, 1, 1)));

        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}

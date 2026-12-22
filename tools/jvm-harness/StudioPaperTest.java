import cc.joycreator.joybrush.android.handoff.StudioPaper;

/** W1-P027: a see-through Studio picture painted on in JoyBrush came back as a solid white block. Runs the app's own rule. */
public final class StudioPaperTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }

    public static void main(String[] args) {
        check(!StudioPaper.under(true, "layer-1"), "a picture layer comes back with no paper, so it stays see-through");
        check(!StudioPaper.under(false, "layer-1"), "a picture layer has no paper with the paper setting off either");
        check(StudioPaper.under(true, null), "a frame or new drawing keeps its paper when the setting is on");
        check(StudioPaper.under(true, ""), "an empty id is no picture layer: the paper stays");
        check(!StudioPaper.under(false, null), "a frame or new drawing leaves the paper out when the setting is off");
        System.exit(failed == 0 ? 0 : 1);
    }
}

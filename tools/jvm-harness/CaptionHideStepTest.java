import com.fadcam.ui.faditor.captions.CaptionHideStep;

import java.util.ArrayList;
import java.util.List;

/** The caption eye: hiding is one step that Undo brings back; hiding what is already hidden is no step. */
public final class CaptionHideStepTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    static final class Box implements CaptionHideStep.Switch {
        boolean on;
        Box(boolean on) { this.on = on; }
        @Override public boolean isOn() { return on; }
        @Override public void set(boolean value) { on = value; }
    }

    public static void main(String[] args) {
        Box one = new Box(true);
        List<CaptionHideStep.Switch> list = new ArrayList<>();
        list.add(one);
        CaptionHideStep step = CaptionHideStep.of(list);
        check(step != null, "hiding a shown caption is a step");
        step.hide();
        check(!one.on, "hidden");
        step.restore();
        check(one.on, "undo shows it again");
        step.hide();
        check(!one.on, "redo hides it");

        Box shown = new Box(true), hidden = new Box(false);
        list = new ArrayList<>();
        list.add(shown);
        list.add(hidden);
        step = CaptionHideStep.of(list);
        step.hide();
        step.restore();
        check(shown.on && !hidden.on, "undo restores each one as it was");

        list = new ArrayList<>();
        list.add(new Box(false));
        check(CaptionHideStep.of(list) == null, "nothing to hide, no step");
        check(CaptionHideStep.of(new ArrayList<>()) == null, "no clips, no step");

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}

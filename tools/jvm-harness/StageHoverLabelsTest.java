import cc.joycreator.avatar.ui.StageHoverLabels;

/**
 * StageHoverLabelsTest (HOV-b, 12-18): what a pen or mouse over each handle on the Avatar stage is told. Pins say their own
 * name; the box's move cross, corners and turn knob say what a drag does; the flip arrow says tap; the turns-about point
 * names what it turns. A bare number (a pin's list index on some layers) never shows as a name.
 */
public class StageHoverLabelsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else { fail++; System.out.println("FAIL: " + what); }
    }

    public static void main(String[] a) {
        ok(StageHoverLabels.forDot(null, 0, "Elbow").equals("Elbow pin: drag to pose"), "a named pin says its name");
        ok(StageHoverLabels.forDot(null, 0, null).equals(StageHoverLabels.PIN), "an unnamed pin says Pin");
        ok(StageHoverLabels.forDot(null, 0, "3").equals(StageHoverLabels.PIN), "a number is not a name");
        ok(StageHoverLabels.forDot(null, 1, null).equals(StageHoverLabels.FLIP), "the flip arrow says tap to flip");
        ok(StageHoverLabels.forDot("corner", 0, null).equals(StageHoverLabels.CORNER), "a corner resizes");
        ok(StageHoverLabels.forDot("turn", 0, null).equals(StageHoverLabels.TURN), "the turn knob rotates");
        ok(StageHoverLabels.forDot("move", 0, null).equals(StageHoverLabels.MOVE), "the cross moves");
        ok(StageHoverLabels.forDot("pivot", 0, "Shoulder").startsWith("Turns about Shoulder"), "the pivot names what it turns about");
        System.out.println("StageHoverLabelsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}

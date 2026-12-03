import com.fadcam.ui.faditor.sprite.SpriteKeys;
import com.fadcam.ui.faditor.sprite.SpriteKeys.Act;

/** SpriteLab keyboard shortcuts: key + modifiers to one action. Pure, no Android. */
public class SpriteKeysTest {
    static int fails = 0;
    static void eq(String what, Object want, Object got) {
        if (!java.util.Objects.equals(want, got)) { fails++; System.out.println("FAIL " + what + ": want " + want + " got " + got); }
    }
    // Android key codes, copied so the test needs no Android jar.
    static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22, SPACE = 62, DEL = 67, FDEL = 112,
            Z = 54, Y = 53, COMMA = 55, PERIOD = 56, A = 29;

    public static void main(String[] a) {
        SpriteKeys.Key k = SpriteKeys.map(LEFT, false, false, false);
        eq("left act", Act.NUDGE, k.act); eq("left dx", -1f, k.dx); eq("left dy", 0f, k.dy);
        k = SpriteKeys.map(RIGHT, true, false, false);
        eq("shift right dx", 10f, k.dx);
        k = SpriteKeys.map(UP, false, false, false);
        eq("up dy", -1f, k.dy);
        k = SpriteKeys.map(DOWN, true, false, false);
        eq("shift down dy", 10f, k.dy);
        eq("space", Act.PLAY, SpriteKeys.map(SPACE, false, false, false).act);
        eq("del", Act.REMOVE_FRAME, SpriteKeys.map(DEL, false, false, false).act);
        eq("fdel", Act.REMOVE_FRAME, SpriteKeys.map(FDEL, false, false, false).act);
        eq("comma prev", Act.PREV_FRAME, SpriteKeys.map(COMMA, false, false, false).act);
        eq("period next", Act.NEXT_FRAME, SpriteKeys.map(PERIOD, false, false, false).act);
        eq("ctrl z", Act.UNDO, SpriteKeys.map(Z, false, true, false).act);
        eq("ctrl shift z", Act.REDO, SpriteKeys.map(Z, true, true, false).act);
        eq("ctrl y", Act.REDO, SpriteKeys.map(Y, false, true, false).act);
        eq("plain z nothing", null, SpriteKeys.map(Z, false, false, false));
        eq("ctrl left nothing", null, SpriteKeys.map(LEFT, false, true, false));
        eq("unknown", null, SpriteKeys.map(A, false, false, false));
        // typing in a text field must never trigger a shortcut
        eq("typing space", null, SpriteKeys.map(SPACE, false, false, true));
        eq("typing del", null, SpriteKeys.map(DEL, false, false, true));
        eq("typing left", null, SpriteKeys.map(LEFT, false, false, true));
        System.out.println(fails == 0 ? "SpriteKeysTest: all pass" : "SpriteKeysTest: " + fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}

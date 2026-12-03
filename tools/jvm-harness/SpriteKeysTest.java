import com.fadcam.ui.faditor.sprite.SpriteKeys;
import com.fadcam.ui.faditor.sprite.SpriteKeys.Act;

/** Sprite Lab keyboard shortcuts (SPRITELAB_PARITY, cloud job 20). Plain Java; key codes are Android's. */
public class SpriteKeysTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    static final int LEFT = 21, RIGHT = 22, UP = 19, DOWN = 20, SPACE = 62, DEL = 67, FDEL = 112, Z = 54, Y = 53, A = 29;
    static SpriteKeys.Result k(int code, boolean shift, boolean ctrl) { return SpriteKeys.map(code, shift, ctrl); }
    public static void main(String[] x) {
        SpriteKeys.Result r = k(LEFT, false, false);
        check("left nudges 1 px left", r.act == Act.NUDGE && r.dx == -1 && r.dy == 0);
        r = k(RIGHT, false, false); check("right nudges +1", r.act == Act.NUDGE && r.dx == 1 && r.dy == 0);
        r = k(UP, false, false); check("up nudges y -1 (screen up)", r.act == Act.NUDGE && r.dx == 0 && r.dy == -1);
        r = k(DOWN, false, false); check("down nudges y +1", r.act == Act.NUDGE && r.dy == 1);
        r = k(DOWN, true, false); check("Shift+down nudges 10", r.act == Act.NUDGE && r.dy == 10);
        r = k(LEFT, true, false); check("Shift+left nudges -10", r.act == Act.NUDGE && r.dx == -10);
        check("Ctrl+arrow is not a nudge", k(LEFT, false, true).act == Act.NONE);
        check("Space plays or pauses", k(SPACE, false, false).act == Act.PLAY_PAUSE);
        check("Delete leaves the frame out", k(DEL, false, false).act == Act.EXCLUDE_FRAME);
        check("forward Delete too", k(FDEL, false, false).act == Act.EXCLUDE_FRAME);
        check("Ctrl+Z undoes", k(Z, false, true).act == Act.UNDO);
        check("Ctrl+Shift+Z redoes", k(Z, true, true).act == Act.REDO);
        check("Ctrl+Y redoes", k(Y, false, true).act == Act.REDO);
        check("plain Z does nothing", k(Z, false, false).act == Act.NONE);
        check("Ctrl+A is left alone", k(A, false, true).act == Act.NONE);
        check("Ctrl+Space is left alone", k(SPACE, false, true).act == Act.NONE);
        System.exit(fails == 0 ? 0 : 1);
    }
}

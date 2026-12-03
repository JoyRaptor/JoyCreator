import com.fadcam.ui.faditor.sprite.SpriteKeys;
import com.fadcam.ui.faditor.sprite.SpriteKeys.Kind;

public class SpriteKeysTest {
    static int fails;
    static void eq(String n, Object a, Object b) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    public static void main(String[] x) {
        SpriteKeys.Act a = SpriteKeys.map(SpriteKeys.KEY_DPAD_LEFT, false, false);
        eq("left kind", a.kind, Kind.NUDGE); eq("left dx", a.dx, -1); eq("left dy", a.dy, 0);
        a = SpriteKeys.map(SpriteKeys.KEY_DPAD_DOWN, true, false);
        eq("shift down", a.dy, 10); eq("shift down dx", a.dx, 0);
        a = SpriteKeys.map(SpriteKeys.KEY_DPAD_UP, false, false); eq("up", a.dy, -1);
        a = SpriteKeys.map(SpriteKeys.KEY_DPAD_RIGHT, true, false); eq("shift right", a.dx, 10);
        eq("space", SpriteKeys.map(SpriteKeys.KEY_SPACE, false, false).kind, Kind.PLAY);
        eq("del", SpriteKeys.map(SpriteKeys.KEY_FORWARD_DEL, false, false).kind, Kind.DELETE);
        eq("bksp", SpriteKeys.map(SpriteKeys.KEY_BACKSPACE, false, false).kind, Kind.DELETE);
        eq("undo", SpriteKeys.map(SpriteKeys.KEY_Z, false, true).kind, Kind.UNDO);
        eq("redo shift", SpriteKeys.map(SpriteKeys.KEY_Z, true, true).kind, Kind.REDO);
        eq("redo y", SpriteKeys.map(SpriteKeys.KEY_Y, false, true).kind, Kind.REDO);
        eq("ctrl arrow is not a nudge", SpriteKeys.map(SpriteKeys.KEY_DPAD_LEFT, false, true).kind, Kind.NONE);
        eq("plain z nothing", SpriteKeys.map(SpriteKeys.KEY_Z, false, false).kind, Kind.NONE);
        eq("unknown", SpriteKeys.map(999, false, false).kind, Kind.NONE);
        if (fails == 0) System.out.println("SpriteKeysTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}

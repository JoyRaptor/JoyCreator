import com.fadcam.ui.faditor.compositor.SpriteGlPose;

/**
 * A sprite drawn inside the GL preview has to land where the export draws it. The model is top-down (y grows
 * downwards, rotation clockwise); the GL quad is bottom-up, so y and rotation flip, a mirrored sprite has a
 * negative half size, and a corner pin travels with the pose on every route.
 */
public final class SpriteGlPoseTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-6f; }

    public static void main(String[] args) {
        SpriteGlPose p = SpriteGlPose.of(0.25f, 0.2f, 0.4f, 0.3f, 30f, false, false, null);
        check(near(p.cx, 0.25f), "x is kept");
        check(near(p.cy, 0.8f), "a sprite near the top stays near the top in the bottom-up quad");
        check(near(p.rot, -30f), "clockwise stays clockwise");
        check(near(p.halfW, 0.2f) && near(p.halfH, 0.15f), "half sizes");
        check(p.pins == null, "no pin, no pin channel");

        SpriteGlPose h = SpriteGlPose.of(0.5f, 0.5f, 0.4f, 0.3f, 0f, true, false, null);
        check(near(h.halfW, -0.2f) && near(h.halfH, 0.15f), "mirrored left to right");
        SpriteGlPose v = SpriteGlPose.of(0.5f, 0.5f, 0.4f, 0.3f, 0f, false, true, null);
        check(near(v.halfW, 0.2f) && near(v.halfH, -0.15f), "mirrored top to bottom");

        float[] pin = {0.1f, 0f, 0f, 0f, 0f, 0f, 0f, -0.2f};
        SpriteGlPose q = SpriteGlPose.of(0.5f, 0.5f, 0.4f, 0.3f, 0f, false, false, pin);
        check(q.pins != null && q.pins.length == 8 && near(q.pins[0], 0.1f) && near(q.pins[7], -0.2f),
                "the corner pin goes with the pose");
        pin[0] = 9f;
        check(near(q.pins[0], 0.1f), "the pose keeps its own copy of the pin");

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}

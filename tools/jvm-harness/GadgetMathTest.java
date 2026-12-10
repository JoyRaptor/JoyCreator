import com.fadcam.gadgets.FieldMath;
import com.fadcam.gadgets.HeadingMath;
import com.fadcam.gadgets.LevelMath;
import com.fadcam.gadgets.SoundLevel;

/** P090 capture gadgets: compass, level, sound meter and metal finder sums. Plain Java. */
public class GadgetMathTest {
    static int fails = 0, passes = 0;
    static void check(String n, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + n);
        if (ok) passes++; else fails++;
    }
    static boolean near(float a, float b, float tol) { return Math.abs(a - b) <= tol; }

    /** Rotation matrix (device to world, row-major) for a phone turned {@code yaw} degrees clockwise from north. */
    static float[] upright(float yawDeg) {
        // Phone upright, screen facing the person, camera looking at the horizon toward yawDeg.
        double y = Math.toRadians(yawDeg);
        float s = (float) Math.sin(y), c = (float) Math.cos(y);
        // Device x (right) points yaw+90; device y (up) points world up; device z (screen) points back at the person.
        // Columns are the device axes in world (E, N, U).
        float[] xr = {c, -s, 0}, yu = {0, 0, 1}, zb = {-s, -c, 0};
        return new float[] {xr[0], yu[0], zb[0], xr[1], yu[1], zb[1], xr[2], yu[2], zb[2]};
    }

    static float[] flat(float yawDeg) {
        // Lying face up, the top of the phone toward yawDeg.
        double y = Math.toRadians(yawDeg);
        float s = (float) Math.sin(y), c = (float) Math.cos(y);
        float[] xr = {c, -s, 0}, yt = {s, c, 0}, zu = {0, 0, 1};
        return new float[] {xr[0], yt[0], zu[0], xr[1], yt[1], zu[1], xr[2], yt[2], zu[2]};
    }

    public static void main(String[] a) {
        // ── Heading: wrap and the short way round ──
        check("wrap 360 -> 0", near(HeadingMath.wrap360(360f), 0f, 1e-4f));
        check("wrap -1 -> 359", near(HeadingMath.wrap360(-1f), 359f, 1e-4f));
        check("wrap 725 -> 5", near(HeadingMath.wrap360(725f), 5f, 1e-4f));
        check("359 to 1 is +2", near(HeadingMath.shortest(359f, 1f), 2f, 1e-4f));
        check("1 to 359 is -2", near(HeadingMath.shortest(1f, 359f), -2f, 1e-4f));
        check("0 to 180 is 180", near(HeadingMath.shortest(0f, 180f), 180f, 1e-4f));
        // Smoothing across north goes through 0, never back through 180.
        float h = 350f;
        boolean neverSouth = true;
        for (int i = 0; i < 60; i++) {
            h = HeadingMath.smooth(h, 10f, 0.2f);
            if (h > 20f && h < 340f) neverSouth = false;
        }
        check("smooth 350 -> 10 crosses north, not south", neverSouth);
        check("smooth 350 -> 10 arrives", near(h, 10f, 0.05f));
        h = 10f;
        neverSouth = true;
        for (int i = 0; i < 60; i++) {
            h = HeadingMath.smooth(h, 350f, 0.2f);
            if (h > 20f && h < 340f) neverSouth = false;
        }
        check("smooth 10 -> 350 crosses north, not south", neverSouth);
        check("first reading taken as is", near(HeadingMath.smooth(-1f, 123f, 0.1f), 123f, 1e-4f));
        check("smooth stays in [0,360)", HeadingMath.smooth(359.9f, 0.5f, 0.9f) < 360f);
        // ── Heading: the camera's direction from the rotation matrix ──
        for (float yaw : new float[] {0f, 45f, 90f, 180f, 270f, 359f}) {
            check("upright camera heading " + yaw, near(HeadingMath.cameraHeading(upright(yaw)), yaw, 0.01f));
        }
        for (float yaw : new float[] {0f, 90f, 200f}) {
            check("flat phone uses its top: " + yaw, near(HeadingMath.cameraHeading(flat(yaw)), yaw, 0.01f));
        }
        check("cardinal 0 N", "N".equals(HeadingMath.cardinal(0f)));
        check("cardinal 359 N", "N".equals(HeadingMath.cardinal(359f)));
        check("cardinal 22 N", "N".equals(HeadingMath.cardinal(22f)));
        check("cardinal 23 NE", "NE".equals(HeadingMath.cardinal(23f)));
        check("cardinal 90 E", "E".equals(HeadingMath.cardinal(90f)));
        check("cardinal 225 SW", "SW".equals(HeadingMath.cardinal(225f)));

        // ── Level ──
        float g = 9.81f;
        check("upright is level", near(LevelMath.roll(0f, g), 0f, 1e-3f));
        float t = (float) Math.toRadians(5);
        check("5 deg counter-clockwise reads +5", near(LevelMath.roll(g * (float) Math.sin(t), g * (float) Math.cos(t)), 5f, 1e-3f));
        check("5 deg clockwise reads -5", near(LevelMath.roll(-g * (float) Math.sin(t), g * (float) Math.cos(t)), -5f, 1e-3f));
        // Sideways hold (landscape): measured from sideways, so a true landscape reads level.
        check("landscape left is level", near(LevelMath.roll(g, 0f), 0f, 1e-3f));
        check("landscape right is level", near(LevelMath.roll(-g, 0f), 0f, 1e-3f));
        check("upside down is level", near(Math.abs(LevelMath.roll(0f, -g)), 0f, 1e-3f));
        check("landscape + 3 reads 3", near(LevelMath.roll(g * (float) Math.cos(Math.toRadians(3)), -g * (float) Math.sin(Math.toRadians(3))), 3f, 1e-3f));
        check("roll stays within 45", Math.abs(LevelMath.roll(g, g)) <= 45f);
        check("pitch upright 0", near(LevelMath.pitch(0f, g, 0f), 0f, 1e-3f));
        check("pitch flat face up 90", near(LevelMath.pitch(0f, 0f, g), 90f, 1e-3f));
        check("flat detected", LevelMath.flat(0.2f, 0.3f, g));
        check("upright not flat", !LevelMath.flat(0f, g, 1f));
        check("flat slope right edge low reads negative", LevelMath.flatSlopeX(-1f, g) < 0f);
        check("bubble centred when level", near(LevelMath.bubble(0f, 10f), 0f, 1e-6f));
        check("bubble floats right on a counter-clockwise lean", LevelMath.bubble(5f, 10f) > 0f);
        check("bubble half way", near(LevelMath.bubble(5f, 10f), 0.5f, 1e-6f));
        check("bubble clamps", near(LevelMath.bubble(40f, 10f), 1f, 1e-6f) && near(LevelMath.bubble(-40f, 10f), -1f, 1e-6f));
        check("level within 0.6", LevelMath.level(0.5f) && !LevelMath.level(0.8f));

        // ── Sound ──
        check("silence is the floor", near(SoundLevel.rmsDbfs(new byte[2048], 2048), SoundLevel.FLOOR_DBFS, 1e-3f));
        check("empty is the floor", near(SoundLevel.rmsDbfs(new byte[0], 0), SoundLevel.FLOOR_DBFS, 1e-3f));
        byte[] square = pcm(16384, 1024);         // half scale square wave: -6.02 dBFS
        check("half-scale square is -6 dBFS", near(SoundLevel.rmsDbfs(square, square.length), -6.02f, 0.05f));
        byte[] neg = pcm(-16384, 1024);
        check("negative samples count (sign kept)", near(SoundLevel.rmsDbfs(neg, neg.length), -6.02f, 0.05f));
        byte[] full = pcm(32767, 1024);
        check("full scale is 0 dBFS", near(SoundLevel.rmsDbfs(full, full.length), 0f, 0.01f));
        check("odd length ignores the half sample", near(SoundLevel.rmsDbfs(square, 5), -6.02f, 0.05f));
        check("length past the buffer is safe", near(SoundLevel.rmsDbfs(square, 99999), -6.02f, 0.05f));
        check("shown dB = dBFS + 90", near(SoundLevel.shownDb(-30f), 60f, 1e-4f));
        check("shown dB never below 0", near(SoundLevel.shownDb(-200f), 0f, 1e-4f));
        check("bar empty at 30 dB", near(SoundLevel.barFill(30f), 0f, 1e-6f));
        check("bar full at 90 dB", near(SoundLevel.barFill(90f), 1f, 1e-6f));
        check("bar half at 60 dB", near(SoundLevel.barFill(60f), 0.5f, 1e-6f));
        check("bar clamps", near(SoundLevel.barFill(150f), 1f, 1e-6f) && near(SoundLevel.barFill(-5f), 0f, 1e-6f));
        check("meter jumps up", near(SoundLevel.ballistic(40f, 70f, 0.1f), 70f, 1e-4f));
        check("meter falls slowly", near(SoundLevel.ballistic(70f, 40f, 0.5f), 58f, 1e-3f));
        check("meter never falls past the reading", near(SoundLevel.ballistic(70f, 65f, 5f), 65f, 1e-4f));

        // ── Metal finder ──
        check("strength 3-4-0 is 5", near(FieldMath.strength(3f, 4f, 0f), 5f, 1e-5f));
        check("field bar half at 100", near(FieldMath.barFill(100f), 0.5f, 1e-6f));
        float rest = FieldMath.rest(-1f, 45f);
        check("rest learns first reading", near(rest, 45f, 1e-5f));
        float r2 = FieldMath.rest(rest, 150f);
        check("a passing magnet barely moves the rest", r2 < 46f);
        check("metal alert well above rest", FieldMath.alert(120f, 45f) && !FieldMath.alert(60f, 45f));

        System.out.println(passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }

    static byte[] pcm(int value, int samples) {
        byte[] b = new byte[samples * 2];
        for (int i = 0; i < samples; i++) {
            int v = (i % 2 == 0) ? value : -value;
            if (value == 32767 && i % 2 == 1) v = -32767;
            b[2 * i] = (byte) (v & 0xFF);
            b[2 * i + 1] = (byte) ((v >> 8) & 0xFF);
        }
        return b;
    }
}

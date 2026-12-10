package com.fadcam.ui.faditor.player;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STU-5m: the editor's wipe (paused, scrubbed, playing, and the layer the GL chain lays over the picture) shows
 * the new clip where the export's wipe shader does, squeezed into the band as the shader samples it.
 *
 * <p>The emulator parity case (MotionOrderParityTest, two clips, Wipe Left 400 ms on the seam, paused at 1700 ms,
 * the middle of the 1500-1900 overlap in both hosts) showed the export with the old clip on the left half and the
 * new one squeezed into the right half, the editor with the new clip unsqueezed on the LEFT half: 13.9% off. Both
 * hosts open the blend at 1500 and are halfway at 1700; only the side and the squeeze differed.</p>
 *
 * <p>Each wipe shader is read for which side it draws the new clip on ({@code getToColor}); the band
 * {@link WipeReveal} gives the editor's painters must sit on that side, with the band's length = progress.
 * Fails first on the old painter's band (the named side).</p>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-wipereveal.sh}</p>
 */
public class WipeRevealTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    /** Which sampler the shader uses where {@code axis} is small (GL: x grows right, y grows UP). */
    static String lowSide(String name, String axis) throws Exception {
        String body = new String(Files.readAllBytes(
                new File("app/src/main/assets/gl_transitions/" + name + ".glsl").toPath()), "UTF-8");
        Matcher m = Pattern.compile("if \\(uv\\." + axis + " ([<>])[^)]*\\)\\s*\\{([^}]*)\\}\\s*else\\s*\\{([^}]*)\\}")
                .matcher(body);
        if (!m.find()) return "?";
        String low = m.group(1).equals("<") ? m.group(2) : m.group(3);
        return low.contains("getToColor") ? "to" : low.contains("getFromColor") ? "from" : "?";
    }

    public static void main(String[] args) throws Exception {
        // A 320x180 picture box at an offset, as the overlay's fitted rect.
        float l = 10, t = 20, r = 330, b = 200;
        String[][] wipes = {{"left", "WipeLeft", "x"}, {"right", "WipeRight", "x"}, {"up", "WipeUp", "y"}, {"down", "WipeDown", "y"}};
        for (String[] w : wipes) {
            String dir = w[0], shader = w[1], axis = w[2];
            String low = lowSide(shader, axis);
            check(!low.equals("?"), shader + ": the shader's split is readable");
            for (float p : new float[] {0.25f, 0.5f, 0.75f}) {
                float[] band = WipeReveal.band(l, t, r, b, dir, p);
                String at = shader + " at " + p + ": band " + band[0] + "," + band[1] + "," + band[2] + "," + band[3];
                if (axis.equals("x")) {
                    // GL x and screen x both grow to the right.
                    boolean newOnLeft = near(band[0], l);
                    check(newOnLeft == low.equals("to"), at + " is on the side the export draws the new clip ("
                            + (low.equals("to") ? "left" : "right") + ")");
                    check(near(band[2] - band[0], (r - l) * p) && near(band[1], t) && near(band[3], b),
                            at + " is progress wide and full height (the whole new frame squeezed into it)");
                } else {
                    // GL y grows up: the shader's low-y side is the screen's BOTTOM.
                    boolean newAtBottom = near(band[3], b);
                    check(newAtBottom == low.equals("to"), at + " is on the side the export draws the new clip ("
                            + (low.equals("to") ? "bottom" : "top") + ")");
                    check(near(band[3] - band[1], (b - t) * p) && near(band[0], l) && near(band[2], r),
                            at + " is progress tall and full width (the whole new frame squeezed into it)");
                }
            }
        }
        // The emulator case: Wipe Left, halfway (1700 ms in the 1500-1900 overlap), a 320-wide picture.
        float[] half = WipeReveal.band(0, 0, 320, 180, "left", (1700 - 1500) / 400f);
        check(near(half[0], 160) && near(half[2], 320), "Wipe Left halfway: the new clip fills the right half (160-320), as the export");
        // The ends: nothing of the new clip at 0, all of it at 1.
        check(near(WipeReveal.band(0, 0, 320, 180, "left", 0f)[0], 320), "Wipe Left at 0: no band");
        float[] full = WipeReveal.band(0, 0, 320, 180, "down", 1f);
        check(near(full[1], 0) && near(full[3], 180), "Wipe Down at 1: the whole picture");

        System.out.println("WipeRevealTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

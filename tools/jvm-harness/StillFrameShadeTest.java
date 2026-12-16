import com.fadcam.ui.faditor.export.StillFrameShade;

/**
 * STU-8ab: a film frame held as a picture comes back through the export's picture step in its own shade.
 * {@code --old} checks the frame written as it is (before the fix), which must fail.
 */
public final class StillFrameShadeTest {
    static int pass = 0, fail = 0;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) {
        boolean old = args.length > 0 && args[0].equals("--old");
        int[] lut = StillFrameShade.lut();
        int worst = 0, worstAt = 0;
        for (int v = 0; v < 256; v++) {
            int written = old ? v : lut[v];
            int back = StillFrameShade.exportReads(written);
            int d = Math.abs(back - v);
            if (d > worst) { worst = d; worstAt = v; }
        }
        System.out.println("worst round trip: " + worst + " levels at " + worstAt + (old ? " (frame written as it is)" : ""));
        check(worst <= 2, "every film value comes back through the export's picture step within 2 levels (worst " + worst + " at " + worstAt + ")");
        // The two greys of the 12-15 finding and the test film's stripes: within one level.
        for (int v : new int[] {56, 107, 149, 165, 200}) {
            int back = StillFrameShade.exportReads(old ? v : lut[v]);
            System.out.println("  grey " + v + " -> " + back);
            check(Math.abs(back - v) <= 1, "grey " + v + " comes back as " + back);
        }
        // Black stays black, white white, and the table never goes backwards.
        check(lut[0] == 0 && lut[255] == 255, "black and white are kept (" + lut[0] + ", " + lut[255] + ")");
        boolean mono = true;
        for (int v = 1; v < 256; v++) if (lut[v] < lut[v - 1]) mono = false;
        check(mono, "the table rises with the value");
        // apply() keeps alpha and maps each channel.
        int[] px = {0x80A5_6B38};
        StillFrameShade.apply(px);
        check((px[0] >>> 24) == 0x80 && ((px[0] >>> 16) & 255) == lut[0xA5] && ((px[0] >>> 8) & 255) == lut[0x6B]
                && (px[0] & 255) == lut[0x38], "apply keeps alpha and maps red, green and blue");
        System.out.println((fail == 0 ? "ALL GREEN " : "FAILED ") + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}

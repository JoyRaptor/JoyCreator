import cc.joycreator.avatar.intake.PsdDoor;
import cc.joycreator.avatar.intake.PsdReader;

import java.util.ArrayList;
import java.util.List;

/**
 * Clipping layers from a Photoshop file (PARITY "pilot gaps"): a clipped layer shows only where the layer under it has
 * paint, so the door bakes that into the clipped layer's pixels. Run: bash tools/jvm-harness/run-avatar-psd.sh
 */
public class PsdClipTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static PsdReaderTest.Lay half(String name, int top, int left, int w, int h, boolean leftHalfOnly) {
        PsdReaderTest.Lay l = PsdReaderTest.layer(name, top, left, w, h, 200, 10, 10, 255, 0);
        if (leftHalfOnly) for (int y = 0; y < h; y++) for (int x = w / 2; x < w; x++) l.rgba[(y * w + x) * 4 + 3] = 0;
        return l;
    }

    public static void main(String[] a) throws Exception {
        // bottom to top: Skin (left half painted), Blush clipped to Skin, Loose (unclipped, on top)
        List<PsdReaderTest.Lay> order = new ArrayList<>();
        order.add(half("Skin", 0, 0, 4, 4, true));
        PsdReaderTest.Lay blush = half("Blush", 0, 0, 4, 4, false);
        blush.clip = 1;
        order.add(blush);
        order.add(half("Loose", 0, 0, 4, 4, false));
        PsdReader psd = PsdReader.parse(PsdReaderTest.psd(order));
        final List<int[]> alphas = new ArrayList<>();
        PsdDoor.PngEncoder enc = (w, h, rgba) -> {
            int[] al = new int[w * h];
            for (int i = 0; i < al.length; i++) al[i] = rgba[i * 4 + 3] & 255;
            alphas.add(al);
            return "data:image/png;base64,AAAA";
        };
        PsdDoor.Summary sum = new PsdDoor.Summary();
        PsdDoor.build(psd, "T", enc, sum);
        // tree is top first: Loose, Blush, Skin
        int[] loose = alphas.get(0), clipped = alphas.get(1), skin = alphas.get(2);
        ok(sum.clipped == 1, "one clipping layer is counted");
        ok(clipped[0] == 255 && clipped[1] == 255, "the clipped layer stays where the layer under it has paint");
        ok(clipped[2] == 0 && clipped[3] == 0, "the clipped layer is cut away where the layer under it is empty");
        ok(loose[3] == 255, "an unclipped layer is left alone");
        ok(skin[3] == 0 && skin[0] == 255, "the base layer is left alone");

        // a clipped layer with no layer under it (bottom of the file) is left as it was
        List<PsdReaderTest.Lay> alone = new ArrayList<>();
        PsdReaderTest.Lay lone = half("Lone", 0, 0, 4, 4, false);
        lone.clip = 1;
        alone.add(lone);
        alphas.clear();
        PsdDoor.build(PsdReader.parse(PsdReaderTest.psd(alone)), "T", enc, null);
        ok(alphas.get(0)[3] == 255, "a clipped layer with nothing under it keeps its pixels");

        // a base that sits elsewhere: only the overlap survives
        List<PsdReaderTest.Lay> off = new ArrayList<>();
        off.add(half("Base", 0, 0, 2, 4, false));
        PsdReaderTest.Lay c2 = half("Over", 0, 0, 4, 4, false);
        c2.clip = 1;
        off.add(c2);
        alphas.clear();
        PsdDoor.build(PsdReader.parse(PsdReaderTest.psd(off)), "T", enc, null);
        int[] over = alphas.get(0);
        ok(over[1] == 255 && over[2] == 0 && over[3] == 0, "outside the base layer's rectangle a clipped layer is cut away");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}

import com.fadcam.ui.faditor.assetbrowser.PinOrder;

import java.util.Arrays;
import java.util.List;

/** W1-P024: pinned folders and files in Studio's media browser. */
public class AssetPinsTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }

    public static void main(String[] a) {
        List<String> none = Arrays.asList();
        List<String> one = PinOrder.toggled(none, "content://tree/A");
        check("pin adds", one.equals(Arrays.asList("content://tree/A")));
        List<String> two = PinOrder.toggled(one, "content://tree/B");
        check("pins keep the order they were made in", two.equals(Arrays.asList("content://tree/A", "content://tree/B")));
        check("pin again unpins", PinOrder.toggled(two, "content://tree/A").equals(Arrays.asList("content://tree/B")));
        check("the input list is not changed", two.size() == 2);

        check("stored and read back", PinOrder.split(PinOrder.join(two)).equals(two));
        check("nothing stored reads as none", PinOrder.split("").isEmpty());
        check("a doubled line reads once", PinOrder.split("x\nx\ny").equals(Arrays.asList("x", "y")));

        List<String> files = Arrays.asList("a.mp4", "b.png", "c.wav", "d.mp4");
        List<String> sorted = PinOrder.pinnedFirst(files, f -> f.equals("c.wav") || f.equals("b.png"));
        check("pinned first, both groups keep their order", sorted.equals(Arrays.asList("b.png", "c.wav", "a.mp4", "d.mp4")));
        check("nothing pinned: order unchanged", PinOrder.pinnedFirst(files, f -> false).equals(files));

        check("chip name: last folder", PinOrder.shortName("Primary/DCIM/Camera").equals("Camera"));
        check("chip name: trailing slash", PinOrder.shortName("Primary/Movies/").equals("Movies"));
        check("chip name: volume root", PinOrder.shortName("primary:Download").equals("Download"));
        check("chip name: plain", PinOrder.shortName("Joy Creator").equals("Joy Creator"));

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}

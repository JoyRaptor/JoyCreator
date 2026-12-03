import com.fadcam.ui.faditor.sprite.SpritePick;

/** The Bg-key picker must read the pixel you SEE (reordered / nudged cells), not the one under the finger. */
public class SpritePickTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }
    static boolean near(float[] p, float x, float y) { return p != null && Math.abs(p[0] - x) < 0.01f && Math.abs(p[1] - y) < 0.01f; }

    public static void main(String[] a) {
        float[] slot0 = {0, 0, 100, 100}, art5 = {100, 100, 200, 200};
        // Plain sheet: tap is the pixel.
        check("same slot and art: tap = pixel", near(SpritePick.artPoint(30, 40, slot0, slot0, 0, 0, 1, 0, .5f, .5f), 30, 40));
        // Reordered: slot 0 shows the drawing from cell at (100,100): a tap at (30,40) sees art pixel (130,140).
        check("reordered: reads the drawing shown there", near(SpritePick.artPoint(30, 40, slot0, art5, 0, 0, 1, 0, .5f, .5f), 130, 140));
        // Nudged 10 right, 20 down: the art under (30,40) is at (20,20) in the cell.
        check("nudged: reads art offset back", near(SpritePick.artPoint(30, 40, slot0, slot0, 10, 20, 1, 0, .5f, .5f), 20, 20));
        // Scaled 2x about the centre: tap at the centre stays; tap at (75,50) is art (62.5,50).
        check("scaled 2x about pivot", near(SpritePick.artPoint(75, 50, slot0, slot0, 0, 0, 2, 0, .5f, .5f), 62.5f, 50));
        // Rotated 90 deg about centre: tap right of centre (75,50) is art above/below centre.
        float[] r = SpritePick.artPoint(75, 50, slot0, slot0, 0, 0, 1, 90, .5f, .5f);
        check("rotated 90: tap right of centre is art above centre", near(r, 50, 25));
        // Nudged far right: a tap on the left strip has no art under it.
        check("gap left by a nudge has no art", SpritePick.artPoint(5, 50, slot0, slot0, 40, 0, 1, 0, .5f, .5f) == null);
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}

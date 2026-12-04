import com.fadcam.ui.faditor.sprite.KeyPickMap;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

/** FUTURE_PLANS A5: the background-key eyedropper reads what you SEE, after a reorder or nudge. */
public class KeyPickMapTest {
    static int fails;
    static void near(String n, float[] got, float x, float y) {
        if (got == null || Math.abs(got[0] - x) > 0.51f || Math.abs(got[1] - y) > 0.51f) {
            fails++; System.out.println("FAIL " + n + ": " + (got == null ? "null" : got[0] + "," + got[1]) + " != " + x + "," + y);
        }
    }
    static SpriteSheet sheet() { SpriteSheet s = new SpriteSheet("s", "n", "f.png"); s.setGrid(2, 2); return s; }
    public static void main(String[] a) {
        SpriteSheet s = sheet();
        near("untouched", KeyPickMap.sourcePoint(s, 100, 100, 10, 10), 10, 10);
        s.swapCells(0, 3);                                   // slot 0 now shows the drawing from cell 3
        near("swapped slot 0", KeyPickMap.sourcePoint(s, 100, 100, 10, 10), 60, 60);
        near("swapped slot 3", KeyPickMap.sourcePoint(s, 100, 100, 70, 80), 20, 30);
        near("slot 1 unmoved", KeyPickMap.sourcePoint(s, 100, 100, 70, 10), 70, 10);
        s = sheet();
        s.setCellTransform(0, new SpriteSheet.CellXf(10, 0, 1f, 0f));   // art nudged 10 right
        near("nudged", KeyPickMap.sourcePoint(s, 100, 100, 30, 30), 20, 30);
        if (KeyPickMap.sourcePoint(s, 100, 100, 5, 30) != null) { fails++; System.out.println("FAIL nudged-away edge should be null"); }
        s = sheet();
        s.setCellTransform(0, new SpriteSheet.CellXf(0, 0, 2f, 0f));    // doubled about the centre
        near("scaled", KeyPickMap.sourcePoint(s, 100, 100, 25, 25), 25, 25);
        near("scaled off-centre", KeyPickMap.sourcePoint(s, 100, 100, 45, 25), 35, 25);
        if (KeyPickMap.sourcePoint(s, 100, 100, 150, 10) != null) { fails++; System.out.println("FAIL outside"); }
        if (fails == 0) System.out.println("KeyPickMapTest: all passed"); else { System.out.println(fails + " failed"); System.exit(1); }
    }
}

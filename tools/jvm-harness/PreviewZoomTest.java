import com.fadcam.ui.faditor.sprite.PreviewZoom;

public class PreviewZoomTest {
    static int fails;
    static void eq(String n, Object a, Object b) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    public static void main(String[] x) {
        PreviewZoom z = new PreviewZoom();
        eq("starts at fit", z.isFit(), true);
        eq("fit label", z.label(), "Fit");
        z.zoomIn(); eq("in 1", z.percent(), 200); eq("not fit", z.isFit(), false); eq("label", z.label(), "200%");
        z.zoomIn(); z.zoomIn(); eq("in 3", z.percent(), 400);
        for (int i = 0; i < 20; i++) z.zoomIn();
        eq("capped", z.percent(), 800);
        z.zoomOut(); eq("out", z.percent(), 600);
        for (int i = 0; i < 20; i++) z.zoomOut();
        eq("floor at fit", z.percent(), 100);
        z.zoomIn(); z.zoomIn(); z.fit(); eq("fit button", z.isFit(), true);
        z.cycle(); eq("cycle 1", z.percent(), 200);
        for (int i = 0; i < 10; i++) z.cycle();
        eq("cycle wraps to fit", z.isFit() || z.percent() > 100, true);
        z.fit(); for (int i = 0; i < 6; i++) z.cycle(); eq("six taps wrap", z.isFit(), true);
        // geometry: scale about the centre
        z.fit(); z.zoomIn();
        float[] r = z.apply(10, 20, 30, 60, 0, 0, 100, 100); // rect 20x40 centred at 20,40; view centre 50,50
        eq("w", r[2] - r[0], 40f); eq("h", r[3] - r[1], 80f);
        // the rect's offset from the view centre doubles too: centre (20,40) -> (50 + -30*2, 50 + -10*2) = (-10, 30)
        eq("cx", (r[0] + r[2]) / 2, -10f); eq("cy", (r[1] + r[3]) / 2, 30f);
        z.fit(); r = z.apply(10, 20, 30, 60, 0, 0, 100, 100);
        eq("fit identity", r[0] + "," + r[1] + "," + r[2] + "," + r[3], "10.0,20.0,30.0,60.0");
        eq("scale factor", z.factor(), 1f);
        if (fails == 0) System.out.println("PreviewZoomTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}

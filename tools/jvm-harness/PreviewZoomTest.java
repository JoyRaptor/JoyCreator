import com.fadcam.ui.faditor.sprite.PreviewZoom;

/** PreviewZoom: the sprite preview's view-only zoom and its way back to Fit. */
public class PreviewZoomTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] a) {
        PreviewZoom z = new PreviewZoom();
        check("starts at fit", z.isFit() && near(z.zoom(), 1f));
        check("fit label", z.label().equals("Fit"));
        z.zoomIn();
        check("zoom in grows", z.zoom() > 1f && !z.isFit());
        check("label is a percent", z.label().endsWith("%") && z.label().equals(Math.round(z.zoom() * 100) + "%"));
        for (int i = 0; i < 40; i++) z.zoomIn();
        check("capped at max", near(z.zoom(), PreviewZoom.MAX));
        for (int i = 0; i < 40; i++) z.zoomOut();
        check("never below fit", near(z.zoom(), 1f) && z.isFit());
        z.zoomIn(); z.zoomIn(); z.fit();
        check("fit button returns to exactly 100%", z.isFit() && z.zoom() == 1f);
        z.zoomIn();
        float c = 50f;
        check("scale about centre keeps centre", near(z.about(c, c), c));
        check("scale about centre grows distance", near(z.about(c + 10, c), c + 10 * z.zoom()));
        z.fit();
        check("fit leaves points alone", near(z.about(80f, 50f), 80f));
        check("zoom in then out is steady", roundTrip());
        z.zoomIn(); z.setZoom(0.2f);
        check("setZoom clamps low", near(z.zoom(), 1f));
        z.setZoom(99f);
        check("setZoom clamps high", near(z.zoom(), PreviewZoom.MAX));
        System.exit(fails == 0 ? 0 : 1);
    }
    static boolean roundTrip() {
        PreviewZoom z = new PreviewZoom();
        z.zoomIn(); z.zoomOut();
        return z.isFit();
    }
}

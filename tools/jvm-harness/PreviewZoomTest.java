import com.fadcam.ui.faditor.sprite.PreviewZoom;

public class PreviewZoomTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }
    static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f; }

    public static void main(String[] a) {
        PreviewZoom z = new PreviewZoom();
        check(z.isFit() && near(z.zoom(), 1f), "starts at fit");
        check(z.label().equals("100%"), "label at fit: " + z.label());

        z.stepIn(200, 100);
        check(near(z.zoom(), 1.5f) && !z.isFit(), "first step in is 150%");
        check(z.label().equals("150%"), "label 150: " + z.label());
        z.stepIn(200, 100); z.stepIn(200, 100);
        check(near(z.zoom(), 3f), "steps 1.5, 2, 3");
        for (int i = 0; i < 10; i++) z.stepIn(200, 100);
        check(near(z.zoom(), PreviewZoom.MAX), "capped at max");
        for (int i = 0; i < 10; i++) z.stepOut(200, 100);
        check(z.isFit() && near(z.panX(), 0) && near(z.panY(), 0), "steps out end at fit with no pan");

        // pan is clamped so the picture never leaves the box
        z.stepIn(200, 100); z.stepIn(200, 100); // 2x
        z.pan(1000, -1000, 200, 100);
        check(near(z.panX(), 100) && near(z.panY(), -50), "pan clamped at 2x: " + z.panX() + "," + z.panY());
        // zooming out re-clamps
        z.stepOut(200, 100); // 1.5x
        check(near(z.panX(), 50) && near(z.panY(), -25), "re-clamped at 1.5x: " + z.panX() + "," + z.panY());
        // fit button always returns home
        z.fit();
        check(z.isFit() && near(z.panX(), 0), "fit resets");
        z.pan(30, 30, 200, 100);
        check(near(z.panX(), 0), "no pan at fit");

        // pinch around a finger keeps the point under it fixed
        z.zoomAround(2f, 150, 50, 200, 100);
        float[] c = z.toContent(150, 50, 200, 100);
        check(near(c[0], 150) && near(c[1], 50), "focal point stays put: " + c[0] + "," + c[1]);
        z.zoomAround(0.1f, 150, 50, 200, 100);
        check(z.isFit() && near(z.panX(), 0), "pinch below fit snaps to fit");

        // view pixels per source pixel: dragging a zoomed picture moves it less
        z.stepIn(200, 100); z.stepIn(200, 100); // 2x
        check(near(z.dragScale(), 0.5f), "drag scale at 2x");
        // percent label rounds
        z.fit(); z.zoomAround(1.234f, 100, 50, 200, 100);
        check(z.label().equals("123%"), "label rounds: " + z.label());
        System.out.println(fails == 0 ? "PreviewZoomTest: all passed" : "PreviewZoomTest: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}

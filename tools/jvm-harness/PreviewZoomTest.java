import com.fadcam.ui.faditor.sprite.PreviewZoom;

public class PreviewZoomTest {
    static int fails;
    static void eq(String n, Object a, Object b) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    static void near(String n, float a, float b) { if (Math.abs(a - b) > 0.01f) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    public static void main(String[] x) {
        PreviewZoom z = new PreviewZoom();
        near("starts at fit", z.zoom(), 1f); eq("starts fit", z.isFit(), true); eq("label", z.label(), "Fit");
        z.stepIn(); near("step in", z.zoom(), 1.5f); eq("label 150", z.label(), "150%"); eq("not fit", z.isFit(), false);
        z.stepIn(); z.stepIn(); near("3x", z.zoom(), 3f);
        for (int i = 0; i < 20; i++) z.stepIn();
        near("max 8", z.zoom(), 8f);
        z.stepOut(); near("out from 8 is 6", z.zoom(), 6f);
        for (int i = 0; i < 20; i++) z.stepOut();
        near("min is fit", z.zoom(), 1f);
        // pan is clamped so the picture cannot be lost off the edge
        z.setZoom(2f, 200, 100);
        z.panBy(-1000, 1000, 200, 100);
        near("pan x clamp", z.panX(), -100f); near("pan y clamp", z.panY(), 50f);
        // Fit resets zoom and pan together
        z.fit(); near("fit zoom", z.zoom(), 1f); near("fit panx", z.panX(), 0f); near("fit pany", z.panY(), 0f);
        // pinch around a finger keeps the point under the finger still
        z.setZoom(1f, 200, 100);
        z.zoomBy(2f, 150, 50, 200, 100);
        // point under finger before: view (150,50). after: c + (p-c)*z + pan
        float sx = 100 + (150 - 100) * z.zoom() + z.panX();
        float sy = 50 + (50 - 50) * z.zoom() + z.panY();
        near("focus x stays", sx, 150f); near("focus y stays", sy, 50f);
        // zooming back out to fit drops pan
        z.zoomBy(0.1f, 150, 50, 200, 100);
        near("zoom out clamps to fit", z.zoom(), 1f); near("pan zero at fit", z.panX(), 0f);
        // view pixels per source pixel scale used by the nudge drag
        z.setZoom(4f, 200, 100); near("drag scale", z.dragScale(), 0.25f);
        // pan when zoom shrinks re-clamps
        z.panBy(-1000, 0, 200, 100); near("pan -300", z.panX(), -300f);
        z.setZoom(2f, 200, 100); near("reclamp", z.panX(), -100f);
        if (fails == 0) System.out.println("PreviewZoomTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}

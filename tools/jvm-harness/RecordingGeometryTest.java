import com.fadcam.fadrec.RecordingGeometry;

/** Screen-recording size and camera-bubble crop maths (pure Java). */
public class RecordingGeometryTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + n); if (!ok) fails++; }

    public static void main(String[] a) {
        // Auto follows the screen: portrait screen -> portrait video, landscape screen -> swapped.
        int[] p = RecordingGeometry.recordingSize(1080, 2220, "auto");
        check("auto, portrait screen keeps 1080x2220", p[0] == 1080 && p[1] == 2220);
        int[] l = RecordingGeometry.recordingSize(2220, 1080, "auto");
        check("auto, landscape screen is 2220x1080", l[0] == 2220 && l[1] == 1080);
        int[] swapped = RecordingGeometry.recordingSize(1080, 2220, "landscape");
        check("forced landscape on portrait metrics swaps to 2220x1080", swapped[0] == 2220 && swapped[1] == 1080);
        int[] fp = RecordingGeometry.recordingSize(2220, 1080, "portrait");
        check("forced portrait on landscape metrics swaps to 1080x2220", fp[0] == 1080 && fp[1] == 2220);
        check("unknown value behaves like auto", RecordingGeometry.recordingSize(2220, 1080, "?")[0] == 2220);
        check("portrait->landscape swaps dims", p[0] == l[1] && p[1] == l[0]);

        // Bubble: crop, never stretch.
        float[] c43 = RecordingGeometry.coverCrop(640, 480, 300, 300);
        check("4:3 frame in square: same scale both axes", c43[0] == c43[1]);
        check("4:3 frame in square: covers the box", 640 * c43[0] >= 300 - 0.01f && 480 * c43[0] >= 300 - 0.01f);
        check("4:3 crop offset only on width", c43[3] == 0f && c43[2] < 0f);
        float[] c169 = RecordingGeometry.coverCrop(1280, 720, 400, 300);
        float shownRatio = (1280 * c169[0]) / (720 * c169[1]);
        check("16:9 frame keeps its 16:9 ratio when drawn", Math.abs(shownRatio - 16f / 9f) < 1e-4f);
        check("16:9 in 4:3 box covers box", 720 * c169[1] >= 300 - 0.01f && 1280 * c169[0] >= 400 - 0.01f);
        float[] same = RecordingGeometry.coverCrop(400, 300, 400, 300);
        check("matching ratio: no crop", same[2] == 0f && same[3] == 0f && same[0] == 1f);

        // Consent reuse.
        check("first take needs consent", RecordingGeometry.needsConsent(false));
        check("later takes reuse a live projection", !RecordingGeometry.needsConsent(true));

        System.out.println(fails == 0 ? "PASS" : "FAILED " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}

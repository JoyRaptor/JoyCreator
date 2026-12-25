import com.fadcam.dualcam.SecondCameraPlan;
import com.fadcam.media.FocusSpot;
import java.util.ArrayList;
import java.util.List;

/** Front and back at once as two files that Studio offers as layers (FOLD-1, SHELL-53). */
public class DualFilesTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static List<int[]> sizes(int... wh) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < wh.length; i += 2) out.add(new int[]{wh[i], wh[i + 1]});
        return out;
    }

    static boolean near(float[] at, float x, float y) {
        return Math.abs(at[0] - x) < 0.001f && Math.abs(at[1] - y) < 0.001f;
    }

    static boolean is(int[] s, int w, int h) {
        return s != null && s[0] == w && s[1] == h;
    }

    public static void main(String[] args) {
        check(SecondCameraPlan.wanted(true, false, false), "chosen, and both cameras run: two files");
        check(!SecondCameraPlan.wanted(false, false, false), "not chosen: one picture");
        check(!SecondCameraPlan.wanted(true, true, false), "a phone taking turns between cameras cannot");
        check(!SecondCameraPlan.wanted(true, false, true), "no second camera at all");

        check(is(SecondCameraPlan.pickSize(sizes(4032, 3024, 1920, 1080, 1280, 720, 640, 480)), 1280, 720), "720p when there is one");
        check(is(SecondCameraPlan.pickSize(sizes(1920, 1080, 960, 720, 640, 480)), 960, 720), "else the largest under it");
        check(is(SecondCameraPlan.pickSize(sizes(4032, 3024, 1920, 1080)), 1920, 1080), "else the smallest there is");
        check(SecondCameraPlan.pickSize(sizes()) == null, "no sizes: nothing");

        check(SecondCameraPlan.fileName("DualCam_20261204_101500.mp4", false).equals("DualCam_20261204_101500_webcam.mp4"),
                "inside the app, Studio's pair name");
        check(SecondCameraPlan.fileName("Dual camera 2026-12-04 10.15.mp4", true).equals("Dual camera 2026-12-04 10.15 webcam.mp4"),
                "in the Joy Creator folder, the readable pair name");

        List<String> fronts = List.of("1", "3"), backs = List.of("0", "2");
        check("Pair[front=1, back=0, sure=false]".equals("" + SecondCameraPlan.pair(fronts, backs, List.of())), "a phone that says nothing: the first two");
        check("Pair[front=1, back=0, sure=true]".equals("" + SecondCameraPlan.pair(fronts, backs, List.of(List.of("2", "3"), List.of("0", "1")))),
                "its first two, when they run together");
        check("Pair[front=3, back=0, sure=true]".equals("" + SecondCameraPlan.pair(fronts, backs, List.of(List.of("0", "2"), List.of("0", "3")))),
                "else two that do");
        check(SecondCameraPlan.pair(fronts, List.of(), List.of()) == null, "no back camera: none");

        // An upright phone: its back sensor lies on its side, the front one on the other.
        check(near(FocusSpot.of(0f, 0f, 90, 0, false, false), 0, 1), "back camera, tapped at the page's top left");
        check(near(FocusSpot.of(0.5f, 0.2f, 90, 0, false, false), 0.2f, 0.5f), "back camera, tapped high up in the middle");
        check(near(FocusSpot.of(0.3f, 0.2f, 90, 90, false, false), 0.3f, 0.2f), "the phone on its side: as it lies");
        check(near(FocusSpot.of(0.3f, 0.2f, 270, 0, true, false), 0.8f, 0.3f), "front camera");
        check(near(FocusSpot.of(0.7f, 0.2f, 270, 0, true, true), 0.8f, 0.3f), "front camera as in a mirror: the same spot from the other side");
        check(near(FocusSpot.of(2f, -1f, 0, 0, false, false), 1, 0), "never beside the picture");

        System.out.println("DualFilesTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}

import com.fadcam.fadrec.encoding.WebcamSegments;
import com.fadcam.ui.faditor.model.LinkedPairMirror;

/** Dual-stream (screen plus webcam file): split naming and switching, trim and split mirroring (SHELL-54). */
public class DualStreamTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static void range(long[] got, long in, long out, String what) {
        check(got[0] == in && got[1] == out, what + ": " + got[0] + "-" + got[1] + " wanted " + in + "-" + out);
    }

    public static void main(String[] args) {
        // ---- every screen part gets a webcam part with the matching name
        check(WebcamSegments.siblingName("FadRec_1.mp4", false).equals("FadRec_1_webcam.mp4"), "first part");
        check(WebcamSegments.siblingName("FadRec_1_part2.mp4", false).equals("FadRec_1_part2_webcam.mp4"), "second part");
        check(WebcamSegments.siblingName("Screen recording 2026 part 2.mp4", true)
                .equals("Screen recording 2026 part 2 webcam.mp4"), "readable name in the Joy Creator folder");
        check(WebcamSegments.siblingName("noext", false).equals("noext_webcam.mp4"), "a name without an ending");

        // ---- the webcam file changes over on a whole picture (key frame), once, to the newest request
        WebcamSegments.Switch<String> sw = new WebcamSegments.Switch<>();
        check(sw.takeAt(true) == null, "nothing asked: nothing changes");
        sw.ask("part2");
        check(sw.waiting(), "asked");
        check(sw.takeAt(false) == null, "not on a partial picture");
        check("part2".equals(sw.takeAt(true)), "on the next whole picture");
        check(sw.takeAt(true) == null && !sw.waiting(), "only once");
        sw.ask("part3");
        check("part3".equals(sw.ask("part4")), "a request overtaken before it happened is handed back");
        check("part4".equals(sw.takeAt(true)), "the newest request wins");
        sw.ask("part5");
        check("part5".equals(sw.drop()) && !sw.waiting(), "stopping hands back what never happened");

        // ---- trim mirroring: same speed, same cut
        range(LinkedPairMirror.trim(0, 10000, 1000, 9000, 1f, 0, 10000, 1f, 10000), 1000, 9000, "same speed");
        // ---- across a speed mismatch both keep the same length of time on the timeline
        range(LinkedPairMirror.trim(0, 10000, 1000, 10000, 1f, 0, 10000, 2f, 10000), 2000, 10000, "partner twice as fast");
        range(LinkedPairMirror.trim(0, 10000, 0, 8000, 2f, 0, 10000, 1f, 10000), 0, 9000, "master twice as fast");
        // ---- and never leave the partner's own file
        range(LinkedPairMirror.trim(1000, 5000, 0, 9000, 1f, 500, 4000, 1f, 6000), 0, 6000, "clamped to the file");
        long[] crushed = LinkedPairMirror.trim(0, 10000, 9000, 10000, 1f, 0, 3000, 1f, 3000);
        check(crushed[0] >= 0 && crushed[1] > crushed[0] && crushed[1] <= 3000, "a short partner never turns inside out");

        // ---- split mirroring: the same moment on the timeline
        check(LinkedPairMirror.splitPoint(0, 4000, 1f, 0, 10000, 1f) == 4000, "same speed split");
        check(LinkedPairMirror.splitPoint(1000, 4000, 1f, 500, 10000, 1f) == 3500, "offset from each own start");
        check(LinkedPairMirror.splitPoint(0, 4000, 1f, 0, 10000, 2f) == 8000, "partner twice as fast split");
        check(LinkedPairMirror.splitPoint(0, 4000, 1f, 0, 3000, 1f) == 2999, "kept inside a shorter partner");
        check(LinkedPairMirror.splitPoint(5000, 5000, 1f, 100, 3000, 1f) == 101, "never an empty half");

        System.out.println("DualStreamTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}

import com.fadcam.ui.player.PlayerRule;
import com.fadcam.ui.player.PlayerRule.Gesture;

/** REB-REC player rules. Each check names what the owner would see go wrong. */
public final class PlayerRuleTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        int w = 1080, h = 2000; float slop = 16, edge = 150;
        // gestures
        check(PlayerRule.gesture(500, 1000, 5, 5, w, h, slop, edge) == Gesture.NONE, "a wobble under the slop starts nothing");
        check(PlayerRule.gesture(800, 1000, 3, -200, w, h, slop, edge) == Gesture.VOLUME, "up on the right half is volume");
        check(PlayerRule.gesture(200, 1000, 3, -200, w, h, slop, edge) == Gesture.BRIGHTNESS, "up on the left half is brightness");
        check(PlayerRule.gesture(500, 1000, 200, 10, w, h, slop, edge) == Gesture.SEEK, "sideways in the middle seeks");
        check(PlayerRule.gesture(40, 1000, 200, 10, w, h, slop, edge) == Gesture.NONE, "sideways from the left edge is the phone's back, not a seek");
        check(PlayerRule.gesture(1060, 1000, -200, 10, w, h, slop, edge) == Gesture.NONE, "sideways from the right edge is the phone's back");
        check(PlayerRule.gesture(500, 100, 0, 300, w, h, slop, edge) == Gesture.CLOSE, "down from the top strip closes (no top bar)");
        check(PlayerRule.gesture(500, 100, 0, -300, w, h, slop, edge) == Gesture.BRIGHTNESS, "up from the top strip is still brightness");
        check(PlayerRule.gesture(800, 1000, 0, 300, w, h, slop, edge) == Gesture.VOLUME, "down mid-screen is volume, never close");
        check(PlayerRule.gesture(500, 1000, 50, 50, 0, h, slop, edge) == Gesture.NONE, "an unmeasured screen starts nothing");
        // seek maths
        check(PlayerRule.seekDeltaMs(135, 1080) == 1000, "an eighth of the width is one second");
        check(PlayerRule.seekDeltaMs(-270, 1080) == -2000, "sliding left goes back");
        check(PlayerRule.seekDeltaMs(20, 80) == 1000, "a tiny view still needs 20 px a second");
        check(PlayerRule.clamp(-5, 10_000) == 0, "a seek never goes before the start");
        check(PlayerRule.clamp(20_000, 10_000) == 10_000, "a seek never goes past the end");
        check(PlayerRule.clamp(20_000, 0) == 20_000, "an unknown length only keeps above zero");
        // skips
        check(PlayerRule.skip(5_000, true, 10, 60_000) == 15_000, "skip forward 10 s");
        check(PlayerRule.skip(5_000, false, 10, 60_000) == 0, "skip back stops at the start");
        check(PlayerRule.skip(55_000, true, 10, 60_000) == 60_000, "skip forward stops at the end");
        check(PlayerRule.skip(5_000, true, 0, 60_000) == 6_000, "a zero setting still skips a second");
        // volume / brightness
        check(PlayerRule.volume(5, 15, -1000, 2000) == 13, "half the height up adds half the volume (rounded)");
        check(PlayerRule.volume(5, 15, 4000, 2000) == 0, "volume never below silent");
        check(PlayerRule.volume(5, 15, -9000, 2000) == 15, "volume never past full");
        check(Math.abs(PlayerRule.brightness(0.5f, -500, 2000) - 0.75f) < 1e-4, "a quarter height up is a quarter brighter");
        check(PlayerRule.brightness(0.5f, 4000, 2000) == 0f, "brightness never below 0");
        // resume
        check(PlayerRule.resumeAt(1_000, 60_000) == 0, "a resume in the first seconds starts from the top");
        check(PlayerRule.resumeAt(30_000, 60_000) == 30_000, "a video left half way carries on there");
        check(PlayerRule.resumeAt(58_500, 60_000) == 0, "a watched video starts again from the top");
        check(PlayerRule.resumeAt(30_000, -1) == 30_000, "an unknown length trusts the saved place");
        check(PlayerRule.placeToSave(30_000, 60_000) == 30_000, "leaving half way remembers the place");
        check(PlayerRule.placeToSave(58_500, 60_000) == 0, "leaving at the end remembers the top (opens from the start)");
        check(PlayerRule.placeToSave(22_734, 22_725) == 0, "a place past the reported length is the end (emulator run)");
        check(PlayerRule.placeToSave(-4, 60_000) == 0, "a negative place is the top");
        // labels
        check(PlayerRule.clock(65_000).equals("1:05"), "clock m:ss");
        check(PlayerRule.clock(3_725_000).equals("1:02:05"), "clock h:mm:ss from an hour");
        check(PlayerRule.clock(-5).equals("0:00"), "clock never negative");
        check(PlayerRule.frameName("Beach day.mp4", 65_400).equals("Beach day 1m05s.jpg"), "frame named from the video and the moment");
        check(PlayerRule.frameName("a/b:c.mp4", 0).equals("a_b_c 0m00s.jpg"), "frame name drops characters files cannot hold");
        check(PlayerRule.frameName(null, 0).equals("Frame 0m00s.jpg"), "a nameless video's frame is still named");
        check(PlayerRule.fraction(540, 1080) == 0.5f, "middle of the seek bar is half way");
        check(PlayerRule.fraction(-10, 1080) == 0f && PlayerRule.fraction(2000, 1080) == 1f, "seek bar touches stay inside the video");
        System.out.println((failed == 0 ? "PASS " : "FAIL ") + (run - failed) + "/" + run + " player rules");
        if (failed > 0) System.exit(1);
    }
}

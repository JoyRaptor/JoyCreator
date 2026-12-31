import com.fadcam.ui.capture.CaptureRule;
import com.fadcam.ui.capture.CaptureRule.Mode;

/** REB-CAM Capture screen rules. Each check names what the owner would see go wrong. */
public final class CaptureRuleTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        // mode memory and its order
        check(Mode.values().length == 3, "the toggle has exactly three modes");
        check(Mode.at(0) == Mode.CAMERA && Mode.at(1) == Mode.SCREEN && Mode.at(2) == Mode.AUDIO,
                "the toggle reads Camera | Screen | Audio, in that order");
        check(Mode.fromKey(null) == Mode.CAMERA, "a first visit opens the camera");
        check(Mode.fromKey("bogus") == Mode.CAMERA, "an unknown saved mode opens the camera");
        for (Mode m : Mode.values()) check(Mode.fromKey(m.key) == m, "the remembered mode comes back: " + m);
        check(Mode.at(-1) == Mode.CAMERA && Mode.at(3) == Mode.CAMERA, "a position off the toggle is the camera");
        check(!Mode.CAMERA.key.equals(Mode.SCREEN.key) && !Mode.SCREEN.key.equals(Mode.AUDIO.key),
                "every mode saves under its own word");
        check(!CaptureRule.canSwitchMode(true), "a live take keeps its mode");
        check(CaptureRule.canSwitchMode(false), "between takes the mode can change");
        // elapsed
        check(CaptureRule.elapsedMs(false, 10_000, 4_000, 0, 1_000) == 5_000, "recording: now - start - paused");
        check(CaptureRule.elapsedMs(true, 10_000, 4_000, 8_000, 1_000) == 3_000, "paused: the clock stops where the pause began");
        check(CaptureRule.elapsedMs(true, 10_000, 4_000, 0, 0) == 6_000, "paused without a pause mark counts to now");
        check(CaptureRule.elapsedMs(false, 10_000, 0, 0, 0) == 0, "no take yet shows nothing elapsed");
        check(CaptureRule.elapsedMs(false, 1_000, 4_000, 0, 0) == 0, "a clock behind the start never goes negative");
        check(CaptureRule.elapsedMs(false, 10_000, 4_000, 0, -50) == 6_000, "a negative pause total is ignored");
        // time left
        long gb = 1_000_000_000L;
        check(CaptureRule.secondsLeft(gb, 8_000_000) == 1_000, "1 GB at 8 Mbit/s is 1000 s");
        check(CaptureRule.secondsLeft(gb, 0) == -1, "an unknown bitrate is an unknown time");
        check(CaptureRule.bytesLeft(gb, 10_000, 8_000_000, true) == gb - 10_000_000, "a live take uses up space as it goes");
        check(CaptureRule.bytesLeft(gb, 10_000, 8_000_000, false) == gb, "between takes nothing is used up");
        check(CaptureRule.bytesLeft(1_000, 10_000_000, 8_000_000, true) == 0, "space left never goes below zero");
        check(CaptureRule.leftLabel(2 * 86_400 + 19 * 3600 + 58 * 60).equals("2d 19h"), "days and hours");
        check(CaptureRule.leftLabel(3 * 3600 + 12 * 60).equals("3h 12m"), "hours and minutes");
        check(CaptureRule.leftLabel(45 * 60).equals("45m"), "minutes");
        check(CaptureRule.leftLabel(30).equals("<1m"), "under a minute");
        check(CaptureRule.leftLabel(-1).equals("\u2014"), "unknown is a dash");
        // words
        check(CaptureRule.elapsedLabel(0).equals("0m 0s"), "nothing elapsed reads 0m 0s");
        check(CaptureRule.elapsedLabel(83_000).equals("1m 23s"), "elapsed m s");
        check(CaptureRule.elapsedLabel(3_723_000).equals("1h 2m 3s"), "elapsed from an hour");
        check(CaptureRule.clock(83_000).equals("1:23"), "time pill m:ss");
        check(CaptureRule.clock(3_725_000).equals("1:02:05"), "time pill h:mm:ss");
        check(CaptureRule.quality(1920, 1080).equals("FHD") && CaptureRule.quality(1080, 1920).equals("FHD"),
                "FHD either way up");
        check(CaptureRule.quality(3840, 2160).equals("4K") && CaptureRule.quality(1280, 720).equals("HD"), "4K and HD");
        check(CaptureRule.quality(640, 480).equals("480p") && CaptureRule.quality(0, 0).isEmpty(), "small and unknown");
        // hint count
        check(CaptureRule.showHint(0) && CaptureRule.showHint(2), "the hint shows the first three times");
        check(!CaptureRule.showHint(3) && !CaptureRule.showHint(99), "then it stops");
        // a take on screen that the recorder is not making
        check(CaptureRule.askRecorder(true, false, false, 4000), "recording on screen, no recorder: ask");
        check(CaptureRule.askRecorder(true, true, false, 4000), "a take whose recorder died: ask");
        check(!CaptureRule.askRecorder(true, false, false, 1000), "just asked for: give it a moment");
        check(CaptureRule.askRecorder(true, false, true, 9000), "a recorder that never started its clock: ask");
        check(!CaptureRule.askRecorder(true, true, true, 60000), "a healthy take is left alone");
        check(!CaptureRule.askRecorder(false, false, false, 60000), "nothing on screen: nothing to ask");
        // after Stop, while the film is being closed
        check(!CaptureRule.saysSaving(true, 499) && CaptureRule.saysSaving(true, 500), "a film closed within half a second is closed without a word");
        check(!CaptureRule.saysSaving(false, 60_000), "nothing is being saved: nothing is said");
        check(CaptureRule.kept(true, false, 0) == CaptureRule.Kept.WAIT && CaptureRule.kept(true, true, 4_999) == CaptureRule.Kept.WAIT,
                "a photo waits for the film, and is not taken from the old picture");
        check(CaptureRule.kept(true, true, 5_000) == CaptureRule.Kept.FILM_TOO_LONG, "after 5 s it is given up, with a word");
        check(CaptureRule.kept(false, false, 3_000) == CaptureRule.Kept.WAIT, "the film is closed, the camera not there yet: no black photo");
        check(CaptureRule.kept(false, true, 3_000) == CaptureRule.Kept.TAKE, "film closed, picture there: the photo");
        check(CaptureRule.kept(false, false, 10_000) == CaptureRule.Kept.NO_PICTURE && CaptureRule.kept(false, true, 10_000) == CaptureRule.Kept.NO_PICTURE,
                "a photo never goes off long after the press");

        // waiting for motion or sound
        check(CaptureRule.waiting(true, true, true), "a triggered take held paused is waiting");
        check(!CaptureRule.waiting(false, true, true), "an Always take paused by hand is not waiting");
        check(!CaptureRule.waiting(true, true, false), "a triggered take that is recording is not waiting");
        check(!CaptureRule.waiting(true, false, true), "no take, no waiting");
        // pinch and slide
        check(CaptureRule.zoom(2f, 1.5f, 1f, 8f) == 3f, "a spread zooms in");
        check(CaptureRule.zoom(2f, 10f, 1f, 8f) == 8f && CaptureRule.zoom(2f, 0.1f, 1f, 8f) == 1f, "zoom stays in the lens");
        check(CaptureRule.exposure(0, -500, 1000, -12, 12) == 12, "half the height up is half the range brighter");
        check(CaptureRule.exposure(0, 250, 1000, -12, 12) == -6, "down is darker");
        check(CaptureRule.exposure(10, -5000, 1000, -12, 12) == 12, "brightness stays in the range");
        check(CaptureRule.exposure(3, -500, 0, -12, 12) == 3, "an unmeasured picture changes nothing");

        System.out.println((run - failed) + "/" + run + " capture rule checks passed");
        if (failed > 0) System.exit(1);
    }
}

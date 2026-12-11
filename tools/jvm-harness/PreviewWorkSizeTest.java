import com.fadcam.ui.faditor.compositor.PreviewWorkSizeProbe;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * STU-6a round 3: while PLAYING, the live effect chain works at the size the frame is shown at
 * on screen, not the source's. Note 9 queue 35: a 1920x1080 clip shown 1080x608 in the editor
 * ran Caustics / Stained Glass at ~21 ms of GPU per frame (budget 16.7 ms) with 47% janky frames;
 * the source has 3.2x the pixels the view can show. A PAUSED frame, a test readback and the
 * export stay at the source's size (owner rule: the frame you stop on is the exact one), and a
 * playing motion blur frame keeps its own 1280 gate (STU-7j).
 */
public class PreviewWorkSizeTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    static void size(int[] got, int w, int h, String what) {
        check(got[0] == w && got[1] == h, what + " -> " + Arrays.toString(got) + " (want [" + w + ", " + h + "])");
    }

    public static void main(String[] args) throws Exception {
        // The Note 9 test: a 1080p clip in the editor's preview area (1080 wide, ~1300 tall).
        size(PreviewWorkSizeProbe.choose(1920, 1080, 1080, 1300, true, false, false), 1080, 608,
                "playing 1920x1080 in a 1080x1300 view works at the shown size");
        size(PreviewWorkSizeProbe.choose(1920, 1080, 1080, 1300, false, false, false), 1920, 1080,
                "paused frame stays at the source size");
        size(PreviewWorkSizeProbe.choose(1920, 1080, 1080, 1300, true, false, true), 1920, 1080,
                "a readback / degraded frame stays at the source size while playing");
        size(PreviewWorkSizeProbe.choose(1920, 1080, 1080, 1300, true, true, false), 1280, 720,
                "a playing motion blur frame keeps the STU-7j 1280 gate");
        size(PreviewWorkSizeProbe.choose(1920, 1080, 1080, 1300, true, true, true), 1920, 1080,
                "a readback of a playing motion blur frame stays at the source size");
        size(PreviewWorkSizeProbe.choose(1080, 1920, 1080, 1300, true, false, false), 731, 1300,
                "playing upright 1080x1920 fits the view's height");
        size(PreviewWorkSizeProbe.choose(1280, 720, 1440, 2000, true, false, false), 1280, 720,
                "capped: a view larger than the source never upscales the work");
        size(PreviewWorkSizeProbe.choose(1920, 1080, 0, 0, true, false, false), 1920, 1080,
                "no surface size yet: the source size");
        size(PreviewWorkSizeProbe.choose(3840, 2160, 1080, 1300, true, false, false), 1080, 608,
                "a 4K source plays at the shown size too");

        // Wiring: the view chooses with the PLAYBACK flag, the pause edge redraws at full size, and
        // the editor's play/pause listener drives the flag.
        String v = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/FxPreviewTextureView.java")),
                StandardCharsets.UTF_8);
        check(v.contains("PreviewWorkSize.choose(vw, vh, surfaceW, surfaceH, previewPlaying,"),
                "drawFrame sizes the chain with the playback flag");
        // Footage motion blur keeps its trail rings at the source's size: a playing trail drawn at
        // the shown size would leave a different-size resting trail on pause (MotionFootageTrail).
        int choose = v.indexOf("PreviewWorkSize.choose(vw, vh, surfaceW, surfaceH, previewPlaying,");
        int chooseEnd = choose < 0 ? -1 : v.indexOf(");", choose);
        check(choose >= 0 && chooseEnd > choose
                        && v.substring(choose, chooseEnd).contains("fastFootage != null"),
                "footage motion blur frames stay at the source size while playing");
        int setter = v.indexOf("void setPreviewPlaying(boolean playing)");
        check(setter >= 0 && v.indexOf("requestFrame()", setter) > setter
                        && v.indexOf("requestFrame()", setter) - setter < 600,
                "the pause edge requests a full-size redraw");
        String c = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java")),
                StandardCharsets.UTF_8);
        check(c.contains("view.setPreviewPlaying("), "the controller passes play/pause to the view");
        String a = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")),
                StandardCharsets.UTF_8);
        check(a.contains("fxLivePreview.setPlaying(isPlaying)"),
                "the editor's onIsPlayingChanged tells the live preview");

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}

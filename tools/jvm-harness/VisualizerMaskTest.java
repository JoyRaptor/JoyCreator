import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.MaskAnimator;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.file.Files;

/** STU-maskwhere: a mask on a visualizer is saved and read, its keys and its ride go with it, and an older app is kept out. See run-vizmask.sh. */
public class VisualizerMaskTest extends WorkLossStorageTest {

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("vizmask").toFile();
        saving();
        moving();
        riding();
        stamping();
        forOlderApp(new File(args[0]));
        System.out.println("VisualizerMaskTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    static WaveformOverlayInstance viz(FaditorProject p) {
        WaveformOverlayInstance w = new WaveformOverlayInstance("viz", "spectrum_mirror");
        w.setTimeRange(1000, 4000);
        p.getTimeline().addWaveformOverlay(w);
        return w;
    }

    static CompositingSpec mask(boolean keyed) {
        CompositingSpec s = new CompositingSpec();
        CompositingSpec.MaskShape m = s.addShape();
        m.cx = 0.4f; m.cy = 0.6f; m.w = 0.3f; m.h = 0.2f;
        s.invertMasks = true;
        if (keyed) {
            s.maskKeys = new KeyframeSet();
            s.maskKeys.getOrCreate(MaskAnimator.CX).put(1000, 0.2f, Easing.LINEAR);
            s.maskKeys.getOrCreate(MaskAnimator.CX).put(3000, 0.8f, Easing.LINEAR);
        }
        return s;
    }

    static JsonObject saved(FaditorProject p) { return JsonParser.parseString(storage().toJson(p)).getAsJsonObject(); }

    static JsonObject savedViz(FaditorProject p) { return saved(p).getAsJsonObject("timeline").getAsJsonArray("waveformOverlays").get(0).getAsJsonObject(); }

    static WaveformOverlayInstance back(FaditorProject p) { return storage().fromJson(storage().toJson(p)).getTimeline().getWaveformOverlays().get(0); }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.0005f; }

    static void saving() {
        FaditorProject p = video("Mask");
        WaveformOverlayInstance w = viz(p);
        check(!savedViz(p).has("compositing"), "saving: without a mask nothing new is written");
        w.setCompositing(new CompositingSpec());
        check(!savedViz(p).has("compositing"), "saving: nor for an empty one");
        w.setCompositing(mask(true));
        CompositingSpec b = back(p).getCompositing();
        check(b != null && b.toJson().equals(w.getCompositing().toJson()), "saving: the mask, its keys and which side it shows come back");
        JsonObject j = saved(p);
        j.getAsJsonObject("timeline").getAsJsonArray("waveformOverlays").get(0).getAsJsonObject().addProperty("compositing", 7);
        check(storage().fromJson(j.toString()).getTimeline().getWaveformOverlays().size() == 1, "saving: a damaged mask costs the mask, never the visualizer");
    }

    static float cx(WaveformOverlayInstance w, long t) { return w.compositingAt(t, 1600, 900).masks.get(0).cx; }

    static void moving() {
        WaveformOverlayInstance w = viz(video("Keys"));
        check(w.compositingAt(2000, 1600, 900) == null, "keys: without a mask there is none at any moment");
        w.setCompositing(mask(true));
        check(near(cx(w, 2000), 0.5f), "keys: half way between two keys it is half way: " + cx(w, 2000));
        w.moveTimeRange(3000, 6000);
        check(near(cx(w, 4000), 0.5f) && near(cx(w, 3000), 0.2f), "keys: the visualizer moved 2 s later, its mask's keys came along: " + cx(w, 4000));
        w.setTimeRange(3500, 6000);
        check(near(cx(w, 4000), 0.5f), "keys: trimmed at its start, they keep their place in the film: " + cx(w, 4000));
    }

    static void riding() {
        WaveformOverlayInstance w = viz(video("Ride"));
        w.setCenter(0.5f, 0.5f);
        w.setCompositing(mask(false));
        w.getKeyframes().getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        w.getKeyframes().getOrCreate(KeyframeSet.X).put(2000, 0.7f, Easing.LINEAR);
        check(w.maskLinkPose() == null && near(cx(w, 3000), 0.4f), "ride: a mask that is not tied stays where it is");
        CompositingSpec.MaskShape m = w.getCompositing().masks.get(0);
        m.linkedToObject = true;
        m.linkBaseX = 0.5f; m.linkBaseY = 0.5f; m.linkBaseScale = w.getSizeFraction(); m.linkBaseRotDeg = 0f;
        check(near(cx(w, 1000), 0.4f), "ride: tied, at the visualizer's start it stands where it was set: " + cx(w, 1000));
        check(near(cx(w, 3000), 0.6f), "ride: 2 s on it has gone the visualizer's two tenths: " + cx(w, 3000));
    }

    static int stamp(FaditorProject p) { return saved(p).get("schemaVersion").getAsInt(); }

    static void stamping() {
        FaditorProject p = video("Stamp");
        WaveformOverlayInstance w = viz(p);
        int plain = stamp(p);
        check(plain < FaditorProject.MASKED_LAYER_SCHEMA_VERSION, "stamp: a visualizer without a mask keeps the one it had: " + plain);
        w.setCompositing(mask(false));
        check(stamp(p) == FaditorProject.MASKED_LAYER_SCHEMA_VERSION, "stamp: one with a mask gets the new one: " + stamp(p));
        check(!storage().fromJson(storage().toJson(p)).isLoadedFromNewerVersion(), "stamp: this app opens it to work on");
        w.getCompositing().removeShape(0);
        check(stamp(p) == plain && !savedViz(p).has("compositing"), "stamp: its last shape taken off, it is open to older apps at the next save");
        w.setCompositing(null);
        check(stamp(p) == plain, "stamp: with the mask gone it is open to older apps again");
    }

    /** A saved project with a masked visualizer, for VisualizerMaskOlderAppTest. */
    static void forOlderApp(File to) throws Exception {
        root = to;
        FaditorProject p = video("For an older app");
        viz(p).setCompositing(mask(false));
        check(storage().save(p), "a project for the older app is saved");
        Files.write(new File(to, "id").toPath(), p.getId().getBytes("UTF-8"));
    }
}

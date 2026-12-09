import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * STU-7 step 2, S1: preview and export ask ONE rule whether a piece of a timeline can be drawn in
 * true layer order ({@link LaneRoute}). Before it, the two hosts disagreed: export took several
 * PiPs, preview one; preview took any title, export only a plain raster; the sprite atlas checks
 * and the "transition anywhere" check lived on one side only. Each fixture below is a case where
 * they disagreed; the shared rule gives both the same, stricter, answer.
 *
 * <p>Negative control {@code --export-takes-stacked-pips}: an export rule that still accepts a
 * second PiP must fail the two-PiP fixture.
 */
public final class LaneRouteTest {
    private static String mutant = "";
    private static int assertions;

    public static void main(String[] args) {
        mutant = args.length == 0 ? "" : args[0];
        plainProjectIsOrderedInBoth();
        spedSpineClipIsOrderedInBoth();
        agree("a sped PiP", spedPip(), 1);
        agree("two PiPs", twoPips(), 1);
        agree("a non-plain title", outlinedTitle(), 1);
        agree("a sequence atlas", sequenceAtlas(), 1);
        agree("a transition elsewhere", transitionElsewhere(), 2);
        agree("a video on an image lane", videoOnImageLane(), 1);
        previewGateIsTheSharedPlanRule();
        exportAsksTheSharedRule();
        System.out.println("LaneRouteTest: " + assertions + " assertions");
    }

    /** Positive control: the base project draws in true order in both hosts. */
    static void plainProjectIsOrderedInBoth() {
        Fixture f = base();
        check(preview(f, 1) == null, "plain project: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "plain project: export ordered, got " + export(f, 1));
    }

    /** 12-08: a spine clip at 2x draws in true order in both hosts (emulator proof: MotionOrderParityTest). */
    static void spedSpineClipIsOrderedInBoth() {
        Fixture f = base();
        f.timeline.getClips().get(1).setSpeedMultiplier(2f);
        check(preview(f, 1) == null, "sped spine clip: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "sped spine clip: export ordered, got " + export(f, 1));
    }

    static Fixture spedPip() {
        Fixture f = base();
        f.timeline.getOverlayClips().get(0).setSpeedMultiplier(2f);
        return f;
    }

    static void agree(String what, Fixture f, int clipIndex) {
        String preview = preview(f, clipIndex);
        String export = export(f, clipIndex);
        check(export != null, what + ": export refuses true order");
        check(Objects.equals(preview, export), what + ": preview reason == export reason, preview="
                + preview + " export=" + export);
    }

    static void previewGateIsTheSharedPlanRule() {
        for (Fixture f : List.of(base(), twoPips(), outlinedTitle(), sequenceAtlas())) {
            LanePlan plan = LanePlan.of(f.timeline);
            check(plan.supportsOrderedPreview(true, f.sheets)
                            == (LaneRoute.planFallback(plan, true, f.sheets) == null),
                    "LanePlan's preview gate is LaneRoute's plan rule");
        }
    }

    /**
     * S2: ExportManager's ordered-export decision is LaneRoute's, not a list of its own. ExportManager
     * cannot run off device, so this pins its source: the ordered block asks LaneRoute.fallback and
     * keeps none of the checks it used to make itself.
     */
    static void exportAsksTheSharedRule() {
        String src = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        int end = src.indexOf("\"LANE_FALLBACK \"");
        check(end > 0 && src.indexOf("\"LANE_FALLBACK \"", end + 1) < 0, "ExportManager logs one LANE_FALLBACK");
        int at = src.lastIndexOf("var timeline = project.getTimeline();", end);
        check(at > 0 && end - at < 4000, "found ExportManager's ordered-route block");
        String block = src.substring(at, end);
        check(block.contains("LaneRoute.fallback(") && block.contains("LaneRoute.Piece.export("),
                "ExportManager's ordered decision asks LaneRoute.fallback with its export piece");
        check(!block.contains("projectExportFallback") && !block.contains("getWaveformOverlays")
                        && !block.contains("getSpeedMultiplier"),
                "ExportManager keeps no ordered-route rule of its own");
    }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError("cannot read " + path);
        }
    }

    // ---- fixtures -------------------------------------------------------------------------

    static final class Fixture {
        final Timeline timeline = new Timeline();
        final List<SpriteSheet> sheets = new ArrayList<>();
    }

    /** Three spine clips, one plain PiP, an effect layer, a rigid sprite and a plain title. */
    static Fixture base() {
        Fixture f = new Fixture();
        Timeline t = f.timeline;
        for (int i = 0; i < 3; i++) t.addClip(new Clip(null, 5000));
        Clip pip = new Clip(null, 5000);
        pip.setLayerId("video");
        t.addOverlayClip(pip);
        AdjustmentLayer a = new AdjustmentLayer();
        a.setLayerId("adjustment");
        t.addAdjustmentLayer(a);
        f.sheets.add(new SpriteSheet("sheet1", "Sheet", "content://test/sheet.png"));
        SpriteOverlayItem s = new SpriteOverlayItem("s1", "sheet1");
        s.setLayerId("sprite");
        t.addSpriteOverlay(s);
        TextOverlayItem title = new TextOverlayItem("t1", "hello", 0xFFFFFFFF, 0.5f, 0.5f, 0.2f, 0f);
        title.setLayerId("text");
        t.addTextOverlay(title);
        return f;
    }

    static Fixture twoPips() {
        Fixture f = base();
        Clip second = new Clip(null, 5000);
        second.setLayerId("video-upper");
        f.timeline.addOverlayClip(second);
        return f;
    }

    static Fixture outlinedTitle() {
        Fixture f = base();
        f.timeline.getTextOverlays().get(0).setStrokeWidthPx(3f);
        return f;
    }

    static Fixture sequenceAtlas() {
        Fixture f = base();
        f.sheets.get(0).setSequenceFrames(List.of("content://test/a.png", "content://test/b.png"));
        return f;
    }

    /** A cross-fade on the seam between clips 0 and 1; the piece drawn is clip 2's. */
    static Fixture transitionElsewhere() {
        Fixture f = base();
        f.timeline.addTransition(new Transition(Transition.Type.values()[0], 500, 0));
        return f;
    }

    /** A video clip moved onto a picture (IMAGE) lane. */
    static Fixture videoOnImageLane() {
        Fixture f = base();
        f.timeline.getExtraLayerTracks().add(new LayerTrackDef("pics", TrackKind.IMAGE, "Pictures"));
        f.timeline.getOverlayClips().get(0).setLayerId("pics");
        return f;
    }

    // ---- the two hosts --------------------------------------------------------------------

    static String preview(Fixture f, int clipIndex) {
        LanePlan plan = LanePlan.of(f.timeline);
        return LaneRoute.fallback(f.timeline, plan,
                LaneRoute.Piece.preview(f.timeline.getClips().get(clipIndex)), true, f.sheets);
    }

    static String export(Fixture f, int clipIndex) {
        LanePlan plan = LanePlan.of(f.timeline);
        String reason = LaneRoute.fallback(f.timeline, plan,
                LaneRoute.Piece.export(f.timeline.getClips().get(clipIndex), false, false, false), true, f.sheets);
        if (mutant.equals("--export-takes-stacked-pips") && reason != null && reason.contains("stacked")) {
            return null;
        }
        return reason;
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

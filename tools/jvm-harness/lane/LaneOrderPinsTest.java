import com.fadcam.ui.faditor.avatar.AvatarParamTrack;
import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * STU-7 step 2, S3: pins two behaviours True layer order relies on before it ships.
 * <ol>
 *   <li><b>Recorded characters are drawn on the legacy surfaces, in either order.</b> LaneRoute
 *       refuses a character with a recorded take in true order, with one reason for both hosts, so
 *       its frames are drawn the old way anyway. S9 (true order the default): its blur route
 *       (ExportManager.recordedAvatarExportEnabled, FxLivePreviewController's shutterSprites) must
 *       not ask for a legacy-order project, or a new project's character loses its blur. Fail
 *       first: both gates carried that guard.</li>
 *   <li><b>The effect-layer lane's order survives save and load.</b> C4b found the load-time orphan
 *       scan dropping the built-in {@code adjustment} lane's flags, so an effect layer moved above a
 *       picture silently fell back under it.</li>
 * </ol>
 * Fail first: each was shown failing against a copy of the source with the guard removed.
 */
public final class LaneOrderPinsTest {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        avatarBlurRouteWorksInEitherOrder();
        laneRouteRefusesACharacterInBothHosts();
        adjustmentLaneOrderSurvivesSaveAndLoad();
        visualizerOrderSurvivesSaveAndLoad();
        System.out.println("LaneOrderPinsTest: " + assertions + " assertions");
    }

    static void avatarBlurRouteWorksInEitherOrder() {
        String export = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        String gate = body(export, "private boolean recordedAvatarExportEnabled(");
        check(gate.contains("RecordedAvatarMotion.ordinaryAvatarRun(") && !gate.contains("TrueLayerOrder"),
                "export: the recorded-avatar blur route works in true order too");
        String preview = LaneRouteTest.read(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java");
        int run = preview.indexOf("RecordedAvatarMotion.ordinaryAvatarRun(timeline)");
        int start = preview.lastIndexOf("boolean shutterSprites", run);
        check(run > 0 && start > 0 && !preview.substring(start, run).contains("trueLayerOrder()"),
                "preview: the recorded-avatar blur route works in true order too");
        // Why that is safe: whatever the blur route accepts, the true-order route refuses.
        SpriteOverlayItem character = new SpriteOverlayItem("c2", "sheet1");
        character.setAvatarRigId("rig1");
        AvatarParamTrack take = new AvatarParamTrack();
        take.add(0, Map.of("mouth", 0.5f));
        take.add(500, Map.of("mouth", 0.1f));
        character.setAvatarTrack(take);
        check(character.hasAvatarPerformance() && !LanePlan.supportsOrderedSprite(character),
                "a character with a recorded take is never drawn by the true-order route");
        String recorded = LaneRouteTest.read(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/RecordedAvatarMotion.java");
        check(body(recorded, "public static boolean supports(SpriteOverlayItem item)").contains("item.hasAvatarPerformance()"),
                "the recorded-avatar blur route takes only characters with a recorded take");
    }

    static void laneRouteRefusesACharacterInBothHosts() {
        Timeline t = new Timeline();
        Clip spine = new Clip(null, 5000);
        t.addClip(spine);
        SpriteOverlayItem character = new SpriteOverlayItem("c1", "sheet1");
        character.setLayerId("sprite");
        character.setAvatarRigId("rig1");
        AvatarParamTrack take = new AvatarParamTrack();
        take.add(0, Map.of("mouth", 0.5f));
        character.setAvatarTrack(take);
        t.addSpriteOverlay(character);
        List<SpriteSheet> sheets = List.of(new SpriteSheet("sheet1", "Sheet", "content://test/sheet.png"));
        LanePlan plan = LanePlan.of(t);
        String preview = LaneRoute.fallback(t, plan, LaneRoute.Piece.preview(spine, false), true, sheets);
        String export = LaneRoute.fallback(t, plan, LaneRoute.Piece.export(spine, false, false, false), true, sheets);
        check(export != null && export.startsWith("sprite "), "a recorded character keeps the legacy route, got " + export);
        check(Objects.equals(preview, export), "preview and export refuse it for the same reason");
    }

    static void adjustmentLaneOrderSurvivesSaveAndLoad() {
        File root = new File(System.getProperty("java.io.tmpdir"), "lane-order-pins");
        root.mkdirs();
        ProjectStorage storage = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });
        FaditorProject p = new FaditorProject("Adjustment order");
        p.setTrueLayerOrder(true);
        Timeline t = p.getTimeline();
        t.addClip(new Clip(android.net.Uri.parse("file:///test/spine.mp4"), 5000));
        TextOverlayItem picture = TextOverlayItem.createImage("content://test/picture.png", 0.5f, 0.5f, 0.5f);
        picture.setLayerId("text");
        t.addTextOverlay(picture);
        AdjustmentLayer grade = new AdjustmentLayer();
        grade.setLayerId("adjustment");   // the built-in lane, no LayerTrackDef
        t.addAdjustmentLayer(grade);
        t.getOrCreateTrackFlags("text").zIndex = 4;
        t.getOrCreateTrackFlags("adjustment").zIndex = 8;
        List<String> before = kinds(LanePlan.of(t));
        check(before.equals(List.of("IMAGE", "ADJUSTMENT")), "fixture: the effect layer is above the picture, got " + before);

        FaditorProject q = storage.fromJson(storage.toJson(p));
        check(q != null && q.isTrueLayerOrder(), "True layer order survives save and load");
        var flags = q.getTimeline().getTrackFlags("adjustment");
        check(flags != null && flags.zIndex == 8, "the adjustment lane's z survives save and load");
        check(kinds(LanePlan.of(q.getTimeline())).equals(before), "the reloaded plan draws in the same order");
    }

    /**
     * 12-13: a visualizer row moved above a picture stays above it after save and load. Before,
     * a visualizer row's flags were never written and the load-time orphan scan dropped them.
     */
    static void visualizerOrderSurvivesSaveAndLoad() {
        File root = new File(System.getProperty("java.io.tmpdir"), "lane-order-pins-viz");
        root.mkdirs();
        ProjectStorage storage = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });
        FaditorProject p = new FaditorProject("Visualizer order");
        p.setTrueLayerOrder(true);
        Timeline t = p.getTimeline();
        t.addClip(new Clip(android.net.Uri.parse("file:///test/spine.mp4"), 5000));
        TextOverlayItem picture = TextOverlayItem.createImage("content://test/picture.png", 0.5f, 0.5f, 0.5f);
        picture.setLayerId("text");
        t.addTextOverlay(picture);
        t.addWaveformOverlay(new com.fadcam.ui.faditor.model.WaveformOverlayInstance("w1", "bars"));
        check(kinds(LanePlan.of(t)).equals(List.of("VISUALIZER", "IMAGE")), "fixture: a new visualizer starts under the picture");
        t.getOrCreateTrackFlags("text").zIndex = 0;
        t.getOrCreateTrackFlags("viz:w1").zIndex = 1;   // Move up on the visualizer row
        t.pruneDefaultTrackFlags();
        List<String> before = kinds(LanePlan.of(t));
        check(before.equals(List.of("IMAGE", "VISUALIZER")), "the moved visualizer is above the picture, got " + before);

        FaditorProject q = storage.fromJson(storage.toJson(p));
        check(q != null, "the project reloads");
        var flags = q.getTimeline().getTrackFlags("viz:w1");
        check(flags != null && flags.zIndex == 1, "the visualizer row's z survives save and load");
        check(kinds(LanePlan.of(q.getTimeline())).equals(before), "the reloaded plan draws the visualizer above the picture");
    }

    static List<String> kinds(LanePlan plan) {
        List<String> out = new ArrayList<>();
        for (LanePlan.Entry e : plan.entries()) out.add(e.kind.name());
        return out;
    }

    /** The braces-balanced body that follows {@code signature}. */
    static String body(String src, String signature) {
        int at = src.indexOf(signature);
        check(at >= 0, "found " + signature);
        int open = src.indexOf('{', at), depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        throw new AssertionError("unbalanced " + signature);
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

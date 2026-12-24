import com.fadcam.ui.faditor.compositor.lane.LaneExportSwitch;
import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;

/**
 * STU-7 step 2, S4: True layer order ships in release builds, with no launch key (owner 11-28).
 * Compiled against a RELEASE {@code BuildConfig} stub ({@code lane/stubs-release}, DEBUG false).
 * <ul>
 *   <li>The Canvas control and the project's order are live in release.</li>
 *   <li>A True layer order project gets the ordered export; forcing the route and frame readback
 *       stay debug-only.</li>
 *   <li>S9: new projects start in true layer order, and every path that makes one goes through
 *       {@code StudioLayerOrder.newProject} (the lobby's New project and the demo used to skip it).</li>
 *   <li>An old project loads and saves byte-identical, still legacy.</li>
 * </ul>
 */
public final class LaneShipTest {
    private static int assertions;

    public static void main(String[] args) {
        check(!com.fadcam.BuildConfig.DEBUG, "compiled against the release flag stub");
        android.content.Context context = new android.content.Context();
        check(StudioLayerOrder.enabled(context), "True layer order is reachable in release");
        check(StudioLayerOrder.newProject(context, "New").isTrueLayerOrder(),
                "S9: new projects start in true layer order");
        everyNewProjectGoesThroughNewProject();
        releaseExportHonoursProjectOrder();
        exportManagerUsesTheSwitch();
        debugInstrumentsStayDebug();
        oldProjectLoadsByteIdentical();
        System.out.println("LaneShipTest: " + assertions + " assertions");
    }

    /**
     * S9: a project is made only by StudioLayerOrder.newProject, or loaded by ProjectStorage (which
     * keeps a saved project's own order). Fail first: NewProjectFlow and DemoProject called
     * {@code new FaditorProject(name)} and so stayed legacy.
     */
    static void everyNewProjectGoesThroughNewProject() {
        java.util.List<String> offenders = new java.util.ArrayList<>();
        try (var files = java.nio.file.Files.walk(java.nio.file.Paths.get("app/src/main/java"))) {
            files.filter(f -> f.toString().endsWith(".java") || f.toString().endsWith(".kt")).forEach(f -> {
                String name = f.toString().replace('\\', '/');
                if (name.endsWith("/lane/StudioLayerOrder.java") || name.endsWith("/project/ProjectStorage.java")
                        || name.endsWith("/model/FaditorProject.java")) return;
                String src = LaneRouteTest.read(f.toString());
                // Made for one export and never kept, so it must not count as the person's first project; it still
                // has to ask for true order itself.
                if (name.endsWith("/vislab/room/ShareVideo.java") && src.contains("p.setTrueLayerOrder(true)")) return;
                if (src.contains("new FaditorProject(") || src.contains("= FaditorProject(")) offenders.add(name);
            });
        } catch (java.io.IOException e) {
            throw new AssertionError("cannot walk app/src/main/java", e);
        }
        check(offenders.isEmpty(), "every new project goes through StudioLayerOrder.newProject; not: " + offenders);
    }

    /** What the editor sends on every export: honour the project's order. */
    static void releaseExportHonoursProjectOrder() {
        LaneExportSwitch lane = LaneExportSwitch.of(false, true, false);
        check(lane.ordered() && lane.projectPolicy(), "release export tries the ordered route by project order");
        FaditorProject p = movedEffectLayer();
        p.setTrueLayerOrder(true);
        check(orderedExportReason(p, lane) == null, "a True layer order project gets the ordered export in release");
        p.setTrueLayerOrder(false);
        check("legacy lane order differs".equals(orderedExportReason(p, lane)),
                "the same project in legacy order keeps the legacy export");
    }

    /** orderedExportReason above is ExportManager's decision; pin that it still is. */
    static void exportManagerUsesTheSwitch() {
        String src = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        check(src.contains("LaneExportSwitch.of(forceOrdered, projectOrder,")
                        && src.contains("laneCompositor = lane.ordered();")
                        && src.contains("projectLaneOrder = lane.projectPolicy();")
                        && src.contains("!projectLaneOrder || project.isTrueLayerOrder(), project.getSpriteSheets())"),
                "ExportManager takes its ordered route from LaneExportSwitch and the project's order");
    }

    static void debugInstrumentsStayDebug() {
        LaneExportSwitch forced = LaneExportSwitch.of(true, false, true);
        check(!forced.ordered() && !forced.readback(), "release ignores the debug force and readback samples");
        LaneExportSwitch debug = LaneExportSwitch.of(true, true, false, true);
        check(debug.ordered() && !debug.projectPolicy() && debug.readback(), "a debug build still forces and reads back");
    }

    static void oldProjectLoadsByteIdentical() {
        File root = new File(System.getProperty("java.io.tmpdir"), "lane-ship");
        root.mkdirs();
        ProjectStorage storage = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });
        String saved = storage.toJson(movedEffectLayer());
        check(!saved.contains("layerOrder"), "fixture: an old project file carries no layerOrder field");
        FaditorProject loaded = storage.fromJson(saved);
        check(loaded != null, "an old project loads");
        check(!loaded.isTrueLayerOrder(), "an old project loads in legacy order");
        check(withoutClock(storage.toJson(loaded)).equals(withoutClock(saved)),
                "an old project saves back byte-identical");
    }

    /** An effect layer moved above a title: true order grades the title, legacy does not. */
    static FaditorProject movedEffectLayer() {
        FaditorProject p = new FaditorProject("Moved effect layer");
        p.getTimeline().addClip(new Clip(android.net.Uri.parse("file:///test/spine.mp4"), 5000));
        TextOverlayItem title = new TextOverlayItem("t1", "hello", 0xFFFFFFFF, 0.5f, 0.5f, 0.2f, 0f);
        title.setLayerId("text");
        p.getTimeline().addTextOverlay(title);
        AdjustmentLayer grade = new AdjustmentLayer();
        grade.setLayerId("adjustment");
        p.getTimeline().addAdjustmentLayer(grade);
        p.getTimeline().getOrCreateTrackFlags("text").zIndex = 4;
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 8;
        return p;
    }

    /** ExportManager's ordered decision for the first piece (see ExportManager's LANE_FALLBACK block). */
    static String orderedExportReason(FaditorProject p, LaneExportSwitch lane) {
        if (!lane.ordered()) return "ordered route off";
        var t = p.getTimeline();
        return LaneRoute.fallback(t, LanePlan.of(t), LaneRoute.Piece.export(t.getClip(0), false, false, false),
                !lane.projectPolicy() || p.isTrueLayerOrder(), p.getSpriteSheets());
    }

    static String withoutClock(String json) {
        return json.replaceAll("\"lastModified\"\\s*:\\s*-?\\d+", "");
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

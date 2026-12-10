import com.fadcam.ui.faditor.compositor.RigidTitleRaster;
import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimerSpec;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.motion.MotionTimelineBreaks;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

/**
 * STU-7g, the rest of it: per-letter animated titles, visualizers (waveforms) and sprites playing a
 * preset draw in true layer order in both hosts. Before, each one dropped the whole frame back to
 * the old order ("title ...", "waveforms", "sprite ...").
 *
 * <p>The shared rule is pure and runs here. What draws them (ExportManager's lane composite, the
 * preview's ordered rungs) cannot run off device, so those are pinned by source here and proven by
 * pixels in the emulator's {@code MotionOrderParityTest} (letter title, visualizer and preset sprite
 * cases).
 *
 * <p>Negative controls (each must fail): {@code --refuse-letters}, {@code --refuse-waveforms},
 * {@code --refuse-presets} put back the old refusal; {@code --hold-cell} gives the preview a preset
 * sprite's first cell for the whole run.
 */
public final class LaneStu7gTest {
    private static String mutant = "";
    private static int assertions;

    public static void main(String[] args) {
        mutant = args.length == 0 ? "" : args[0];
        letterTitleIsOrderedInBoth();
        aLetterTitleKeepsItsBlurOnTheOldRoute();
        otherTitlesStillRefuse();
        visualizerIsOrderedInBoth();
        presetSpriteIsOrderedInBoth();
        presetSpriteCellWindowIsExact();
        hostsDrawThem();
        System.out.println("LaneStu7gTest: " + assertions + " assertions");
    }

    static void letterTitleIsOrderedInBoth() {
        LaneRouteTest.Fixture f = letterTitle();
        check(route(f, true) == null, "a letter-animated title: preview ordered, got " + route(f, true));
        check(route(f, false) == null, "a letter-animated title: export ordered, got " + route(f, false));
    }

    /** Motion blur of a title still needs the one upright raster (export uploads it once). */
    static void aLetterTitleKeepsItsBlurOnTheOldRoute() {
        TextOverlayItem title = letterTitle().timeline.getTextOverlays().get(0);
        title.addKeyframeAt(0);
        title.setCenter(0.2f, 0.5f);
        title.addKeyframeAt(1000);
        check(!RigidTitleRaster.supports(title), "a letter-animated title is not a rigid blur raster");
    }

    static void otherTitlesStillRefuse() {
        LaneRouteTest.Fixture f = LaneRouteTest.base();
        f.timeline.getTextOverlays().get(0).setTimerSpec(new TimerSpec());
        check(route(f, false) != null && route(f, false).startsWith("title "),
                "a timer title keeps the old route, got " + route(f, false));
        check(java.util.Objects.equals(route(f, true), route(f, false)), "a timer title: preview == export");
    }

    static void visualizerIsOrderedInBoth() {
        LaneRouteTest.Fixture f = visualizer();
        check(LanePlan.of(f.timeline).entries().stream().anyMatch(e -> e.kind == LanePlan.Kind.VISUALIZER),
                "the visualizer is in the true-order plan");
        check(route(f, true) == null, "a visualizer: preview ordered, got " + route(f, true));
        check(route(f, false) == null, "a visualizer: export ordered, got " + route(f, false));
        // A legacy project keeps the old order with one (the old pipeline draws visualizers under everything).
        LanePlan plan = LanePlan.of(f.timeline);
        check(LaneRoute.planFallback(plan, false, f.sheets) != null, "a legacy project with a visualizer keeps the old order");
    }

    static void presetSpriteIsOrderedInBoth() {
        LaneRouteTest.Fixture f = presetSprite();
        check(route(f, true) == null, "a sprite playing a preset: preview ordered, got " + route(f, true));
        check(route(f, false) == null, "a sprite playing a preset: export ordered, got " + route(f, false));
    }

    /**
     * The preview draws a sprite in true order from its current cell and the window that cell holds
     * (the export resolves the same cell each frame). A preset at 4 fps over cells 0, 1 shows cell 1
     * in [250, 500) ms and cell 0 in [500, 750).
     */
    static void presetSpriteCellWindowIsExact() {
        LaneRouteTest.Fixture f = presetSprite();
        SpriteSheet sheet = f.sheets.get(0);
        SpriteOverlayItem sprite = f.timeline.getSpriteOverlays().get(0);
        MotionTimelineBreaks.CellWindow at400 = window(sheet, sprite, 400);
        check(at400 != null, "a preset sprite has a cell window in the preview");
        check(at400.cell() == 1, "at 400 ms the preset shows cell 1, got " + at400.cell());
        check(at400.startUs() == 250_000 && at400.endUs() == 500_000,
                "cell 1 holds [250, 500) ms, got [" + at400.startUs() + ", " + at400.endUs() + ") us");
        MotionTimelineBreaks.CellWindow at600 = window(sheet, sprite, 600);
        check(at600 != null && at600.cell() == 0 && at600.startUs() == 500_000 && at600.endUs() == 750_000,
                "at 600 ms cell 0 holds [500, 750) ms, got " + at600);
        // A direct-cell sprite keeps the exact window it always had.
        LaneRouteTest.Fixture d = LaneRouteTest.base();
        SpriteOverlayItem direct = d.timeline.getSpriteOverlays().get(0);
        direct.setTimeRange(0, 2000);
        direct.getFrameTrack().put(FrameTrack.Key.ofCell(0, 0));
        SpriteSheet one = d.sheets.get(0);
        one.setGrid(2, 1);
        MotionTimelineBreaks.CellWindow held = window(one, direct, 400);
        check(held != null && held.cell() == 0 && held.startUs() == 0 && held.endUs() == 2_000_000,
                "a direct cell holds the whole item, got " + held);
    }

    /** Source pins for the two hosts (the emulator proves their pixels). */
    static void hostsDrawThem() {
        String export = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/export/LaneCompositeGlEffect.java");
        check(export.contains("case VISUALIZER"), "the export's lane composite binds a visualizer");
        String manager = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        check(manager.contains("laneVisualizer("), "ExportManager hands the lane composite its visualizers");
        String preview = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java");
        check(preview.contains("LanePlan.Kind.VISUALIZER") && preview.contains("onGlOwnedVisualizers(ownedVisualizers)"),
                "the preview's ordered rungs draw visualizers and own them");
        check(preview.contains("RigidTitleRaster.supportsOrdered(item)"), "the preview's ordered rungs take letter titles");
        String overlay = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/export/GlImageOverlayEffect.java");
        check(overlay.contains("RigidTitleRaster.hasLetterAnimation(item)"),
                "the export redraws a letter-animated title every frame");
        String sprites = LaneRouteTest.read("app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteOverlayView.java");
        check(sprites.contains("MotionTimelineBreaks.cellWindow(sheet, item, playheadMs)"),
                "the preview's sprite cell knows a preset's window");
    }

    // ---- fixtures -------------------------------------------------------------------------

    static LaneRouteTest.Fixture letterTitle() {
        LaneRouteTest.Fixture f = LaneRouteTest.base();
        TextOverlayItem title = f.timeline.getTextOverlays().get(0);
        title.setTextAnimPreset("UNSCRAMBLE");
        title.setTextAnimGranularity("LETTER");
        return f;
    }

    static LaneRouteTest.Fixture visualizer() {
        LaneRouteTest.Fixture f = LaneRouteTest.base();
        WaveformOverlayInstance wf = new WaveformOverlayInstance("wf1", "bars");
        Clip host = f.timeline.getClips().get(0);
        wf.setAudioSourceRef(host.getId());
        wf.setTimeRange(0, 5000);
        f.timeline.addWaveformOverlay(wf);
        return f;
    }

    static LaneRouteTest.Fixture presetSprite() {
        LaneRouteTest.Fixture f = LaneRouteTest.base();
        SpriteSheet sheet = f.sheets.get(0);
        sheet.setGrid(2, 1);
        SpriteSheet.Preset walk = new SpriteSheet.Preset("walk", "Walk");
        walk.fps = 4f;
        walk.frames.add(0);
        walk.frames.add(1);
        sheet.getPresets().add(walk);
        SpriteOverlayItem sprite = f.timeline.getSpriteOverlays().get(0);
        sprite.setTimeRange(0, 4000);
        sprite.getFrameTrack().put(FrameTrack.Key.ofPreset(0, "walk"));
        return f;
    }

    // ---- the two hosts --------------------------------------------------------------------

    /** The shared rule as the preview (paused mid clip 1) or the export (clip 1's piece) asks it. */
    static String route(LaneRouteTest.Fixture f, boolean preview) {
        String reason = preview ? LaneRouteTest.preview(f, 1) : LaneRouteTest.export(f, 1);
        if (reason != null) return reason;
        if (mutant.equals("--refuse-letters")) {
            for (TextOverlayItem t : f.timeline.getTextOverlays()) {
                if (!"NONE".equals(String.valueOf(t.getTextAnimPreset())) && t.getTextAnimPreset() != null) {
                    return "title " + t.getId();
                }
            }
        }
        if (mutant.equals("--refuse-waveforms") && f.timeline.hasWaveformOverlays()) return "waveforms";
        if (mutant.equals("--refuse-presets")) {
            for (SpriteOverlayItem s : f.timeline.getSpriteOverlays()) {
                if (s.getFrameTrack().keys().stream().anyMatch(k -> k.presetId != null)) return "sprite " + s.getId();
            }
        }
        return null;
    }

    /** The preview's cell window ({@code MotionTimelineBreaks.cellWindow}); null when the code has none. */
    static MotionTimelineBreaks.CellWindow window(SpriteSheet sheet, SpriteOverlayItem sprite, long ms) {
        try {
            var m = MotionTimelineBreaks.class.getMethod("cellWindow", SpriteSheet.class,
                    SpriteOverlayItem.class, long.class);
            var w = (MotionTimelineBreaks.CellWindow) m.invoke(null, sheet, sprite, ms);
            if (w != null && mutant.equals("--hold-cell")) {
                return new MotionTimelineBreaks.CellWindow(0, sprite.getStartMs() * 1000L, sprite.getEndMs() * 1000L);
            }
            return w;
        } catch (NoSuchMethodException e) {
            return null;   // the code before STU-7g: the preview had no window for a preset
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cellWindow threw: " + e.getCause());
        }
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimeMap;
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
 * <p>Negative control {@code --refuse-two-pips} (old name {@code --export-takes-stacked-pips}): an export
 * rule that still refuses a second PiP (the rule before STU-7f, 12-09) must fail the two-PiP fixture. {@code --preview-whole-project-transitions}: a preview
 * that cannot tell the transition piece (any transition = the blend, the rule before 12-08) must
 * fail "a transition elsewhere". {@code --pip-at-1x}: a PiP clock without its speed must fail.
 */
public final class LaneRouteTest {
    private static String mutant = "";
    private static int assertions;

    public static void main(String[] args) {
        mutant = args.length == 0 ? "" : args[0];
        plainProjectIsOrderedInBoth();
        spedSpineClipIsOrderedInBoth();
        spedPipIsOrderedInBoth();
        pipPicturesKeepTheirSpeed();
        twoPipsAreOrderedInBoth();
        maskedAndBlendedPipsAreOrderedInBoth();
        glPicturesAreOrderedInBoth();
        aTitleUnderABlendIsDrawnOnce();
        letterTitleIsOrderedInBoth();
        presetSpriteIsOrderedInBoth();
        visualizerIsOrderedInBoth();
        loopsAreOrderedInBoth();
        agree("a fading title", fadingTitle(), 1);
        agree("a sequence atlas", sequenceAtlas(), 1);
        transitionElsewhereIsOrderedInBoth();
        transitionPieceFallsBackInBoth();
        transitionPieceWindowOnBothClocks();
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

    /** 12-08: a dissolve on seam 0 leaves clip 2's piece in true order (emulator: MotionOrderParityTest). */
    static void transitionElsewhereIsOrderedInBoth() {
        Fixture f = transitionElsewhere();
        check(preview(f, 2) == null, "a transition elsewhere: preview ordered, got " + preview(f, 2));
        check(export(f, 2) == null, "a transition elsewhere: export ordered, got " + export(f, 2));
    }

    /** The blend itself: the export's transition piece and the preview inside its window both keep the old route. */
    static void transitionPieceFallsBackInBoth() {
        Fixture f = transitionElsewhere();
        LanePlan plan = LanePlan.of(f.timeline);
        Clip outgoing = f.timeline.getClips().get(0);
        long inBlend = TimeMap.of(f.timeline).clipEditorEndMs(0) - 100;
        String preview = LaneRoute.fallback(f.timeline, plan, LaneRoute.Piece.preview(outgoing,
                TimeMap.of(f.timeline).inTransitionPiece(inBlend)), true, f.sheets);
        String export = LaneRoute.fallback(f.timeline, plan,
                LaneRoute.Piece.export(outgoing, true, false, false), true, f.sheets);
        check(LaneRoute.TIME_MAPPED.equals(export), "the transition piece: export refuses, got " + export);
        check(Objects.equals(preview, export), "the transition piece: preview == export, preview=" + preview
                + " export=" + export);
    }

    /**
     * The window is the export's transition piece, the outgoing clip's last T ms, on both clocks:
     * end to end (clips 0..5000, 5000..10000) the blend is [4500, 5000) and the incoming head that
     * folds onto its end, [5000, 5500), is clip 1's own piece; overlapped it is [4500, 5000) too.
     */
    static void transitionPieceWindowOnBothClocks() {
        for (boolean overlap : new boolean[] {false, true}) {
            Fixture f = transitionElsewhere();
            f.timeline.setClipsOverlapAtTransitions(overlap);
            TimeMap map = TimeMap.of(f.timeline);
            String clock = overlap ? "overlapped: " : "end to end: ";
            check(!map.inTransitionPiece(4499), clock + "4499 ms is clip 0's own piece");
            check(map.inTransitionPiece(4500), clock + "4500 ms opens the transition piece");
            check(map.inTransitionPiece(4999), clock + "4999 ms is in the transition piece");
            check(!map.inTransitionPiece(5000), clock + "5000 ms is past it");
            check(!map.inTransitionPiece(5400), clock + "5400 ms (the folded head) is clip 1's piece");
        }
        check(!TimeMap.of(base().timeline).inTransitionPiece(4800), "no transition, no transition piece");
    }

    /** 12-09: a PiP at 2x draws in true order in both hosts (emulator: MotionOrderParityTest sped-PiP case). */
    static void spedPipIsOrderedInBoth() {
        Fixture f = spedPip();
        check(preview(f, 1) == null, "sped PiP: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "sped PiP: export ordered, got " + export(f, 1));
    }

    /**
     * Every PiP picture path asks Clip.overlaySourceMsAt, the rate its sound uses: 1 s into a 2x PiP that
     * starts at 3 s with its in-point at 500 ms shows source 2500 ms. Before 12-09 each path added the
     * time at 1x (1500 ms). The four call sites are pinned by source, as ExportManager's block is.
     */
    static void pipPicturesKeepTheirSpeed() {
        Clip pip = new Clip(null, 10_000);
        pip.setLayerId("video");
        pip.setInPointMs(500);
        pip.setOverlayStartMs(3000);
        pip.setSpeedMultiplier(mutant.equals("--pip-at-1x") ? 1f : 2f);
        check(pip.overlaySourceMsAt(4000) == 2500, "a 2x PiP 1 s in shows source 2500 ms, got " + pip.overlaySourceMsAt(4000));
        check(pip.overlaySourceMsAt(2000) == 500, "before its start a PiP holds its in-point");
        for (String path : java.util.List.of("app/src/main/java/com/fadcam/ui/faditor/export/GlPipFrameOverlay.java",
                "app/src/main/java/com/fadcam/ui/faditor/export/PipFrameOverlay.java",
                "app/src/main/java/com/fadcam/ui/faditor/compositor/OverlayVideoPreviewView.java")) {
            String src = read(path);
            check(src.contains("overlaySourceMsAt(") && !src.contains("getInPointMs() + (")
                    && !src.contains("getInPointMs() + Math.max(0, currentTimeMs"),
                    path + " maps PiP time through Clip.overlaySourceMsAt");
        }
        check(read("app/src/main/java/com/fadcam/ui/faditor/compositor/OverlayVideoPreviewView.java")
                .contains("setPlaybackParameters"), "the preview's PiP players play at the PiP's speed");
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

    /** STU-7f (12-09): two PiPs draw in true order in both hosts (one blend / one rung per PiP). */
    static void twoPipsAreOrderedInBoth() {
        Fixture f = twoPips();
        String preview = preview(f, 0);
        String export = export(f, 0);
        check(preview == null && export == null,
                "two PiPs: both draw true order, preview=" + preview + " export=" + export);
    }

    /**
     * 12-13 (owner report: the "old layer order" line on every masked or blended PiP): a PiP with a
     * mask, a blend mode or both draws in true order in both hosts (emulator: MotionOrderParityTest's
     * masked-and-blended PiP case). A key or a matte still keeps the old route, in both. Negative
     * control {@code --refuse-masked-pips}: the rule before 12-13.
     */
    static void maskedAndBlendedPipsAreOrderedInBoth() {
        for (String look : List.of("mask", "blend", "mask+blend")) {
            Fixture f = base();
            Clip pip = f.timeline.getOverlayClips().get(0);
            if (look.contains("mask")) {
                CompositingSpec spec = new CompositingSpec();
                spec.addShape();
                pip.setCompositing(spec);
            }
            if (look.contains("blend")) pip.setOverlayBlendMode("SCREEN");
            check(preview(f, 1) == null, "a PiP with a " + look + ": preview ordered, got " + preview(f, 1));
            check(export(f, 1) == null, "a PiP with a " + look + ": export ordered, got " + export(f, 1));
        }
        Fixture keyed = base();
        CompositingSpec key = new CompositingSpec();
        key.keyEnabled = true;
        keyed.timeline.getOverlayClips().get(0).setCompositing(key);
        agree("a keyed PiP", keyed, 1);
        Fixture matted = twoPips();
        CompositingSpec matte = new CompositingSpec();
        matte.mattePeerId = matted.timeline.getOverlayClips().get(1).getId();
        matted.timeline.getOverlayClips().get(0).setCompositing(matte);
        agree("a matted PiP", matted, 1);
    }

    /** STU-fxexport, STU-maskfx (12-30): what a picture can carry that the plain picture path cannot draw. */
    static final List<String> PICTURE_LOOKS = List.of("mask", "blend", "key", "bend", "effect");

    static Fixture glPicture(String look) {
        Fixture f = base();
        TextOverlayItem picture = TextOverlayItem.createImage("content://test/picture.png", 0.5f, 0.5f, 0.5f);
        picture.setLayerId("text");
        switch (look) {
            case "mask" -> picture.getOrCreateCompositing().addShape();
            case "blend" -> picture.setOverlayBlendMode("MULTIPLY");
            case "key" -> picture.getOrCreateCompositing().keyEnabled = true;
            case "bend" -> {
                var mesh = com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec.lattice(2);
                mesh.handles()[0] += .1f;
                picture.setMesh(mesh);
            }
            default -> picture.getOrCreateFx().add("invert");
        }
        check(picture.wantsGlExport(), "the fixture's picture has a " + look);
        f.timeline.addTextOverlay(picture);
        return f;
    }

    /**
     * One such picture used to send the whole project back to the old order, where an effect layer reached the
     * preview's and the film's pictures differently. It draws in its lane in both hosts now. A linked picture still
     * keeps the old route, and so does a project saved in the old order. Negative control
     * {@code --refuse-gl-pictures}: the rule before.
     */
    static void glPicturesAreOrderedInBoth() {
        for (String look : PICTURE_LOOKS) {
            Fixture f = glPicture(look);
            check(preview(f, 1) == null, "a picture with a " + look + ": preview ordered, got " + preview(f, 1));
            check(export(f, 1) == null, "a picture with a " + look + ": export ordered, got " + export(f, 1));

            Timeline alone = new Timeline();
            alone.addTextOverlay(f.timeline.getTextOverlays().get(1));
            String old = LanePlan.of(alone).projectExportFallback(false);
            check(old != null, "a picture with a " + look + ": a project in the old order keeps it");
        }
        Fixture entering = glPicture("mask");
        entering.timeline.getTextOverlays().get(1).setTextAnimPreset("FADE");
        agree("a masked picture with an entrance", entering, 1);
    }

    /** In true order the title under a blended picture has its own rung; the old order's copy beneath must stay away. */
    static void aTitleUnderABlendIsDrawnOnce() {
        String src = read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java");
        int plan = src.indexOf("composite = buildPlan("), below = src.indexOf("if (anyBelowTextSprite && !orderedPreviewActive)");
        check(plan > 0 && below > plan, "the copy under a blend is made after the plan, in the old order only");
    }

    static void previewGateIsTheSharedPlanRule() {
        for (Fixture f : List.of(base(), twoPips(), letterTitle(), fadingTitle(), sequenceAtlas())) {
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

    /** An outline, glow or shadow draws in true order since STU-7g (12-09), a letter animation since 12-10. */
    static Fixture letterTitle() {
        Fixture f = base();
        f.timeline.getTextOverlays().get(0).setTextAnimPreset("NEON_FLICKER");
        return f;
    }

    /** The rigid sprite plays a frame preset (a walk cycle) instead of holding authored cells. */
    static Fixture presetSprite() {
        Fixture f = base();
        SpriteSheet.Preset walk = new SpriteSheet.Preset("walk", "Walk");
        walk.frames.add(0);
        walk.frames.add(1);
        f.sheets.get(0).getPresets().add(walk);
        f.timeline.getSpriteOverlays().get(0).getFrameTrack()
                .put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofPreset(0, "walk"));
        return f;
    }

    /**
     * STU-7g (12-10): a sprite playing a frame preset draws in true order in both hosts (emulator:
     * MotionOrderParityTest's preset-sprite case). Negative control {@code --refuse-preset-sprites}.
     */
    static void presetSpriteIsOrderedInBoth() {
        Fixture f = presetSprite();
        check(preview(f, 1) == null, "a preset sprite: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "a preset sprite: export ordered, got " + export(f, 1));
    }

    /** A visualizer (a waveform look) on the timeline. */
    static Fixture visualizer() {
        Fixture f = base();
        f.timeline.addWaveformOverlay(new com.fadcam.ui.faditor.model.WaveformOverlayInstance("w1", "bars"));
        return f;
    }

    /**
     * STU-7g (12-10): a project with a visualizer draws in true order in both hosts (emulator:
     * MotionOrderParityTest's visualizer case). Negative control {@code --refuse-waveforms}.
     */
    static void visualizerIsOrderedInBoth() {
        Fixture f = visualizer();
        check(preview(f, 1) == null, "a visualizer: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "a visualizer: export ordered, got " + export(f, 1));
    }

    /** Clip 1 looped once after itself in {@code mode}. */
    static Fixture looped(int mode) {
        Fixture f = base();
        Clip c = f.timeline.getClips().get(1);
        c.setLoopMode(mode);
        c.setLoopAfterMs(1000);
        return f;
    }

    /**
     * STU-7f (normal, 12-09) and STU-7n (still, 12-10): a looped clip draws in true order in both
     * hosts (emulator: MotionOrderParityTest's loop cases). Negative control
     * {@code --refuse-other-loops}. Ping-pong loops since 12-11 (STU-7n's second half, after STU-5o).
     */
    static void loopsAreOrderedInBoth() {
        for (int mode : new int[] {Clip.LOOP_MODE_NORMAL, Clip.LOOP_MODE_PING_PONG, Clip.LOOP_MODE_STILL}) {
            Fixture f = looped(mode);
            check(f.timeline.getClips().get(1).hasLoopExtension(), "loop mode " + mode + ": the fixture loops");
            check(preview(f, 1) == null, "loop mode " + mode + ": preview ordered, got " + preview(f, 1));
            check(export(f, 1) == null, "loop mode " + mode + ": export ordered, got " + export(f, 1));
        }
    }

    /** A title with a fade-in still keeps the old order. */
    static Fixture fadingTitle() {
        Fixture f = base();
        f.timeline.getTextOverlays().get(0).setImageFadeInMs(300);
        return f;
    }

    /**
     * STU-7g (12-10): a title with a letter animation draws in true order in both hosts (emulator:
     * MotionOrderParityTest's letter-title case). Negative control {@code --refuse-letter-titles}.
     */
    static void letterTitleIsOrderedInBoth() {
        Fixture f = letterTitle();
        check(preview(f, 1) == null, "a letter-animated title: preview ordered, got " + preview(f, 1));
        check(export(f, 1) == null, "a letter-animated title: export ordered, got " + export(f, 1));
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

    /** The preview paused in the middle of clip {@code clipIndex}'s visual span, as FxLivePreviewController asks. */
    static String preview(Fixture f, int clipIndex) {
        LanePlan plan = LanePlan.of(f.timeline);
        TimeMap map = TimeMap.of(f.timeline);
        long at = (map.clipEditorStartMs(clipIndex) + map.clipEditorEndMs(clipIndex)) / 2;
        boolean inBlend = mutant.equals("--preview-whole-project-transitions")
                ? f.timeline.hasTransitions() : map.inTransitionPiece(at);
        return LaneRoute.fallback(f.timeline, plan,
                LaneRoute.Piece.preview(f.timeline.getClips().get(clipIndex), inBlend), true, f.sheets);
    }

    static String export(Fixture f, int clipIndex) {
        LanePlan plan = LanePlan.of(f.timeline);
        String reason = LaneRoute.fallback(f.timeline, plan,
                LaneRoute.Piece.export(f.timeline.getClips().get(clipIndex), false, false, false), true, f.sheets);
        if ((mutant.equals("--refuse-two-pips") || mutant.equals("--export-takes-stacked-pips")) && reason == null
                && plan.entries().stream().filter(e -> e.kind == LanePlan.Kind.PIP).count() > 1) {
            return "PiP stacked";
        }
        if (mutant.equals("--refuse-masked-pips") && reason == null && plan.entries().stream()
                .anyMatch(e -> e.kind == LanePlan.Kind.PIP && e.item.getClip() != null
                        && ((e.item.getClip().getCompositing() != null && e.item.getClip().getCompositing().hasMasks())
                        || com.fadcam.ui.faditor.model.BlendModes.modeCode(e.item.getClip().getOverlayBlendMode()) != 0f))) {
            return "PiP masked";   // the rule before 12-13
        }
        if (mutant.equals("--refuse-gl-pictures") && reason == null && plan.entries().stream()
                .anyMatch(e -> e.kind == LanePlan.Kind.IMAGE && e.item.getTextOverlay().wantsGlExport())) {
            return "picture";   // the rule before 12-30
        }
        if (mutant.equals("--refuse-letter-titles") && reason == null && plan.entries().stream()
                .anyMatch(e -> e.kind == LanePlan.Kind.TEXT && com.fadcam.ui.faditor.transcript.CaptionAnimator.parsePreset(e.item.getTextOverlay().getTextAnimPreset())
                        != com.fadcam.ui.faditor.transcript.CaptionAnimator.Preset.NONE)) {
            return "title letters";   // the rule before 12-10
        }
        if (mutant.equals("--refuse-other-loops") && reason == null && f.timeline.getClips().stream()
                .anyMatch(c -> c.hasLoopExtension() && c.getLoopMode() != Clip.LOOP_MODE_NORMAL)) {
            return LaneRoute.TIME_MAPPED;   // the rule before 12-10
        }
        if (mutant.equals("--refuse-waveforms") && reason == null && f.timeline.hasWaveformOverlays()) {
            return "waveforms";   // the rule before 12-10
        }
        if (mutant.equals("--refuse-preset-sprites") && reason == null && plan.entries().stream()
                .anyMatch(e -> e.kind == LanePlan.Kind.SPRITE && e.item.getSprite().getFrameTrack().keys().stream()
                        .anyMatch(k -> k.presetId != null))) {
            return "sprite preset";   // the rule before 12-10
        }
        return reason;
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

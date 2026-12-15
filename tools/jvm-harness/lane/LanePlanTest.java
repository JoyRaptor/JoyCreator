import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * C4a (STU-7): the true-order draw list and the "legacy already looks the same" test, on real
 * Studio timelines.
 *
 * <p>Negative controls (they must fail):
 * <ul>
 *   <li>{@code --grouped}: a plan that draws all PiPs and effect layers first, then the rest,
 *       which is the legacy grouping, must fail the true-order checks.</li>
 *   <li>{@code --rule1-only}: a looks-the-same test that only checks "composited items at the
 *       bottom" must wrongly pass a sprite drawn over a text, and so fail here.</li>
 *   <li>{@code --viz-always-bottom}: the pre-12-13 plan, which drew every visualizer under
 *       every lane whatever its row's place, must fail the visualizer stacking checks.</li>
 * </ul>
 */
public final class LanePlanTest {
    /** The sheet base()'s sprite draws from: a plain grid atlas. */
    private static final List<SpriteSheet> SHEETS =
            List.of(new SpriteSheet("sheet1", "Sheet", "content://test/sheet.png"));
    private static String mutant = "";
    private static int assertions;

    public static void main(String[] args) {
        mutant = args.length == 0 ? "" : args[0];
        defaultProjectKeepsItsLook();
        textMovedUnderPip();
        effectLayerOverText();
        spriteOverText();
        blendedPictureIsNotPlain();
        hiddenThingsAreSkipped();
        scopeOnlyForEffectLayers();
        projectExportUsesProvenLegacyDomain();
        explicitOrderUsesProjectLayout();
        orderedPreviewRequiresOneSupportedPlan();
        orderedDirectMeshUsesOnePlan();
        visualizerStacksLikeAnyLane();
        System.out.println("LanePlanTest: " + assertions + " assertions");
    }

    /** No lane ever moved by hand: PiP and effect layer at the bottom, sprite under text. */
    static void defaultProjectKeepsItsLook() {
        Timeline t = base();
        List<String> order = kinds(plan(t));
        check(order.indexOf("PIP") < order.indexOf("SPRITE")
                && order.indexOf("SPRITE") < order.indexOf("TEXT"), "default lanes: PiP < sprite < text, got " + order);
        check(looksTheSame(t), "a default project can move to the lane compositor unchanged");
    }

    /** The owner orders a text lane under the PiP lane: true order puts it under the PiP. */
    static void textMovedUnderPip() {
        Timeline t = base();
        t.getOrCreateTrackFlags("video").zIndex = 2;
        t.getOrCreateTrackFlags("text").zIndex = 1;
        t.getOrCreateTrackFlags("sprite").zIndex = 3;
        List<String> order = kinds(plan(t));
        check(order.indexOf("TEXT") < order.indexOf("PIP"), "text ordered under the PiP draws under it, got " + order);
        check(!looksTheSame(t), "text under a PiP keeps the legacy route (conservative)");
    }

    /** An effect layer on the top lane changes the text and sprite below it (true order). */
    static void effectLayerOverText() {
        Timeline t = base();
        t.getOrCreateTrackFlags("adjustment").zIndex = 9;
        LanePlan p = plan(t);
        List<String> order = kinds(p);
        int adj = order.lastIndexOf("ADJUSTMENT");
        check(adj == order.size() - 1, "the top-lane effect layer is drawn last, got " + order);
        List<String> scope = new ArrayList<>();
        for (LanePlan.Entry e : p.scopeBelow(adj)) scope.add(e.kind.name());
        check(scope.contains("TEXT") && scope.contains("SPRITE") && scope.contains("PIP"),
                "an effect layer changes everything below it, got " + scope);
        check(!looksTheSame(t), "legacy never grades text: this project keeps the legacy route");
    }

    /** A sprite lane above the text lane: legacy's fixed surfaces draw sprites under text. */
    static void spriteOverText() {
        Timeline t = base();
        t.getOrCreateTrackFlags("sprite").zIndex = 5;
        t.getOrCreateTrackFlags("text").zIndex = 4;
        List<String> order = kinds(plan(t));
        check(order.indexOf("TEXT") < order.indexOf("SPRITE"), "sprite lane above text draws above it, got " + order);
        check(!looksTheSame(t), "sprite over text differs from legacy's sprite-under-text surfaces");
    }

    static void blendedPictureIsNotPlain() {
        Timeline t = base();
        TextOverlayItem pic = new TextOverlayItem("pic", "", 0xFFFFFFFF, 0.5f, 0.5f, 0.2f, 0f);
        pic.setImageUri("content://test/pic.png");
        pic.setLayerId("text");
        pic.setOverlayBlendMode("SCREEN");
        t.addTextOverlay(pic);
        check(kinds(plan(t)).contains("IMAGE"), "a picture is an IMAGE entry");
        check(!looksTheSame(t), "a blended picture keeps the legacy route");
    }

    static void hiddenThingsAreSkipped() {
        Timeline t = base();
        t.getOrCreateTrackFlags("sprite").hidden = true;
        check(!kinds(plan(t)).contains("SPRITE"), "a hidden lane draws nothing");
        Timeline u = base();
        for (TextOverlayItem o : u.getTextOverlays()) o.setHidden(true);
        check(!kinds(plan(u)).contains("TEXT"), "a hidden object draws nothing");
    }

    static void scopeOnlyForEffectLayers() {
        LanePlan p = plan(base());
        int text = kinds(p).indexOf("TEXT");
        boolean threw = false;
        try { p.scopeBelow(text); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "only an effect layer has a scope");
    }

    static void projectExportUsesProvenLegacyDomain() {
        Timeline mixed = base();
        check(plan(mixed).legacyLooksTheSame(), "mixed case has compatible lane order");
        String pixelFallback = mutant.equals("--assume-legacy-pixels") ? null
                : plan(mixed).projectExportFallback(false);
        check(pixelFallback != null && pixelFallback.startsWith("legacy pixel equivalence unverified"),
                "matching lane order cannot certify legacy pixels");
        Timeline pictures = new Timeline();
        var picture = TextOverlayItem.createImage("content://test/picture.png", 0.5f, 0.5f, 0.5f);
        picture.setLayerId("text");
        pictures.addTextOverlay(picture);
        check(plan(pictures).projectExportFallback(false) == null, "ordinary picture is eligible for legacy migration");
        check(plan(new Timeline()).projectExportFallback(false) != null, "empty plans keep the existing route");
    }

    static void explicitOrderUsesProjectLayout() {
        Timeline t = base();
        t.getOrCreateTrackFlags("adjustment").zIndex = 9;
        var changesLook = plan(t);
        check("legacy lane order differs".equals(changesLook.projectExportFallback(false)),
                "legacy keeps the existing layout if effect order differs");
        check(changesLook.projectExportFallback(true) == null,
                "explicit true order overrides the legacy equivalence requirement");
    }

    static void orderedPreviewRequiresOneSupportedPlan() {
        Timeline t = new Timeline();
        var picture = TextOverlayItem.createImage("content://test/picture.png", 0.5f, 0.5f, 0.5f);
        picture.setLayerId("text");
        t.addTextOverlay(picture);
        var adjustment = new AdjustmentLayer();
        adjustment.setLayerId("adjustment");
        t.addAdjustmentLayer(adjustment);
        t.getOrCreateTrackFlags("adjustment").zIndex = 9;
        check(!plan(t).supportsOrderedPreview(false, SHEETS), "legacy preview keeps incompatible adjustment order");
        check(plan(t).supportsOrderedPreview(true, SHEETS), "ordered preview accepts one picture and adjustment plan");
        var firstPip = new Clip(null, 5000);
        firstPip.setLayerId("video");
        t.addOverlayClip(firstPip);
        check(kinds(plan(t)).contains("PIP") && plan(t).supportsOrderedPreview(true, SHEETS),
                "ordinary single PiP fits the ordered decoder domain");
        var secondPip = new Clip(null, 5000);
        secondPip.setLayerId("video-upper");
        t.addOverlayClip(secondPip);
        check(plan(t).supportsOrderedPreview(true, SHEETS), "a second PiP draws in true order too (STU-7f)");

        Timeline rigid = base();
        check(plan(rigid).supportsOrderedPreview(true, SHEETS), "plain title and rigid sprite can share the ordered plan");
        // A KEYED PiP is still outside the ordered domain (a blend mode and a mask joined it on 12-13, LaneRoute.orderedPip;
        // a blended PiP was this check's example before).
        com.fadcam.ui.faditor.model.CompositingSpec key = new com.fadcam.ui.faditor.model.CompositingSpec();
        key.keyEnabled = true;
        rigid.getOverlayClips().get(0).setCompositing(key);
        boolean supported = mutant.equals("--ignore-preview-domain") || plan(rigid).supportsOrderedPreview(true, SHEETS);
        check(!supported, "unsupported producer forces whole-frame preview fallback");
    }

    static void orderedDirectMeshUsesOnePlan() {
        Timeline t = base();
        SpriteOverlayItem sprite = t.getSpriteOverlays().get(0);
        MeshWarpSpec mesh = MeshWarpSpec.lattice(2);
        mesh.handles()[0] += .1f;
        sprite.setMesh(mesh);
        boolean accepted = mutant.equals("--reject-ordered-mesh")
                ? false : plan(t).supportsOrderedPreview(true, SHEETS);
        check(accepted, "direct authored mesh stays in the True Layer Order plan");

        sprite.setFadeInMs(1);
        check(!plan(t).supportsOrderedPreview(true, SHEETS),
                "unsupported mesh fade forces the whole-plan fallback");
        sprite.setFadeInMs(0);
        sprite.setCornerPin(new float[]{.1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f});
        check(!plan(t).supportsOrderedPreview(true, SHEETS),
                "corner-pinned mesh forces the whole-plan fallback");
    }

    /**
     * Owner 12-13: "VisLab layers need to be like any other layer where they can go on top of or
     * behind things." A visualizer row moved with Move up/down (which renumbers the whole visual
     * band, top = n-1 ... bottom = 0) draws exactly where its row is, in the plan both hosts walk.
     * A row never moved stays at the bottom, as every older project has it.
     */
    static void visualizerStacksLikeAnyLane() {
        Timeline t = base();
        t.addWaveformOverlay(new com.fadcam.ui.faditor.model.WaveformOverlayInstance("w1", "bars"));
        List<String> order = kinds(plan(t));
        check(order.indexOf("VISUALIZER") == 0, "a visualizer never moved stays at the bottom, got " + order);
        check(t.getVisualBand().get(t.getVisualBand().size() - 1).getId().equals("viz:w1"),
                "its row is the bottom row of the band");

        moveRow(t, "viz:w1", true, 99);   // to the top
        order = kinds(plan(t));
        check(order.indexOf("VISUALIZER") == order.size() - 1, "a visualizer moved to the top draws on top, got " + order);
        check(t.getVisualBand().get(0).getId().equals("viz:w1"), "its row is the top row of the band");

        // Back down, one row at a time, until it sits just above the PiP lane.
        Timeline u = base();
        u.addWaveformOverlay(new com.fadcam.ui.faditor.model.WaveformOverlayInstance("w1", "bars"));
        int pipRow = -1;
        List<com.fadcam.ui.faditor.layers.Track> band = u.getVisualBand();
        for (int i = 0; i < band.size(); i++) if (band.get(i).getId().equals("video")) pipRow = i;
        moveRow(u, "viz:w1", true, band.size() - 1 - pipRow);
        order = kinds(plan(u));
        check(order.indexOf("VISUALIZER") == order.indexOf("PIP") + 1,
                "a visualizer moved above the PiP lane draws just above the PiP, got " + order);

        moveRow(t, "viz:w1", false, 99);  // all the way down again: z 0, the bottom
        order = kinds(plan(t));
        check(order.indexOf("VISUALIZER") == 0, "moved back to the bottom it draws under everything, got " + order);

        moveRow(t, "viz:w1", true, 99);
        t.getOrCreateTrackFlags("viz:w1").hidden = true;
        check(!kinds(plan(t)).contains("VISUALIZER"), "a hidden visualizer row draws nothing");
    }

    /** What FaditorEditorActivity.moveTrackZ does, {@code steps} times: swap with the neighbour, renumber the band. */
    static void moveRow(Timeline t, String id, boolean up, int steps) {
        for (int s = 0; s < steps; s++) {
            List<String> order = new ArrayList<>();
            for (com.fadcam.ui.faditor.layers.Track row : t.getVisualBand()) order.add(row.getId());
            int idx = order.indexOf(id), target = idx + (up ? -1 : 1);
            if (target < 0 || target >= order.size()) return;
            java.util.Collections.swap(order, idx, target);
            for (int i = 0; i < order.size(); i++) t.getOrCreateTrackFlags(order.get(i)).zIndex = order.size() - 1 - i;
            t.pruneDefaultTrackFlags();
        }
    }

    // ---- helpers --------------------------------------------------------------------------

    /** Spine-free timeline with one of each: PiP, effect layer, sprite, text, on default lanes. */
    static Timeline base() {
        Timeline t = new Timeline();
        Clip pip = new Clip(null, 5000);
        pip.setLayerId("video");
        t.addOverlayClip(pip);
        AdjustmentLayer a = new AdjustmentLayer();
        a.setStartMs(0);
        a.setLayerId("adjustment");
        t.addAdjustmentLayer(a);
        SpriteOverlayItem s = new SpriteOverlayItem("s1", "sheet1");
        s.setLayerId("sprite");
        t.addSpriteOverlay(s);
        TextOverlayItem txt = new TextOverlayItem("t1", "hello", 0xFFFFFFFF, 0.5f, 0.5f, 0.2f, 0f);
        txt.setLayerId("text");
        t.addTextOverlay(txt);
        return t;
    }

    static LanePlan plan(Timeline t) { return LanePlan.of(t); }

    /** Entry kinds bottom to top; the --grouped mutant regroups them the legacy way. */
    static List<String> kinds(LanePlan p) {
        List<String> composited = new ArrayList<>(), rest = new ArrayList<>(), all = new ArrayList<>();
        for (LanePlan.Entry e : p.entries()) {
            all.add(e.kind.name());
            (e.composited() ? composited : rest).add(e.kind.name());
        }
        if (mutant.equals("--viz-always-bottom")) {
            List<String> viz = new ArrayList<>(), other = new ArrayList<>();
            for (String k : all) (k.equals("VISUALIZER") ? viz : other).add(k);
            viz.addAll(other);
            return viz;
        }
        if (!mutant.equals("--grouped")) return all;
        composited.addAll(rest);
        return composited;
    }

    static boolean looksTheSame(Timeline t) {
        LanePlan p = plan(t);
        if (!mutant.equals("--rule1-only")) return p.legacyLooksTheSame();
        boolean seenRest = false;
        for (LanePlan.Entry e : p.entries()) {
            if (!e.composited()) seenRest = true;
            else if (seenRest) return false;
        }
        return true;
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}

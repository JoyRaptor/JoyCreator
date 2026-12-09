import android.net.Uri;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.FootageSpans;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.motion.MotionBlurModes;
import com.fadcam.ui.faditor.motion.MotionLayers;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.motion.ShutterKeys;
import com.fadcam.ui.faditor.motion.rest.RestFrameRule;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import java.io.File;

/**
 * STU-7 plan step 3 (owner, 11-28): an effect layer's Motion Blur card blurs each moving thing
 * beneath it with that thing's own motion; things with their own card keep theirs.
 *
 * <ul>
 *   <li>who borrows: objects below the layer in lane order and the main clips, not objects
 *       above it, not under a hidden layer;</li>
 *   <li>an own card (even Off) wins;</li>
 *   <li>the blur applies only while the layer is on the timeline;</li>
 *   <li>the nearest layer wins; Export only lends to the export, not the editor;</li>
 *   <li>the renderers' questions (FootageSpans, the picture at rest) see the borrowed blur, and
 *       filmed video takes a long trail in full (its earlier frames, STU-7 video trails);</li>
 *   <li>the layer's card round-trips through the REAL ProjectStorage and a loaded project has
 *       its borrows worked out; an old file gains no keys;</li>
 *   <li>a layer holding only Motion Blur draws nothing, so the preview's item runs skip it.</li>
 * </ul>
 *
 * Run: bash tools/jvm-harness/run-motionlayer.sh (it also plants faults that must fail this).
 */
public class MotionLayerTest {
    static int fails = 0, passes = 0;

    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    static final MotionShutter.Controls HEAVY = MotionShutter.Controls.fromPreset(MotionShutter.Preset.HEAVY);

    /** Main clip, a picture and a sprite on their own lanes, an effect layer above them. */
    static Timeline scene(AdjustmentLayer layer) {
        Timeline t = new Timeline();
        t.addClip(new Clip(Uri.parse("file:///filmed.mp4"), 10_000));
        TextOverlayItem pic = TextOverlayItem.createImage("content://test/p.png", 0.5f, 0.5f, 0.3f);
        pic.setLayerId("text");
        pic.setTimeRange(0, 10_000);
        t.addTextOverlay(pic);
        SpriteOverlayItem sprite = new SpriteOverlayItem("s1", "sheet1");
        sprite.setLayerId("sprite");
        sprite.setTimeRange(0, 10_000);
        t.addSpriteOverlay(sprite);
        layer.setLayerId("adjustment");
        t.addAdjustmentLayer(layer);
        t.getOrCreateTrackFlags("text").zIndex = 1;
        t.getOrCreateTrackFlags("sprite").zIndex = 2;
        t.getOrCreateTrackFlags("adjustment").zIndex = 9;
        return t;
    }

    static AdjustmentLayer blurLayer(long start, long duration) {
        AdjustmentLayer a = new AdjustmentLayer();
        a.setStartMs(start);
        a.setDurationMs(duration);
        MotionBlurModes.LIVE.applyTo(a);
        a.setRigidMotionShutter(HEAVY);
        return a;
    }

    public static void main(String[] args) throws Exception {
        // 1. objects beneath borrow; the layer's shutter is what they draw
        AdjustmentLayer layer = blurLayer(2_000, 4_000);
        Timeline t = scene(layer);
        TextOverlayItem pic = t.getTextOverlays().get(0);
        SpriteOverlayItem sprite = t.getSpriteOverlays().get(0);
        Clip main = t.getClip(0);
        check(!pic.blurOn(), "before resolving, nothing borrows");
        MotionLayers.resolve(t);
        check(pic.blurOn() && pic.blurInPreview(), "a picture beneath the layer blurs");
        check(sprite.blurOn(), "a sprite beneath the layer blurs");
        check(main.blurOn(), "the main clip (below every lane) blurs");
        check(!pic.isRigidMotionBlurEnabled() && !pic.hasMotionBlurCard(), "borrowing adds no card to the object");
        check(pic.blurShutterAt(3_000).angle() == HEAVY.angle() && pic.blurShutterAt(3_000).mixPercent() == 100,
                "inside the layer's time: the layer's shutter, fully mixed");

        // 2. only while the layer is on the timeline
        check(pic.blurShutterAt(1_999).mixPercent() == 0, "a frame just before the layer is sharp (Mix 0)");
        check(pic.blurShutterAt(2_000).mixPercent() == 100, "the layer's first frame blurs");
        check(pic.blurShutterAt(5_999).mixPercent() == 100, "the layer's last frame blurs");
        check(pic.blurShutterAt(6_000).mixPercent() == 0, "a frame after the layer is sharp");
        check(RestFrameRule.blursAt(pic, 3_000) && !RestFrameRule.blursAt(pic, 7_000),
                "the picture-at-rest rule sees the window");

        // 3. above the layer: nothing
        t.getOrCreateTrackFlags("text").zIndex = 20;
        MotionLayers.resolve(t);
        check(!pic.blurOn(), "a picture above the layer does not borrow");
        check(sprite.blurOn(), "the sprite still beneath does");
        t.getOrCreateTrackFlags("text").zIndex = 1;

        // 4. own card wins, even Off
        MotionBlurModes.LIVE.switched(false).applyTo(pic);
        MotionLayers.resolve(t);
        check(!pic.blurOn(), "an object whose own card is Off stays sharp under the layer");
        MotionBlurModes.LIVE.applyTo(pic);
        pic.setRigidMotionShutter(MotionShutter.Controls.fromPreset(MotionShutter.Preset.CRISP));
        MotionLayers.resolve(t);
        check(pic.blurShutterAt(3_000).angle() == MotionShutter.Controls.fromPreset(MotionShutter.Preset.CRISP).angle(),
                "an object with its own card keeps its own shutter");
        MotionBlurModes.NONE.applyTo(pic);

        // 5. hidden layer, layer card Off: nothing lent
        layer.setHidden(true);
        MotionLayers.resolve(t);
        check(!pic.blurOn() && !main.blurOn(), "a hidden layer lends nothing");
        layer.setHidden(false);
        MotionBlurModes.LIVE.switched(false).applyTo(layer);
        MotionLayers.resolve(t);
        check(!pic.blurOn(), "a layer whose card is Off lends nothing");
        MotionBlurModes.LIVE.applyTo(layer);

        // 6. Export only: exported, not drawn while editing
        MotionBlurModes.LIVE.withExportOnly(true).applyTo(layer);
        MotionLayers.resolve(t);
        check(pic.blurOn() && !pic.blurInPreview(), "an Export only layer: export blurs, the editor does not");
        Timeline editorCopy = scene(blurLayer(2_000, 4_000));
        MotionBlurModes.LIVE.withExportOnly(true).applyTo(editorCopy.getAdjustmentLayers().get(0));
        MotionLayers.resolve(editorCopy);
        RestFrameRule.forEditor(editorCopy, null);
        check(!editorCopy.getTextOverlays().get(0).blurOn(), "the frame at rest leaves an Export only layer's objects sharp");
        Timeline peekCopy = scene(blurLayer(2_000, 4_000));
        AdjustmentLayer peekLayer = peekCopy.getAdjustmentLayers().get(0);
        MotionBlurModes.LIVE.withExportOnly(true).applyTo(peekLayer);
        RestFrameRule.forEditor(peekCopy, peekLayer.getId());
        check(peekCopy.getTextOverlays().get(0).blurOn(), "holding the layer's icon shows its blur in the frame at rest");
        // an object's own Export only card does not fall back to the layer while editing
        Timeline ownCopy = scene(blurLayer(2_000, 4_000));
        MotionBlurModes.LIVE.withExportOnly(true).applyTo(ownCopy.getTextOverlays().get(0));
        RestFrameRule.forEditor(ownCopy, null);
        check(!ownCopy.getTextOverlays().get(0).blurOn(),
                "an object's own Export only card stays sharp at rest instead of borrowing");
        MotionBlurModes.LIVE.applyTo(layer);

        // 7. the nearest layer wins; two layers at different times each reach what they cover
        AdjustmentLayer upper = blurLayer(0, 0);   // open-ended, the whole project
        upper.setRigidMotionShutter(MotionShutter.Controls.fromPreset(MotionShutter.Preset.CRISP));
        upper.setLayerId("adjustment-top");
        t.addAdjustmentLayer(upper);
        t.getOrCreateTrackFlags("adjustment-top").zIndex = 30;
        MotionLayers.resolve(t);
        check(pic.getMotionBorrow() != null && layer.getId().equals(pic.getMotionBorrow().layerId()),
                "the nearer layer above wins");
        t.removeAdjustmentLayer(upper);

        // 8. filmed video: the renderers' own rule sees the borrow; a long trail reaches it as one frame
        Timeline film = scene(blurLayer(0, 0));
        Clip filmed = film.getClip(0);
        check(!FootageSpans.eligible(filmed), "with no layer resolved the footage is sharp");
        MotionLayers.resolve(film);
        check(FootageSpans.eligible(filmed), "filmed video under the layer blurs (FootageSpans)");
        AdjustmentLayer streak = film.getAdjustmentLayers().get(0);
        streak.setRigidMotionShutter(new MotionShutter.Controls(1440, MotionShutter.Timing.TRAILING, 0, 100));
        streak.setRigidMotionShutterKeys(ShutterKeys.EMPTY.withShutterKey(500,
                new MotionShutter.Controls(1440, MotionShutter.Timing.TRAILING, 0, 100)));
        MotionLayers.resolve(film);
        // STU-7 video trails: filmed video takes the layer's full trail from its real earlier frames.
        check(filmed.blurShutter().angle() == 1440 && filmed.blurKeys().maxAngle(filmed.blurShutter()) == 1440
                && FootageSpans.eligible(filmed), "a layer's long trail reaches filmed video in full");
        Clip ownTrail = scene(blurLayer(0, 0)).getClip(0);
        ownTrail.setRigidMotionBlurEnabled(true);
        ownTrail.setRigidMotionShutter(new MotionShutter.Controls(2880, MotionShutter.Timing.TRAILING, 0, 100));
        check(FootageSpans.eligible(ownTrail), "a clip's own eight-frame trail blurs its footage, not sharp");
        check(film.getTextOverlays().get(0).blurShutter().angle() == 1440, "pictures under it keep the full trail");

        // 9. saved and loaded through the real ProjectStorage
        final File root = new File(System.getProperty("java.io.tmpdir"), "motionlayer-test");
        root.mkdirs();
        ProjectStorage ps = new ProjectStorage(new android.content.Context() {
            @Override public java.io.File getFilesDir() { return root; }
        });
        FaditorProject p = new FaditorProject("Layer blur");
        AdjustmentLayer saved = blurLayer(2_000, 4_000);
        saved.setRigidMotionShutterKeys(ShutterKeys.EMPTY.withMixKey(3_000, HEAVY.withMix(40)));
        Timeline pt = scene(saved);
        for (var c : pt.getClips()) p.getTimeline().addClip(c);
        p.getTimeline().addTextOverlay(pt.getTextOverlays().get(0));
        p.getTimeline().addSpriteOverlay(pt.getSpriteOverlays().get(0));
        p.getTimeline().addAdjustmentLayer(saved);
        p.getTimeline().getOrCreateTrackFlags("text").zIndex = 1;
        p.getTimeline().getOrCreateTrackFlags("sprite").zIndex = 2;
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 9;
        String json = ps.toJson(p);
        Timeline back = ps.fromJson(json).getTimeline();
        AdjustmentLayer layerBack = back.getAdjustmentLayers().get(0);
        check(layerBack.isRigidMotionBlurEnabled() && layerBack.getRigidMotionShutter().equals(HEAVY)
                && layerBack.getRigidMotionShutterKeys().equals(saved.getRigidMotionShutterKeys()),
                "the layer's card (shutter and keys) round-trips");
        check(back.getTextOverlays().get(0).blurOn(), "a loaded project has its borrows worked out (export, undo)");
        check(!json.contains("motionBorrow"), "the borrowed blur is never saved");
        FaditorProject plain = new FaditorProject("Plain");
        AdjustmentLayer grade = new AdjustmentLayer();
        grade.setLayerId("adjustment");
        plain.getTimeline().addAdjustmentLayer(grade);
        String plainJson = ps.toJson(plain);
        check(!plainJson.contains("rigidMotion") && !plainJson.contains("motionBlur"),
                "an effect layer without the card writes no new keys");
        MotionBlurModes.LIVE.switched(false).applyTo(saved);
        Timeline offBack = ps.fromJson(ps.toJson(p)).getTimeline();
        check(offBack.getAdjustmentLayers().get(0).isMotionBlurOff()
                && !offBack.getTextOverlays().get(0).blurOn(), "an Off layer card round-trips and lends nothing");

        // 10. a layer holding only Motion Blur draws nothing: the preview runs skip it
        var plan = com.fadcam.ui.faditor.compositor.lane.LanePlan.of(scene(blurLayer(0, 0)));
        boolean skipped = false;
        for (var e : plan.entries()) {
            if (e.kind == com.fadcam.ui.faditor.compositor.lane.LanePlan.Kind.ADJUSTMENT) {
                skipped = MotionLayers.drawsNothing(e.item);
            }
        }
        check(skipped, "a Motion-Blur-only layer draws nothing itself");

        // 11. copies carry the borrow (the preview reads snapshot copies)
        MotionLayers.resolve(t);
        check(pic.copyWithNewId("pc").blurOn() && new Clip(main).blurOn(), "copies keep the borrowed blur");
        AdjustmentLayer layerCopy = layer.copy();
        check(layerCopy.isRigidMotionBlurEnabled() && layerCopy.getRigidMotionShutter().equals(layer.getRigidMotionShutter()),
                "a copied layer keeps its card");

        // 12. the drawing code asks the blur an object gets (its own card or a layer's), never its
        // own card alone. 12-05: GlImageOverlayEffect's frame cadence asked the own card, so an
        // export left pictures under a blurring layer sharp (emulator MotionLayerBlurTest).
        StringBuilder ownCardReads = new StringBuilder();
        for (String dir : new String[]{"app/src/main/java/com/fadcam/ui/faditor/export",
                "app/src/main/java/com/fadcam/ui/faditor/compositor"}) {
            try (var files = java.nio.file.Files.walk(java.nio.file.Paths.get(dir))) {
                for (var f : (Iterable<java.nio.file.Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                    int n = 0;
                    // A planted fault lives in a copy of the source: read that copy where it exists.
                    String planted = System.getProperty("motionlayer.faultsrc");
                    var read = f;
                    if (planted != null) {
                        var copy = java.nio.file.Paths.get(planted).resolve(
                                java.nio.file.Paths.get("app/src/main/java").relativize(f));
                        if (java.nio.file.Files.exists(copy)) read = copy;
                    }
                    for (String line : java.nio.file.Files.readAllLines(read)) {
                        n++;
                        String code = line.trim();
                        if (code.startsWith("*") || code.startsWith("//")) continue;
                        if (code.matches(".*(isRigidMotionBlurEnabled|isMotionBlurInPreview|hasMotionBlurCard"
                                + "|getRigidMotionShutter|getRigidMotionShutterKeys)\\b(?!\\s*\\().*")
                                || code.matches(".*\\.(isRigidMotionBlurEnabled|isMotionBlurInPreview|hasMotionBlurCard"
                                + "|getRigidMotionShutter|getRigidMotionShutterKeys)\\(\\).*")) {
                            ownCardReads.append(' ').append(f.getFileName()).append(':').append(n);
                        }
                    }
                }
            }
        }
        check(ownCardReads.length() == 0, "export and preview drawing never read an object's own card alone"
                + (ownCardReads.length() == 0 ? "" : " (found" + ownCardReads + ")"));

        System.out.println("MotionLayerTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}

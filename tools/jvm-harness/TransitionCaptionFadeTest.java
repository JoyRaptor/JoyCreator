import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.model.TransitionCaptionFade;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * STU-5g (orchestrator decided 12-16; owner can change): while clips overlap at a transition, the outgoing clip's
 * captions fade out across the blend and end with the clip (the default), or end at the cut. One rule
 * (TransitionCaptionFade); the GL preview, the Canvas preview and the export each ask it on the editor clock, and the
 * choice is saved with the project and set from the transitions drawer in one undo step.
 */
public class TransitionCaptionFadeTest {
    static int passed, failed;

    static void check(boolean ok, String n) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-4f; }

    static String src(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), "UTF-8").replace("\r\n", "\n");
    }

    public static void main(String[] a) throws Exception {
        // The rule on plain numbers: a 400 ms blend ending with the clip at 1900
        check(near(TransitionCaptionFade.alpha(400, 1900, 1000, false), 1f), "before the cut: full");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1499, false), 1f), "just before the cut: full");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1500, false), 1f), "at the cut: full, the fade starts");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1700, false), 0.5f), "half way through the blend: half");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1800, false), 0.25f), "three quarters through: a quarter");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1900, false), 0f), "at the clip's end: gone");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1500, true), 0f), "end at the cut: gone at the cut");
        check(near(TransitionCaptionFade.alpha(400, 1900, 1499, true), 1f), "end at the cut: full just before it");
        check(near(TransitionCaptionFade.alpha(0, 1900, 1899, true), 1f), "no transition: always full");
        float last = 2f;
        boolean falls = true;
        for (long t = 1500; t <= 1900; t += 10) {
            float v = TransitionCaptionFade.alpha(400, 1900, t, false);
            if (v > last + 1e-6f || v < 0f || v > 1f) falls = false;
            last = v;
        }
        check(falls, "the fade only falls, inside 0..1");

        // On a timeline: two clips of 1900 ms with a 400 ms dissolve
        for (boolean overlap : new boolean[]{true, false}) {
            Timeline tl = new Timeline();
            tl.setClipsOverlapAtTransitions(overlap);
            tl.addClip(clip(1900));
            tl.addClip(clip(1900));
            tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 0));
            TimeMap m = TimeMap.of(tl);
            if (overlap) {
                check(m.clipEditorEndMs(0) == 1900 && m.clipEditorStartMs(1) == 1500,
                        "overlap: clip 0 ends at 1900, clip 1 starts at the cut (" + m.clipEditorEndMs(0) + ", " + m.clipEditorStartMs(1) + ")");
                check(near(TransitionCaptionFade.alpha(tl, m, 0, 1800), 0.25f), "overlap, fade: a quarter at 1800");
                check(near(TransitionCaptionFade.alpha(tl, m, 1, 1800), 1f), "the incoming clip's captions are untouched");
                tl.setCaptionsEndAtCut(true);
                check(near(TransitionCaptionFade.alpha(tl, m, 0, 1800), 0f), "overlap, end at the cut: gone at 1800");
                check(near(TransitionCaptionFade.alpha(tl, m, 0, 1400), 1f), "overlap, end at the cut: full at 1400");
            } else {
                tl.setCaptionsEndAtCut(true);
                check(near(TransitionCaptionFade.alpha(tl, m, 0, 1800), 1f), "end to end: the choice changes nothing");
            }
            check(TransitionCaptionFade.indexOf(tl, tl.getClip(1)) == 1, "indexOf finds the clip");
        }
        check(!new Timeline().isCaptionsEndAtCut(), "a new timeline fades (the default)");

        // Every path asks the rule
        String root = "app/src/main/java/com/fadcam/ui/faditor/";
        String fx = src(root + "compositor/FxLivePreviewController.java");
        check(fx.contains("TransitionCaptionFade.alpha(\n                timeline, TimeMap.of(timeline), capIndex, playheadMs)")
                && fx.contains("cx, cy, halfW, halfH, 0f, capAlpha,"), "GL preview: the caption quads carry the rule's alpha");
        check(fx.contains("TimeMap m = TimeMap.of(tl);"), "GL preview: clipAt still reads TimeMap (OverlapClockTest step 8)");
        String view = src(root + "transcript/CaptionOverlayView.java");
        check(view.contains("frameFade = fadeFactorAt(spanLocalMs) * transitionFade;"),
                "Canvas preview: the transition fade multiplies the frame's fade (not the View's alpha)");
        String ed = src(root + "FaditorEditorActivity.java");
        int tick = ed.indexOf("float capFade = captionTransitionFade(phClip, absoluteMs);");
        check(tick > 0 && ed.indexOf("v.setTransitionFade(capFade);", tick) > tick,
                "Canvas preview: the playhead tick sets the fade on every caption view, at editor time");
        check(ed.contains("captionOverlay.setTransitionFade(captionTransitionFade(phClip, absoluteMs));"),
                "Canvas preview: the single caption view too");
        check(ed.contains("float capFade = captionTransitionFade(ph, absoluteMs);"),
                "Canvas preview: the paused seed sets it too");
        String rend = src(root + "export/CaptionExportRenderer.java");
        int fade = rend.indexOf("float fade = fadeFactorAt(spanLocalMs) * transitionFade;");
        check(fade > 0 && rend.indexOf("String sig =", fade) > fade,
                "export: the renderer folds it into the fade before its same-pixels check");
        String ov = src(root + "export/CompositeExportOverlay.java");
        check(ov.contains("captionFadeClipEndMs, clipTimelineStartMs + clipLocalMs + editorTimeOffsetMs, captionFadeEndAtCut)"),
                "export: asked on the editor clock, not the piece-local one");
        check(ov.contains("slot.renderer.setTransitionFade(transitionFade);\n                Bitmap captionBmp = slot.renderer.render(sourceMs, clipLocalMs);"),
                "export: every clip caption renderer gets it before it renders");
        String em = src(root + "export/ExportManager.java");
        int sites = 0;
        for (int i = em.indexOf("setCaptionTransitionRule("); i >= 0; i = em.indexOf("setCaptionTransitionRule(", i + 1)) sites++;
        check(sites == 2, "export: both caption passes (lane and classic) take the rule (" + sites + ")");
        String ps = src(root + "project/ProjectStorage.java");
        check(ps.contains("if (src.getTimeline().isCaptionsEndAtCut()) timelineJson.addProperty(\"captionsEndAtCut\", true);")
                && ps.contains("project.getTimeline().setCaptionsEndAtCut(hasValue(tl, \"captionsEndAtCut\")"),
                "saved with the project (absent = fade), so the export process and undo keep it");
        check(ed.contains("undoManager.recordSnapshotStep(getString(R.string.studio_transition_captions_title), before);"),
                "the drawer's choice is one undo step");
        String lay = src("app/src/main/res/layout/activity_faditor_editor.xml");
        int panel = lay.indexOf("android:id=\"@+id/transition_panel\"");
        int chip = lay.indexOf("android:id=\"@+id/transition_panel_captions\"");
        check(panel > 0 && chip > panel && chip < lay.indexOf("android:id=\"@+id/transition_panel_close\""),
                "the choice sits in the transitions drawer's header");
        check(ed.contains("TooltipCompat.setTooltipText(chip, tip);"), "the choice has a hover label");

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** A full phone, Copy with anything selected, and going back to the original files: nothing is lost and one Undo is one Undo. */
@RunWith(AndroidJUnit4.class)
public final class StudioSaveAndCopyTest {
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private FaditorProject p;
    private String name;
    private int shots;
    private final List<String> wrong = new ArrayList<>();

    /** Nothing can be written for a while: the person is told, and once there is room it is saved without another touch. */
    @Test public void aFullPhone() throws Exception {
        try (ActivityScenario<FaditorEditorActivity> sc = film("full")) {
            onMain(() -> invoke(a, "saveProjectNow", new Class<?>[0]));
            Thread.sleep(1500);
            File inTheWay = new File(new ProjectStorage(MotionEmu.ins().getTargetContext()).projectDir(p.getId()), "project.json.tmp/x");
            assertTrue(inTheWay.mkdirs());
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 2));
            onMain(() -> invoke(a, "duplicateSelectedSegment", new Class<?>[0]));
            Thread.sleep(1500);
            shot("not-saved");
            Map<String, String> now = StudioMessyFilmTest.state(a);
            check("the change is not in the file yet", !StudioMessyFilmTest.differ(now, StudioMessyFilmTest.saved(p.getId())).isEmpty(), "it is");
            assertTrue(inTheWay.delete() && inTheWay.getParentFile().delete());
            Thread.sleep(12_000);
            shot("saved");
            List<String> off = StudioMessyFilmTest.differ(now, StudioMessyFilmTest.saved(p.getId()));
            check("with room again it saves by itself", off.isEmpty(), StudioMessyFilmTest.few(off));
        }
        done();
    }

    /** Copy means what is selected, never the film clip that happens to be under it. */
    @Test public void copies() throws Exception {
        try (ActivityScenario<FaditorEditorActivity> sc = film("copy")) {
            AudioClip music = StudioSoundOnlyTest.clip(a, "music");
            copy("a sound", music.getId());
            WaveformOverlayInstance bars = new WaveformOverlayInstance("bars");
            bars.setTimeRange(1000, 5000);
            onMain(() -> { timeline(a).addWaveformOverlay(bars); invoke(a, "syncTimelineOverlays", new Class<?>[0]); });
            Thread.sleep(500);
            copy("a visualizer", bars.getId());

            // Two titles, one following the other: the new pair is a pair of its own.
            List<TextOverlayItem> two = new ArrayList<>(timeline(a).getTextOverlays().subList(0, 2));
            Map<String, String> was = StudioMessyFilmTest.state(a);
            int steps = undos();
            onMain(() -> {
                t.picked().setPicking(true);
                t.picked().replaceAll(new LinkedHashSet<>(Arrays.asList(two.get(0).getId(), two.get(1).getId())));
                invoke(a, "duplicateSelectedSegment", new Class<?>[0]);
            });
            Thread.sleep(900);
            List<TextOverlayItem> all = timeline(a).getTextOverlays(), added = new ArrayList<>();
            for (TextOverlayItem o : all) if (all.indexOf(o) >= 5) added.add(o);
            check("two titles: copied", added.size() == 2, added.size() + " more");
            if (added.size() == 2) {
                TextOverlayItem lead = "ONE".equals(added.get(0).getText()) ? added.get(0) : added.get(1), other = lead == added.get(0) ? added.get(1) : added.get(0);
                check("two titles: the copy follows the copy", other.getSpaceLink() != null && other.getSpaceLink().parentId.equals(lead.getId()) && other.getSpaceLink().parentRef == lead,
                        "" + (other.getSpaceLink() == null ? null : other.getSpaceLink().parentId.equals(two.get(0).getId()) ? "the first original" : "something else"));
            }
            shot("two-titles");
            back("two titles", was, steps);

            // A film clip, with blends before and after it: titles stay with their clips, which move along by the copy's length.
            onMain(() -> { t.picked().clear(); t.picked().setPicking(false); t.selectLayerItemById(null); invoke(a, "selectSegment", new Class<?>[]{int.class}, 2); });
            Thread.sleep(500);
            was = StudioMessyFilmTest.state(a);
            steps = undos();
            long[] from = new long[5];
            for (int i = 0; i < 5; i++) from[i] = timeline(a).getClipStartMs(i + 3);
            TextOverlayItem four = null;
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if ("FOUR".equals(o.getText())) four = o;
            long at = four.getStartMs() - timeline(a).getClipStartMs(clipOf(four));
            onMain(() -> invoke(a, "duplicateSelectedSegment", new Class<?>[0]));
            Thread.sleep(1500);
            check("a film clip: copied", timeline(a).getClipCount() == 9, "" + timeline(a).getClipCount());
            check("a film clip: a title further on is where it was on its clip", four.getStartMs() - timeline(a).getClipStartMs(clipOf(four)) == at,
                    four.getStartMs() - timeline(a).getClipStartMs(clipOf(four)) + ", was " + at);
            shot("film-clip");
            back("a film clip", was, steps);
        }
        done();
    }

    /** Original files again: what was not saved yet is kept, and an Undo pressed afterwards is of the film on screen. */
    @Test public void originalFilesAgain() throws Exception {
        try (ActivityScenario<FaditorEditorActivity> sc = film("files")) {
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 2));
            onMain(() -> invoke(a, "duplicateSelectedSegment", new Class<?>[0]));
            Thread.sleep(1500);
            File sidecar = new File(new ProjectStorage(MotionEmu.ins().getTargetContext()).projectDir(p.getId()), ".consolidate_undo.json");
            try (FileOutputStream out = new FileOutputStream(sidecar)) { out.write("{\"content://nowhere\":\"file:///nowhere\"}".getBytes()); }
            onMain(() -> timeline(a).getTextOverlays().get(0).setText("CHANGED"));
            onMain(() -> invoke(a, "doConsolidateRevert", new Class<?>[0]));
            Thread.sleep(1500);
            check("the last change is still there", "CHANGED".equals(timeline(a).getTextOverlays().get(0).getText()), timeline(a).getTextOverlays().get(0).getText());
            Map<String, String> now = StudioMessyFilmTest.state(a);
            int steps = undos();
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            List<String> changed = StudioMessyFilmTest.differ(now, StudioMessyFilmTest.state(a));
            check("Undo says it did something only when it did", (undos() < steps) == !changed.isEmpty(), steps + " to " + undos() + " steps, " + StudioMessyFilmTest.few(changed));
            shot("after-undo");
        }
        done();
    }

    private void copy(String what, String id) throws Exception {
        onMain(() -> { t.picked().clear(); t.picked().setPicking(false); t.selectLayerItemById(id); });
        Thread.sleep(500);
        Map<String, String> was = StudioMessyFilmTest.state(a);
        int film = timeline(a).getClipCount(), sounds = timeline(a).getAudioClips().size(), steps = undos();
        onMain(() -> invoke(a, "duplicateSelectedSegment", new Class<?>[0]));
        Thread.sleep(1200);
        shot(what.replace(' ', '-'));
        check(what + ": no film clip is copied", timeline(a).getClipCount() == film, timeline(a).getClipCount() - film + " more");
        boolean sound = what.contains("sound");
        List<AudioClip> now = timeline(a).getAudioClips();
        check(what + (sound ? ": it is copied" : ": no sound either"), now.size() == sounds + (sound ? 1 : 0), now.size() - sounds + " more");
        if (sound && now.size() > sounds) {
            AudioClip was1 = StudioSoundOnlyTest.clip(a, "music"), added = now.get(now.size() - 1);
            check(what + ": the copy comes after it", added.getOffsetMs() == was1.getEndOnTimelineMs(), added.getOffsetMs() + ", should be " + was1.getEndOnTimelineMs());
        }
        back(what, was, steps);
    }

    /** One step or none, and Undo, Redo and Undo again are exact. */
    private void back(String what, Map<String, String> was, int steps) throws Exception {
        Map<String, String> with = StudioMessyFilmTest.state(a);
        boolean any = !StudioMessyFilmTest.differ(was, with).isEmpty();
        check(what + ": one step for one change", undos() - steps == (any ? 1 : 0), "" + (undos() - steps));
        if (undos() == steps) return;
        for (String way : new String[]{"performUndo", "performRedo", "performUndo"}) {
            onMain(() -> invoke(a, way, new Class<?>[0]));
            Thread.sleep(900);
            List<String> left = StudioMessyFilmTest.differ("performRedo".equals(way) ? with : was, StudioMessyFilmTest.state(a));
            check(what + ": " + way, left.isEmpty(), StudioMessyFilmTest.few(left));
        }
    }

    private int clipOf(TextOverlayItem o) {
        for (int i = 0; i < timeline(a).getClipCount(); i++) if (timeline(a).getClip(i).getId().equals(o.getHostClipId())) return i;
        throw new AssertionError(o.getText() + " belongs to no clip");
    }

    private ActivityScenario<FaditorEditorActivity> film(String called) throws Exception {
        name = called;
        p = StudioMessyFilmTest.film(true, false);
        ActivityScenario<FaditorEditorActivity> sc = open(p);
        a = activity(sc);
        Thread.sleep(6000);
        t = (EditorTimelineView) field(a, "editorTimeline");
        return sc;
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (!ok) wrong.add(what + " [" + got + "]");
    }

    private void done() {
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(java.util.Locale.US, "%s-%02d-%s", name, ++shots, what));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }
}

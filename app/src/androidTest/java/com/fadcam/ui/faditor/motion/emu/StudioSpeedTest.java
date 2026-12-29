package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.net.Uri;

import androidx.fragment.app.FragmentManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.SpeedSliderBottomSheet;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A clip's speed changed with the Speed sheet, dragged past every speed on the way as a finger does: one Undo step for the
 * visit; whatever starts over the clip still starts on the same moment of its footage; nothing lies on anything else in a
 * lane; Undo and Redo are exact; what is saved is what there is. Then the sped clip is cut, trimmed and copied.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSpeedTest {
    private static final int SLOWED = 5;     // eight seconds at half speed, with most of the layers over it

    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private String name;
    private final List<String> wrong = new ArrayList<>();

    private final List<String> made = new ArrayList<>();

    /** The TEST films go to the app's Trash: this runs on a real phone too. */
    @org.junit.After public void removeFilms() {
        com.fadcam.ui.faditor.project.ProjectStorage storage =
                new com.fadcam.ui.faditor.project.ProjectStorage(MotionEmu.ins().getTargetContext());
        for (String id : made) storage.delete(id);
    }

    @Test public void veryFast() throws Exception { film("10x", false, new float[]{0.6f, 1f, 2.5f, 4.4f, 7f, 10f}); }
    @Test public void verySlow() throws Exception { film("quarter", false, new float[]{2f, 6f, 1f, 0.5f, 0.3f, 0.25f}); }
    @Test public void clipsOverlapping() throws Exception { film("overlap", true, new float[]{1f, 3.35f}); }

    private void film(String called, boolean overlap, float[] passes) throws Exception {
        name = called;
        FaditorProject p = StudioMessyFilmTest.film(overlap, false);
        made.add(p.getId());
        Timeline tl = p.getTimeline();
        long s = tl.getClipStartMs(SLOWED);
        TextOverlayItem six = new TextOverlayItem("SIX", 0xFFFFFFFF, 0.5f, 0.5f, 0.07f, 0f);
        six.setTimeRange(s + 5000, s + 7000);
        six.setLayerId("L1");
        tl.addTextOverlay(six);
        tl.attachOverlayToHostUnderStart(six);
        AdjustmentLayer glow = new AdjustmentLayer();
        glow.setLayerId("late");
        glow.setStartMs(s + 6000);
        glow.setDurationMs(1000);
        glow.getFx().add("invert");
        tl.addAdjustmentLayer(glow);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            String id = timeline(a).getClip(SLOWED).getId();
            for (float to : new float[]{passes[passes.length - 1], 1f}) {
                float[] way = passes.clone();
                way[way.length - 1] = to;
                Map<String, String> before = state();
                Map<String, long[]> moments = moments();
                int steps = undos();
                speed(a, id, way);
                Thread.sleep(1500);
                String what = "to " + to + "x";
                same(what + ": one step", 1, undos() - steps);
                check(what + ": it is " + to, clip(id).getSpeedMultiplier() == to, "" + clip(id).getSpeedMultiplier());
                onTheirMoments(what, moments);
                apart(what);
                StudioSoundOnlyTest.shot(p, name + "-" + to);
                there(what, before);
            }
            speed(a, id, passes);
            Thread.sleep(1500);
            // there and back in one visit is nothing at all
            Map<String, String> before = state();
            int steps = undos();
            speed(a, id, new float[]{1f, 5f, passes[passes.length - 1]});
            Thread.sleep(1000);
            same("there and back: no step", 0, undos() - steps);
            alike("there and back", before, state());
            edits(id);
            leave(sc, id, p.getId());
        }
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    /** Cut, trimmed at both ends and copied at its new speed: one step each, and exact both ways. */
    private void edits(String id) throws Exception {
        String[] what = {"cut", "copy", "trim its end", "trim its start"};
        for (int k = 0; k < what.length; k++) {
            Map<String, String> before = state();
            int steps = undos(), i = k, was = timeline(a).getClipCount();
            long len = clip(id).getTrimmedDurationMs(), film = timeline(a).getVideoTrackDurationMs();
            onMain(() -> {
                Timeline tl = timeline(a);
                int at = tl.indexOfClip(clip(id));
                t.selectLayerItemById(null);
                invoke(a, "selectSegment", new Class<?>[]{int.class}, at);
                invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, tl.getClipStartMs(at) + len / 2);
                com.fadcam.ui.faditor.timeline.TimelineAccess.Host hand = StudioMessyFilmTest.hand(a);
                if (i == 0) hand.split(id);
                else if (i == 1) invoke(a, "duplicateSelectedSegment", new Class<?>[0]);
                else hand.trim(id, i == 3, i == 3 ? 1 : -1, (ms, others, along) -> { });
            });
            Thread.sleep(1200);
            String did = name + ", sped, " + what[i];
            same(did + ": one step", 1, undos() - steps);
            Timeline tl = timeline(a);
            if (i < 2) same(did + ": one clip more", was + 1, tl.getClipCount());
            if (i == 0) near(did + ": the film is as long", film, tl.getVideoTrackDurationMs(), 1);
            if (i == 1) near(did + ": the film is one clip longer", film + len, tl.getVideoTrackDurationMs(), 1);
            apart(did);
            there(did, before);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(700);
        }
    }

    /** Home is pressed with the sheet still open and the slider moved: what is saved has its Undo. */
    private void leave(ActivityScenario<FaditorEditorActivity> sc, String id, String project) throws Exception {
        Map<String, String> before = state();
        int steps = undos();
        SpeedSliderBottomSheet[] sheet = new SpeedSliderBottomSheet[1];
        onMain(() -> { sheet[0] = sheet(a, id); tick(sheet[0], 1.5f); tick(sheet[0], 2f); });
        Thread.sleep(500);
        MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        Thread.sleep(3000);
        alike("left with the sheet open: saved as it is", state(), StudioMessyFilmTest.saved(project));
        same("left with the sheet open: one step", 1, undos() - steps);
        MotionEmu.ins().getTargetContext().startActivity(new android.content.Intent(MotionEmu.ins().getTargetContext(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        Thread.sleep(3500);
        onMain(() -> { if (sheet[0].isAdded()) sheet[0].dismissAllowingStateLoss(); });
        Thread.sleep(1000);
        same("back again, sheet closed: still one step", 1, undos() - steps);
        there("left with the sheet open", before);
    }

    /** A clip made shorter brings the title and the sound after it onto longer ones that stayed: each gets its own lane. */
    @Test public void whatMeetsGetsALane() throws Exception {
        name = "meet";
        FaditorProject p = StudioMessyFilmTest.film(false, false);
        made.add(p.getId());
        Timeline tl = p.getTimeline();
        long cut = tl.getClipStartMs(SLOWED + 1);
        for (int i = 0; i < 2; i++) {
            TextOverlayItem x = new TextOverlayItem(i == 0 ? "LONG" : "AFTER", 0xFFFFFFFF, 0.5f, 0.5f, 0.07f, 0f);
            x.setTimeRange(i == 0 ? cut - 1500 : cut + 100, i == 0 ? cut + 100 : cut + 1200);
            x.setLayerId("meet");
            tl.addTextOverlay(x);
            tl.attachOverlayToHostUnderStart(x);
            AudioClip s = new AudioClip(tl.getAudioClips().get(0).getSourceUri(), 1600);
            s.setOffsetMs(x.getStartMs());
            s.setLayerId("audio-meet");
            tl.addAudioClip(s, false);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            Thread.sleep(1000);
            apart("before");
            String id = timeline(a).getClip(SLOWED).getId();
            Map<String, String> before = state();
            int steps = undos();
            long film = timeline(a).getVideoTrackDurationMs();
            onMain(() -> StudioMessyFilmTest.hand(a).trim(id, false, -1, (ms, others, along) -> { }));
            Thread.sleep(1500);
            check("shorter", timeline(a).getVideoTrackDurationMs() < film - 200, film + " to " + timeline(a).getVideoTrackDurationMs());
            same("trimmed: one step", 1, undos() - steps);
            apart("trimmed");
            there("trimmed", before);
        }
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    /** A screen recording and its webcam, linked: they stay the same length whichever of the two is sped. */
    @Test public void aLinkedPair() throws Exception {
        name = "pair";
        FaditorProject p = StudioMessyFilmTest.film(false, false);
        made.add(p.getId());
        Clip screen = p.getTimeline().getClip(SLOWED), cam = new Clip(screen.getSourceUri(), 6000);
        cam.setInPointMs(screen.getInPointMs());
        cam.setOutPointMs(screen.getOutPointMs());
        cam.setSpeedMultiplier(screen.getSpeedMultiplier());
        cam.setLayerId(p.getTimeline().createLayerTrack(com.fadcam.ui.faditor.layers.TrackKind.LAYER, "Webcam"));
        cam.setOverlayStartMs(p.getTimeline().getClipStartMs(SLOWED));
        p.getTimeline().addOverlayClip(cam);
        Timeline.linkClips(screen, cam);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            for (String id : new String[]{screen.getId(), cam.getId()}) {
                Map<String, String> before = state();
                int steps = undos();
                speed(a, id, new float[]{1f, 3f, id.equals(cam.getId()) ? 1.25f : 4f});
                Thread.sleep(1500);
                String what = id.equals(cam.getId()) ? "the webcam sped" : "the screen sped";
                Clip x = timeline(a).findClipById(screen.getId()), y = timeline(a).findClipById(cam.getId());
                near(what + ": both as long", x.getTrimmedDurationMs(), y.getTrimmedDurationMs(), 1);
                same(what + ": one step", 1, undos() - steps);
                there(what, before);
            }
        }
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    // ── the sheet ────────────────────────────────────────────────────────

    /** The Speed sheet on this clip, its slider passing these speeds, then closed. */
    static void speed(FaditorEditorActivity a, String id, float[] passes) {
        onMain(() -> speedNow(a, id, passes));
    }

    static void speedNow(FaditorEditorActivity a, String id, float[] passes) {
        SpeedSliderBottomSheet s = sheet(a, id);
        for (float v : passes) tick(s, v);
        s.dismiss();
    }

    private static SpeedSliderBottomSheet sheet(FaditorEditorActivity a, String id) {
        Timeline tl = timeline(a);
        EditorTimelineView t = (EditorTimelineView) field(a, "editorTimeline");
        int at = -1;
        for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(id)) at = i;
        t.selectLayerItemById(at >= 0 ? null : id);
        if (at >= 0) invoke(a, "selectSegment", new Class<?>[]{int.class}, at);
        invoke(a, "showSpeedSlider", new Class<?>[0]);
        FragmentManager fm = a.getSupportFragmentManager();
        fm.executePendingTransactions();
        return (SpeedSliderBottomSheet) fm.findFragmentByTag("speed_slider");
    }

    private static void tick(SpeedSliderBottomSheet s, float v) {
        ((SpeedSliderBottomSheet.Callback) field(s, "callback")).onSpeedChanged(v);
    }

    // ── checks ───────────────────────────────────────────────────────────

    /** For everything that starts over a film clip: which clip, and which moment of its footage. */
    private Map<String, long[]> moments() {
        Map<String, long[]> out = new LinkedHashMap<>();
        onMain(() -> {
            Timeline tl = timeline(a);
            Map<String, Long> at = new LinkedHashMap<>();
            for (TextOverlayItem o : tl.getTextOverlays()) at.put("title " + o.getText(), o.getStartMs());
            for (Clip c : tl.getOverlayClips()) at.put("layer " + c.getId().substring(0, 4), c.getOverlayStartMs());
            for (AdjustmentLayer l : tl.getAdjustmentLayers()) at.put("effect " + l.getId().substring(0, 4), l.getStartMs());
            for (AudioClip c : tl.getAudioClips()) if (!c.isFreeOfFilm()) at.put("sound " + c.getLabel(), c.getOffsetMs());
            for (Map.Entry<String, Long> e : at.entrySet()) {
                for (int i = tl.getClipCount() - 1; i >= 0; i--) {
                    long in = e.getValue() - tl.getClipStartMs(i);
                    if (in < 0) continue;
                    float v = tl.getClip(i).getSpeedMultiplier();
                    out.put(e.getKey(), new long[]{i, Math.round(in * (double) v), in, Float.floatToIntBits(v)});
                    break;
                }
            }
        });
        return out;
    }

    private void onTheirMoments(String what, Map<String, long[]> was) {
        Map<String, long[]> now = moments();
        for (Map.Entry<String, long[]> e : was.entrySet()) {
            long[] x = e.getValue(), y = now.get(e.getKey());
            double off = y == null ? 9999 : Math.abs(x[1] - y[1]) / (double) Float.intBitsToFloat((int) y[3]);
            check(what + ": " + e.getKey() + " is on its moment", y != null && x[0] == y[0] && off <= 2,
                    "clip " + x[0] + " footage " + x[1] + " -> " + (y == null ? "gone" : "clip " + y[0] + " footage " + y[1]));
        }
    }

    private void apart(String what) {
        List<String> bad = new ArrayList<>();
        onMain(() -> {
            Timeline tl = timeline(a);
            long total = tl.getTotalDurationMs();
            for (List<Track> band : java.util.Arrays.asList(tl.getLayers(), tl.getAudioTracks())) {
                for (Track k : band) {
                    List<TimedItem> in = k.getItems();
                    for (int i = 0; i < in.size(); i++) {
                        for (int j = i + 1; j < in.size(); j++) {
                            long xs = in.get(i).getTimelineStartMs(), ys = in.get(j).getTimelineStartMs();
                            long xe = xs + in.get(i).getDisplayDurationMs(total), ye = ys + in.get(j).getDisplayDurationMs(total);
                            if (Math.min(xe, ye) - Math.max(xs, ys) > 1) bad.add(k.getId() + ": " + xs + "-" + xe + " and " + ys + "-" + ye);
                        }
                    }
                }
            }
        });
        check(what + ": nothing lies on anything in its lane", bad.isEmpty(), "" + bad);
    }

    /** Undo is what was, Redo what there is, and a save opens as itself. Left done. */
    private void there(String what, Map<String, String> before) throws Exception {
        Map<String, String> after = state();
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(900);
        alike(what + ", undone", before, state());
        onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
        Thread.sleep(900);
        alike(what + ", redone", after, state());
    }

    private void alike(String what, Map<String, String> want, Map<String, String> got) {
        List<String> d = StudioMessyFilmTest.differ(want, got);
        check(what, d.isEmpty(), StudioMessyFilmTest.few(d));
    }

    private void same(String what, long want, long got) { check(what, want == got, got + ", should be " + want); }

    private void near(String what, long want, long got, long by) { check(what, Math.abs(want - got) <= by, got + ", should be " + want); }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "OK    " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (!ok) wrong.add(what + " [" + got + "]");
    }

    private Map<String, String> state() { return StudioMessyFilmTest.state(a); }
    private Clip clip(String id) { return timeline(a).findClipById(id); }
    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void here(ActivityScenario<FaditorEditorActivity> sc) throws Exception {
        a = activity(sc);
        Thread.sleep(6000);
        t = (EditorTimelineView) field(a, "editorTimeline");
    }
}

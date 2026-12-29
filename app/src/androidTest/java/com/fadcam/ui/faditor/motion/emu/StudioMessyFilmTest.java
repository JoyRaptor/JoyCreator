package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.pick.PickController;
import com.fadcam.ui.faditor.pick.Together;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.timeline.TimelineAccess;
import com.fadcam.ui.faditor.undo.UndoManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * A long, messy film, edited the way an impatient person does: cuts, deletes, copies, trims, transitions, lifts and set
 * moves in any order. After every act: it was one step; one Undo puts back exactly what was there and Redo does it again;
 * what would be saved opens as what is on screen; no two things lie on each other in a lane; nothing points at something
 * that is gone. At the end all of it is undone and redone in one burst, then the film is closed and opened, and undone and
 * redone again from disk.
 *
 * <p>The acts are Studio's own, picked by a fixed seed, so a failure comes back the same.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioMessyFilmTest {
    private static final int ACTS = 34;

    @Test public void messOne() throws Exception { mess(1, false, false); }
    @Test public void messTwoOverlapping() throws Exception { mess(2, true, false); }
    @Test public void messThreeGapMode() throws Exception { mess(3, false, true); }
    @Test public void messFourOverlapping() throws Exception { mess(4, true, false); }
    @Test public void messFive() throws Exception { mess(5, false, false); }
    @Test public void messSixOverlapping() throws Exception { mess(6, true, false); }

    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private String name;
    private Random dice;
    private final List<String> wrong = new ArrayList<>();

    private void mess(int seed, boolean overlap, boolean gap) throws Exception {
        name = "mess-" + seed;
        dice = new Random(seed);
        FaditorProject p = film(overlap, gap);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            settle(4000);
            Map<String, String> start = state();
            MotionEmu.log("INFO  " + name + " opens with " + start.size() + " values, " + undos() + " steps");
            int first = undos();
            StudioSoundOnlyTest.shot(p, "0-open");
            for (int i = 0; i < ACTS; i++) act(i);
            StudioSoundOnlyTest.shot(p, "1-messy");
            Map<String, String> end = state();
            int made = undos() - first;
            burst("performUndo", made);
            same("all " + made + " undone in one burst", start, state());
            burst("performRedo", made);
            same("all redone in one burst", end, state());
            settle(1500);
            end = state();
        }
        Map<String, String> left = saved(p.getId());
        try (ActivityScenario<FaditorEditorActivity> sc = openAgain(p.getId())) {
            here(sc);
            settle(4000);
            Map<String, String> opened = state();
            // A nameless clip gets its file's name on opening, and a film's sounds open folded together the first time.
            opened.keySet().removeIf(k -> k.endsWith("/displayName") || k.endsWith("/collapsed"));
            left.keySet().removeIf(k -> k.endsWith("/displayName") || k.endsWith("/collapsed"));
            same("opened again", left, opened);
            int steps = undos();
            MotionEmu.log("INFO  " + name + " opened again with " + steps + " steps");
            Map<String, String> end = state();
            for (int i = 0; i < steps; i++) { burst("performUndo", 1); settle(120); }
            for (int i = 0; i < steps; i++) { burst("performRedo", 1); settle(120); }
            same("opened again, all undone and redone", end, state());
        }
        if (seed == 2 || seed == 4) film(p.getId());
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong.size() + " wrong, first " + (wrong.isEmpty() ? "" : wrong.get(0)), wrong.isEmpty());
    }

    // ── one act and its checks ──────────────────────────────────────────────

    private void act(int i) throws Exception {
        Map<String, String> before = state();
        int steps = undos();
        String[] did = {""};
        try {
            onMain(() -> did[0] = something());
        } catch (AssertionError e) {
            wrong(i + " " + did[0] + ": it threw " + root(e));
        }
        answer();
        settle(500);
        String what = i + " " + did[0];
        Map<String, String> after = state();
        int made = undos() - steps;
        List<String> changed = differ(before, after);
        MotionEmu.log("ACT   " + name + " " + what + ": " + made + " steps, " + changed.size() + " values");
        if (made == 0 && !changed.isEmpty()) wrong(what + ": changed without an Undo " + few(changed));
        if (made > 1) wrong(what + ": " + made + " steps for one act");
        whole(what);
        if (made > 0) {
            burst("performUndo", made);
            settle(300);
            same(what + ", undone", before, state());
            picture(what + ", undone");
            burst("performRedo", made);
            settle(300);
            same(what + ", redone", after, state());
            picture(what + ", redone");
        }
    }

    /** One of Studio's own edits, on something that is there. Says what it did. */
    private String something() {
        Timeline tl = timeline(a);
        List<String> film = new ArrayList<>(), items = new ArrayList<>(), all = new ArrayList<>();
        for (Clip c : tl.getClips()) if (!SpineTail.isAutoBlank(c)) film.add(c.getId());
        for (List<Track> band : Arrays.asList(tl.getLayers(), tl.getAudioTracks())) {
            for (Track k : band) for (TimedItem it : k.getItems()) if (!items.contains(it.getId())) items.add(it.getId());
        }
        all.addAll(film);
        all.addAll(items);
        t.picked().clear();
        t.picked().setPicking(false);
        TimelineAccess.Host hand = hand();
        TimelineAccess.Moved said = (ms, others, along) -> { };
        int film1 = dice.nextInt(film.size());
        String one = pick(all), clip = film.get(film1);
        boolean forth = dice.nextBoolean();
        int way = forth ? 1 : -1;
        switch (dice.nextInt(19)) {
            case 0: case 1: {                                                   // a cut in the middle of anything
                seekInto(one);
                hand.split(one);
                return "cut " + who(one);
            }
            case 2: {                                                           // a cut under a transition
                List<Transition> ts = tl.getTransitions();
                if (ts.isEmpty()) { hand.addTransition(Math.min(film1, film.size() - 2)); return "add a transition"; }
                int k = ts.get(dice.nextInt(ts.size())).clipIndex;
                if (k + 1 >= tl.getClipCount()) return "nothing";
                seek(tl.getClipStartMs(k + 1) + (forth ? 90 : -90));
                String under = tl.getClip(forth ? k + 1 : k).getId();
                hand.split(under);
                return "cut under a transition " + who(under);
            }
            case 3: case 4: hand.delete(one); return "delete " + who(one);
            case 5: case 6: {
                choose(one);
                call("duplicateSelectedSegment");
                return "copy " + who(one);
            }
            case 7: case 8: {
                hand.trim(one, dice.nextBoolean(), way, said);
                return "trim " + who(one);
            }
            case 9: hand.move(one, way, said); return "move " + way + " " + who(one);
            case 10: {                                                          // several, far past the others and the ends
                Set<String> set = new LinkedHashSet<>();
                for (int i = 0; i < 4; i++) set.add(pick(i == 0 && forth ? film : all));
                long by = (dice.nextInt(9) - 4) * 3300L;
                t.picked().setPicking(true);
                t.picked().replaceAll(set);
                ((PickController) field(a, "pickController")).step(new LinkedHashSet<>(t.picked().ids()), by);
                return "move " + set.size() + " by " + by;
            }
            case 11: hand.addTransition(Math.min(film1, film.size() - 2)); return "add a transition after " + film1;
            case 12: {
                if (tl.getTransitions().isEmpty()) return "nothing";
                int k = dice.nextInt(tl.getTransitions().size());
                if (forth) { hand.transitionLength(k, way); return "a longer transition"; }
                hand.removeTransition(k);
                return "remove a transition";
            }
            case 13: {
                choose(clip);
                invoke(a, "moveSelectedClipTo", new Class<?>[]{int.class}, dice.nextInt(film.size()));
                return "put a clip elsewhere " + who(clip);
            }
            case 14: {
                List<Clip> up = tl.getOverlayClips();
                if (forth && !up.isEmpty()) {
                    String id = up.get(dice.nextInt(up.size())).getId();
                    choose(id);
                    call("moveSelectedItemToMainTrack");
                    return "a layer into the film " + who(id);
                }
                choose(clip);
                call("moveSelectedClipToLayer");
                return "a clip out of the film " + who(clip);
            }
            case 15: {
                List<TimedItem> it = new ArrayList<>();
                Track lane = null;
                for (Track k : tl.getLayers()) for (TimedItem x : k.getItems()) if (x.getId().equals(one) && x.canHidePayload()) { it.add(x); lane = k; }
                if (it.isEmpty()) return "nothing";
                if (forth) { hand.hide(it, null, !it.get(0).isPayloadHidden()); return "hide or show " + who(one); }
                invoke(a, "moveItemToAdjacentLane", new Class<?>[]{TimedItem.class, boolean.class}, it.get(0), dice.nextBoolean());
                return "one lane over " + who(one) + " from " + lane.getId();
            }
            case 16: case 17: {                                                 // another speed, the slider passing others on its way
                List<String> can = new ArrayList<>(film);
                for (Clip c : tl.getOverlayClips()) can.add(c.getId());
                String id = pick(can);
                float to = new float[]{0.25f, 0.5f, 1f, 1.35f, 2f, 4f, 10f}[dice.nextInt(7)];
                StudioSpeedTest.speedNow(a, id, new float[]{0.7f, 1f, 3.3f, 8f, to});
                return "speed " + to + "x " + who(id);
            }
            default: {
                Set<String> set = new LinkedHashSet<>(Arrays.asList(one, pick(items)));
                if (set.size() < 2 || !Together.canJoin(tl, set)) return "nothing";
                Together.Step s = Together.join(tl, set);
                if (s == null) return "nothing";
                invoke(a, "recordTogether", new Class<?>[]{Together.Step.class, int.class}, s, com.fadcam.R.string.pick_name_together);
                return "keep together " + who(set.iterator().next());
            }
        }
    }

    /** What must be so whatever was done: lanes without overlaps, nothing pointing at what is gone, a save that opens as itself. */
    private void whole(String what) {
        List<String> bad = new ArrayList<>();
        onMain(() -> {
            Timeline tl = timeline(a);
            long total = tl.getTotalDurationMs();
            Set<String> there = new LinkedHashSet<>();
            for (Clip c : tl.getClips()) there.add(c.getId());
            for (List<Track> band : Arrays.asList(tl.getLayers(), tl.getAudioTracks())) {
                for (Track k : band) {
                    List<TimedItem> in = k.getItems();
                    for (int i = 0; i < in.size(); i++) {
                        TimedItem x = in.get(i);
                        there.add(x.getId());
                        long xs = x.getTimelineStartMs(), xe = xs + x.getDisplayDurationMs(total);
                        if (xs < 0) bad.add(who(x.getId()) + " starts before the film at " + xs);
                        for (int j = i + 1; j < in.size(); j++) {
                            long ys = in.get(j).getTimelineStartMs(), ye = ys + in.get(j).getDisplayDurationMs(total);
                            if (Math.min(xe, ye) - Math.max(xs, ys) > 1) {
                                bad.add(who(x.getId()) + " " + xs + "-" + xe + " lies on " + who(in.get(j).getId()) + " " + ys + "-" + ye + " in " + k.getId());
                            }
                        }
                    }
                }
            }
            Set<Integer> seams = new LinkedHashSet<>();
            for (Transition x : tl.getTransitions()) {
                if (x.clipIndex < 0 || x.clipIndex >= tl.getClipCount() - 1) bad.add("a transition after clip " + x.clipIndex + " of " + tl.getClipCount());
                if (!seams.add(x.clipIndex)) bad.add("two transitions after clip " + x.clipIndex);
            }
            for (TextOverlayItem o : tl.getTextOverlays()) {
                if (o.getHostClipId() != null && tl.masterClipById(o.getHostClipId()) == null) bad.add(o.getText() + " rides a clip that is gone");
            }
        });
        for (String b : bad) wrong(what + ": " + b);
        Map<String, String> now = state(), again;
        String[] json = new String[1];
        onMain(() -> {
            ProjectStorage st = (ProjectStorage) field(a, "projectStorage");
            FaditorProject p = (FaditorProject) field(a, "project");
            json[0] = st.toJson(st.fromJson(st.toJson(p), p.getId()));
        });
        again = flat(json[0]);
        same(what + ", saved and opened", now, again);
    }

    /** The preview shows the piece under the playhead, and the timeline and the editor mean the same moment. */
    private void picture(String what) {
        String[] bad = {null};
        onMain(() -> {
            Timeline tl = timeline(a);
            long head = t.getPlayheadPositionMs(), mind = (Long) field(a, "lastPlayheadAbsoluteMs");
            if (Math.abs(head - mind) > 60) bad[0] = "the timeline is at " + head + ", the preview at " + mind;
            int at = cc.joycreator.angles.AngleStrip.indexAt(tl, mind);
            if (at < 0 || Math.abs(mind - tl.getClipStartMs(at)) < 40) return;
            Clip c = tl.getClip(at);
            boolean still = ((android.view.View) field(a, "imagePreview")).getVisibility() == android.view.View.VISIBLE;
            if (still != c.isImageClip()) bad[0] = "at " + mind + " a " + (still ? "picture" : "film") + " shows over " + who(c.getId());
        });
        if (bad[0] != null) wrong(what + ": " + bad[0]);
    }

    /** The film that comes out shows what the paused preview shows, at moments all along it (clips overlapping: one clock). */
    private void film(String id) throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage st = new ProjectStorage(app);
        FaditorProject p = st.load(id);
        Timeline tl = p.getTimeline();
        File dir = MotionEmu.dir(name + "-film");
        File out = KeyframesFilmTest.export(app, p);
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(out.getAbsolutePath());
            long total = tl.getTotalDurationMs();
            long is = Long.parseLong(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
            MotionEmu.log("INFO  " + name + " film: " + is + " ms, on the timeline " + total);
            if (Math.abs(is - total) > 250) wrong("the film is " + is + " ms long, the timeline " + total);
            for (int i = 1; i <= 8; i++) {
                long ms = total * (2 * i - 1) / 16;
                for (Clip c : tl.getClips()) {
                    long s = tl.getClipStartMs(tl.indexOfClip(c));
                    if (Math.abs(ms - s) < 150) ms = s + 150;          // not on a cut: a frame off is another picture there
                }
                Bitmap f = r.getFrameAtTime(ms * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                if (f == null) { wrong("the film has no frame at " + ms); continue; }
                f = MotionOrderParityTest.small(f);
                Bitmap v = MotionOrderParityTest.pausedPreview(app, p, ms);
                MotionEmu.save(f, new File(dir, ms + "-film.png"));
                MotionEmu.save(v, new File(dir, ms + "-preview.png"));
                double d = MotionFootageTransitionTest.differs(v, f);
                MotionEmu.log("FILM  " + name + " at " + ms + ": " + Math.round(d * 1000) / 10.0 + " % differs");
                if (d > 0.06) wrong("at " + ms + " the film differs from the preview on " + Math.round(d * 100) + " %");
            }
        } finally {
            r.release();
            out.delete();
        }
    }

    // ── the state, as saved ──────────────────────────────────────────────

    private Map<String, String> state() {
        return state(a);
    }

    /** What a save would write now. */
    static Map<String, String> state(FaditorEditorActivity a) {
        String[] json = new String[1];
        onMain(() -> json[0] = ((ProjectStorage) field(a, "projectStorage")).toJson((FaditorProject) field(a, "project")));
        return flat(json[0]);
    }

    static Map<String, String> saved(String id) {
        ProjectStorage st = new ProjectStorage(MotionEmu.ins().getTargetContext());
        return flat(st.toJson(st.load(id)));
    }

    static Map<String, String> flat(String json) {
        Map<String, String> out = new TreeMap<>();
        JsonObject all = JsonParser.parseString(json).getAsJsonObject();
        // The black after the film is made anew whenever it is needed: the same tail, whatever its id.
        for (JsonElement c : all.getAsJsonObject("timeline").getAsJsonArray("clips")) {
            if (!"tail".equals(id(c.getAsJsonObject()))) continue;
            all = JsonParser.parseString(json.replace(c.getAsJsonObject().get("id").getAsString(), "tail")).getAsJsonObject();
        }
        put("", all, out);
        out.keySet().removeIf(k -> k.toLowerCase(java.util.Locale.US).contains("modified") || k.contains("selectedClip")
                || k.endsWith("/clips/tail/sourceDurationMs") || k.endsWith("/cellAspect"));   // a sprite's shape is measured as it is drawn
        return out;
    }

    /** One line per value; things in a list by their id, so an order that changed is one line and not a hundred. */
    private static void put(String at, JsonElement e, Map<String, String> out) {
        if (e.isJsonObject()) {
            for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) put(at + "/" + x.getKey(), x.getValue(), out);
        } else if (e.isJsonArray()) {
            JsonArray l = e.getAsJsonArray();
            StringBuilder order = new StringBuilder();
            for (int i = 0; i < l.size(); i++) {
                JsonElement x = l.get(i);
                String id = x.isJsonObject() && x.getAsJsonObject().has("id") ? id(x.getAsJsonObject()) : null;
                if (at.endsWith("/transitions")) id = "after-" + x.getAsJsonObject().get("clipIndex").getAsInt();
                if (id != null) order.append(id).append(' ');
                put(at + "/" + (id == null ? "" + i : id), x, out);
            }
            // Only the film's clips stand in the order of their list; everything else has its own time and lane.
            if (at.endsWith("/clips")) out.put(at + "/ORDER", order.toString());
        } else {
            String v = e.toString();
            try { v = String.format(java.util.Locale.US, "%.3f", Double.parseDouble(v)); } catch (NumberFormatException no) { /* words */ }
            if (!at.contains("/tail/id")) out.put(at, v);
        }
    }

    private static String id(JsonObject o) {
        JsonElement n = o.get("displayName");
        if (n != null && n.isJsonPrimitive() && n.getAsString().toLowerCase(java.util.Locale.US).contains("auto")) return "tail";
        String id = o.get("id").getAsString();
        return id.length() > 8 ? id.substring(0, 8) : id;
    }

    static List<String> differ(Map<String, String> x, Map<String, String> y) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : x.entrySet()) {
            String v = y.get(e.getKey());
            if (!e.getValue().equals(v)) out.add(e.getKey() + " " + e.getValue() + " -> " + v);
        }
        for (Map.Entry<String, String> e : y.entrySet()) if (!x.containsKey(e.getKey())) out.add(e.getKey() + " (none) -> " + e.getValue());
        return out;
    }

    private void same(String what, Map<String, String> want, Map<String, String> got) {
        List<String> d = differ(want, got);
        if (!d.isEmpty()) wrong(what + ": " + few(d));
    }

    static String few(List<String> d) {
        StringBuilder b = new StringBuilder().append(d.size()).append(" differ: ");
        for (int i = 0; i < Math.min(7, d.size()); i++) b.append(d.get(i).length() > 220 ? d.get(i).substring(0, 220) : d.get(i)).append(" | ");
        return b.toString();
    }

    private void wrong(String what) {
        wrong.add(what);
        MotionEmu.log("FAIL  " + name + " " + what);
    }

    // ── the hand ─────────────────────────────────────────────────────────

    private void here(ActivityScenario<FaditorEditorActivity> sc) {
        a = activity(sc);
        SystemClock.sleep(3500);
        t = (EditorTimelineView) field(a, "editorTimeline");
    }

    static ActivityScenario<FaditorEditorActivity> openAgain(String id) {
        return ActivityScenario.launch(new android.content.Intent(MotionEmu.ins().getTargetContext(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id));
    }

    private TimelineAccess.Host hand() { return hand(a); }

    static TimelineAccess.Host hand(FaditorEditorActivity a) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod("timelineReader");
            m.setAccessible(true);
            return (TimelineAccess.Host) m.invoke(a);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void call(String method) { invoke(a, method, new Class<?>[0]); }

    private void choose(String id) {
        Timeline tl = timeline(a);
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (!tl.getClip(i).getId().equals(id)) continue;
            t.selectLayerItemById(null);
            invoke(a, "selectSegment", new Class<?>[]{int.class}, i);
            return;
        }
        t.selectLayerItemById(id);
    }

    private void seek(long ms) { invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, Math.max(0, ms)); }

    /** The playhead somewhere inside this one. */
    private void seekInto(String id) {
        Timeline tl = timeline(a);
        float f = 0.25f + dice.nextInt(50) / 100f;
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (tl.getClip(i).getId().equals(id)) { seek(tl.getClipStartMs(i) + (long) (tl.getClip(i).getTrimmedDurationMs() * f)); return; }
        }
        long total = tl.getTotalDurationMs();
        for (List<Track> band : Arrays.asList(tl.getLayers(), tl.getAudioTracks())) {
            for (Track k : band) for (TimedItem it : k.getItems()) {
                if (it.getId().equals(id)) { seek(it.getTimelineStartMs() + (long) (it.getDisplayDurationMs(total) * f)); return; }
            }
        }
    }

    private String pick(List<String> of) { return of.get(dice.nextInt(of.size())); }

    /** What it is, for the log. */
    private String who(String id) {
        Timeline tl = timeline(a);
        String s = id.substring(0, Math.min(8, id.length()));
        for (Clip c : tl.getClips()) if (c.getId().equals(id)) return "clip " + s;
        for (Clip c : tl.getOverlayClips()) if (c.getId().equals(id)) return "layer " + s;
        for (TextOverlayItem o : tl.getTextOverlays()) if (o.getId().equals(id)) return "title " + o.getText() + " " + s;
        for (AudioClip c : tl.getAudioClips()) if (c.getId().equals(id)) return "sound " + c.getLabel() + " " + s;
        for (AdjustmentLayer c : tl.getAdjustmentLayers()) if (c.getId().equals(id)) return "effect " + s;
        return s;
    }

    /** Studio asks something: a button of the question, whichever the dice say, but for taking it back. */
    private void answer() throws Exception {
        for (int i = 0; i < 4; i++) {
            settle(350);
            if (a.hasWindowFocus()) return;
            AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
            List<AccessibilityNodeInfo> can = new ArrayList<>();
            buttons(root, can);
            if (can.isEmpty()) continue;
            AccessibilityNodeInfo n = can.get(dice.nextInt(can.size()));
            MotionEmu.log("INFO  " + name + " asked: answers \"" + n.getText() + "\" of " + can.size());
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
    }

    private static void buttons(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        String s = n.getText() == null ? "" : n.getText().toString().toLowerCase(java.util.Locale.US);
        if (n.isClickable() && !n.isCheckable() && !s.isEmpty() && !s.contains("cancel") && !s.contains("never mind") && !s.contains("put it back")) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) buttons(n.getChild(i), out);
    }

    private void burst(String what, int times) throws Exception {
        try {
            for (int i = 0; i < times; i++) onMain(() -> call(what));
        } catch (AssertionError e) {
            wrong(what + " threw " + root(e));
        }
        settle(400);
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private static void settle(long ms) throws Exception {
        // At most five seconds: a question with Joybot moving on it never lets the screen fall idle.
        java.util.concurrent.CountDownLatch idle = new java.util.concurrent.CountDownLatch(1);
        MotionEmu.ins().waitForIdle(idle::countDown);
        idle.await(5, java.util.concurrent.TimeUnit.SECONDS);
        Thread.sleep(ms);
    }

    private static String root(Throwable e) {
        while (e.getCause() != null) e = e.getCause();
        StackTraceElement[] at = e.getStackTrace();
        return e + (at.length > 0 ? " at " + at[0] : "") + (at.length > 1 ? " from " + at[1] : "");
    }

    // ── the film ─────────────────────────────────────────────────────────

    /** Eight clips (two of them film, one sped up, one slowed), five titles, two layers, two effects, three sounds; keys, links, groups. */
    static FaditorProject film(boolean overlap, boolean gap) throws Exception {
        FaditorProject p = new FaditorProject("TEST-messy-" + overlap + "-" + gap);
        Timeline tl = p.getTimeline();
        File shot = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_messy.mp4");
        if (!shot.isFile()) MotionFootageTransitionTest.film(shot, 640, 360, 180, true);
        for (int i = 0; i < 8; i++) {
            Clip c = i % 4 == 1 ? new Clip(Uri.fromFile(shot), 6000) : still(i);
            c.setInPointMs(i % 4 == 1 ? 500 : 0);
            c.setOutPointMs(i % 4 == 1 ? 4500 : 2500 + 300 * i);
            if (i == 1) c.setSpeedMultiplier(2f);
            if (i == 5) c.setSpeedMultiplier(0.5f);
            if (i % 3 == 1) {
                c.addOrUpdateOpacityKeyframe(0, 0.2f);
                c.addOrUpdateOpacityKeyframe(1200, 1f);
            }
            if (i == 2) c.getOrCreateFx().add("invert");
            tl.addClip(c);
        }
        tl.setClipsOverlapAtTransitions(overlap);
        if (gap) tl.setRippleMode("gap");
        tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0));
        tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 500, 3));
        tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 500, 4));

        long[][] at = {{600, 2600}, {3000, 5200}, {7000, 9500}, {11_000, 14_000}, {16_000, 19_000}};
        String[] words = {"ONE", "TWO", "THREE", "FOUR", "FIVE"};
        List<TextOverlayItem> titles = new ArrayList<>();
        for (int i = 0; i < words.length; i++) {
            TextOverlayItem o = new TextOverlayItem(words[i], 0xFFFFFFFF, 0.3f + 0.1f * i, 0.2f + 0.12f * i, 0.07f, 0f);
            o.setTimeRange(at[i][0], at[i][1]);
            o.setLayerId(i % 2 == 0 ? "L1" : "L2");
            if (i % 2 == 0) {
                o.getKeyframes().getOrCreate(KeyframeSet.OPACITY).put(0, 0.1f, Easing.LINEAR);
                o.getKeyframes().getOrCreate(KeyframeSet.OPACITY).put(900, 1f, Easing.LINEAR);
            }
            tl.addTextOverlay(o);
            if (i != 4) tl.attachOverlayToHostUnderStart(o);
            titles.add(o);
        }
        titles.get(1).setSpaceLink(SpaceLink.capture(titles.get(0), 3000, 16f / 9f));

        String upper = tl.createLayerTrack(TrackKind.LAYER, "Layer");
        for (int i = 0; i < 2; i++) {
            Clip c = i == 0 ? new Clip(Uri.fromFile(shot), 6000) : still(8);
            c.setInPointMs(0);
            c.setOutPointMs(3000);
            if (i == 0) c.setSpeedMultiplier(0.5f);
            c.setLayerId(upper);
            c.setOverlayStartMs(2000 + 9000L * i);
            tl.addOverlayClip(c);
        }
        String fx = tl.createLayerTrack(TrackKind.ADJUSTMENT, "Adjustment");
        for (int i = 0; i < 2; i++) {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setLayerId(fx);
            l.setStartMs(1000 + 8000L * i);
            l.setDurationMs(3000);
            l.getFx().add("invert");
            tl.addAdjustmentLayer(l);
        }
        AudioClip voice = sound("voice", "v", 0, 10_000, false), music = sound("music", "m", 1000, 16_000, true), guest = sound("guest", "v", 12_000, 4000, true);
        guest.setFreeOfFilm(true);
        for (AudioClip s : new AudioClip[]{voice, music, guest}) tl.addAudioClip(s, false);
        Together.join(tl, Arrays.asList(titles.get(2).getId(), guest.getId()));
        return p;
    }

    static Clip still(int i) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_messy_" + i + ".png");
        Bitmap b = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF000000 | (0x3355AA * (i + 1) & 0xFFFFFF));
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        return c;
    }
}

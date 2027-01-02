package com.fadcam.ui.faditor.ai.joybot;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CutJumps;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.FilmGapCut;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * STU-joybotcuts: five cuts of ONE clip in one go (the ums and silences of a talk), the first from the clip's beginning and not.
 * A title, a sound and a bookmark late in that clip, and a title over the clip after it, stay on the word they were put on;
 * one Undo brings all back. By Joybot as one script and as five cuts in one request, and by hand: words struck out (a jump, the
 * clip keeps its length) and Clean (the clip becomes its pieces). Told in ms: how far each is off its word.
 * Then every kind of layer beside one cut and five, at three speeds: what Joybot's cut leaves is what the same cut by hand (Clean) does.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --cuts
 */
public final class CutsE2E {
    private static final String PID = DoItE2E.PID;
    private static final long LONG = 40_000, TITLE = 30_000, SOUND = 33_000, MARK = 35_000, NEXT = 45_000;

    private static int pass, fail;
    private static android.content.Context ctx;
    private static ProjectStorage st;

    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    private static long[][] cuts(boolean beginning) {
        return new long[][]{beginning ? new long[]{0, 1000} : new long[]{2000, 3000}, {6000, 6700}, {10_000, 11_200}, {15_000, 15_500}, {20_000, 21_300}};
    }

    private static File dir() { return st.projectDir(PID); }

    private static void fresh() { fresh(1f); }

    private static void fresh(float speed) {
        JsonObject a = DoItE2E.clip("a", 1, 4, 7, 10, 13);
        a.addProperty("outPointMs", LONG);
        a.addProperty("sourceDurationMs", LONG);
        if (speed != 1f) a.addProperty("speedMultiplier", speed);
        DoItE2E.put(a, DoItE2E.clip("b"));
        FaditorProject p = st.load(PID);
        for (long at : new long[]{TITLE, NEXT}) {
            TextOverlayItem t = new TextOverlayItem("at " + at, 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
            t.setTimeRange(at, at + 2000);
            p.getTimeline().addTextOverlay(t);
        }
        AudioClip s = new AudioClip(android.net.Uri.parse("file:///bench/media/s.mp3"), 3000);
        s.setInPointMs(0);
        s.setOutPointMs(3000);
        s.setOffsetMs(SOUND);
        p.getTimeline().addAudioClip(s);
        p.getTimeline().setRippleMode("ripple");
        if (!st.save(p)) throw new IllegalStateException("not saved");
        MarkerWorkspace.State m = new MarkerWorkspace.State();
        m.points.add(new MarkerWorkspace.Point("here", MARK, 0));
        if (!MarkBook.save(dir(), m)) throw new IllegalStateException("marks not saved");
        AIChatState.drainSteps(PID);
    }

    /** Where the word said {@code source} ms into the file of {@code clip} is on the timeline now. */
    private static long word(Timeline tl, String clip, long source) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (String.valueOf(c.getSourceUri()).endsWith("/" + clip + ".mp4") && source >= c.getInPointMs() && source < c.getOutPointMs()) {
                return tl.getClipStartMs(i) + source - c.getInPointMs();
            }
        }
        throw new IllegalStateException("no such word");
    }

    private static void told(String what, Timeline tl, long mark) {
        long title = tl.getTextOverlays().get(0).getStartMs() - word(tl, "a", TITLE);
        long sound = tl.getAudioClips().get(0).getOffsetMs() - word(tl, "a", SOUND);
        long point = mark - word(tl, "a", MARK);
        long next = tl.getTextOverlays().get(1).getStartMs() - word(tl, "b", NEXT - LONG);
        String is = "title " + title + ", sound " + sound + ", bookmark " + point + ", title over the next clip " + next;
        System.out.println("     " + what + ": clips " + tl.getClipCount() + ", film " + tl.getTotalDurationMs() + " ms; off its word by " + is);
        check(what + ": all four on their word", title == 0 && sound == 0 && point == 0 && next == 0, is);
    }

    private static List<Idea.Step> script(long[][] cuts) {
        StringBuilder b = new StringBuilder("{\"version\":1,\"description\":\"Take the ums out\",\"operations\":[");
        for (int i = 0; i < cuts.length; i++) b.append(i == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"a\",\"startMs\":").append(cuts[i][0]).append(",\"endMs\":").append(cuts[i][1]).append('}');
        return Collections.singletonList(new Idea.Step("apply_edit_script", HistoryE2E.args("script", b.append("]}").toString())));
    }

    private static List<Idea.Step> each(long[][] cuts) {
        List<Idea.Step> l = new ArrayList<>();
        for (long[] c : cuts) l.add(new Idea.Step("remove_span", HistoryE2E.args("clipId", "a", "startMs", c[0], "endMs", c[1])));
        return l;
    }

    private static void joybot(String what, List<Idea.Step> steps) {
        fresh();
        String was = DoItE2E.json();
        AIChatState.liveWriteRequest = "cuts-" + what;
        DirectRunner.Result r = DirectRunner.run(ctx, PID, steps, "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        check(what + ": he could", r.error == null && r.changed, r.error + " / " + r.details);
        told(what, st.load(PID).getTimeline(), MarkBook.load(dir()).points.get(0).timeMs);
        check(what + ": one Undo", DirectRunner.undo(ctx, PID), "");
        check(what + ": and all is back", was.equals(DoItE2E.json()) && MarkBook.load(dir()).points.get(0).timeMs == MARK, DoItE2E.json());
    }

    /** What striking words in the transcript does to the clip (the editor's syncRemovedSpansFromTranscript). */
    private static void struck(String what, long[][] cuts) {
        fresh();
        Timeline tl = st.load(PID).getTimeline();
        tl.getClip(0).setRemovedSpans(new ArrayList<>(Arrays.asList(cuts)));
        told(what, tl, MARK);
        long skipped = CutJumps.of(tl).cutBeforeMs(TITLE);
        check(what + ": the play and the film skip all five before them", skipped == 4700, "" + skipped);
    }

    private static void clean(String what, long[][] cuts) {
        fresh();
        Timeline tl = st.load(PID).getTimeline();
        MarkerWorkspace.State m = MarkBook.load(dir());
        tl.marks().set(m);
        AudioClip in = FilmGapCut.standIn(tl, 0);
        List<AudioClip> pieces = new ArrayList<>();
        long from = 0;
        for (long[] c : cuts) { if (c[0] > from) pieces.add(piece(in, from, c[0])); from = c[1]; }
        pieces.add(piece(in, from, LONG));
        FilmGapCut cut = new FilmGapCut(tl, 0, in, pieces);
        cut.swapIn();
        cut.close(Collections.emptyList(), Collections.emptyList());
        told(what, tl, m.points.get(0).timeMs);
    }

    private static AudioClip piece(AudioClip of, long in, long out) {
        AudioClip p = new AudioClip(of.getSourceUri(), LONG);
        p.setInPointMs(in);
        p.setOutPointMs(out);
        return p;
    }

    // Every kind of layer, against the same cut by hand.

    private static TextOverlayItem title(Timeline tl, String name, long from, long to) {
        TextOverlayItem t = new TextOverlayItem(name, 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(from, to);
        t.setLayerId(name);
        tl.addTextOverlay(t);
        return t;
    }

    private static void sound(Timeline tl, String name, long at, long length, String lane) {
        AudioClip s = new AudioClip(android.net.Uri.parse("file:///bench/media/" + name + ".mp3"), length);
        s.setInPointMs(0);
        s.setOutPointMs(length);
        s.setOffsetMs(at);
        s.setLayerId(lane);
        tl.addAudioClip(s);
    }

    /** Times are on the timeline, for a clip at {@code speed} that is 40 s of film. */
    private static void layers(float speed) {
        fresh(speed);
        FaditorProject p = st.load(PID);
        Timeline tl = p.getTimeline();
        double k = 1 / (double) speed;
        long end = tl.getClipStartMs(1);
        title(tl, "in the cut", Math.round(10_200 * k), Math.round(10_900 * k));
        title(tl, "begins in the cut", Math.round(10_700 * k), Math.round(14_000 * k));
        title(tl, "over the cut", Math.round(9000 * k), Math.round(13_000 * k));
        title(tl, "ends in the cut", Math.round(8000 * k), Math.round(10_600 * k));
        title(tl, "before all", 100, 900);
        title(tl, "to the clip's end", Math.round(36_000 * k), end);
        title(tl, "over the clip's end", Math.round(37_000 * k), end + 1500);
        title(tl, "on the next clip's start", end, end + 1000);
        title(tl, "the whole film", 0, Long.MAX_VALUE);
        TextOverlayItem keyed = title(tl, "with keys", Math.round(25_000 * k), Math.round(29_000 * k));
        keyed.addPropertyKeyframeAt("x", keyed.getStartMs() + 300, 0.2f);
        keyed.addPropertyKeyframeAt("x", keyed.getStartMs() + 1400, 0.8f);
        TextOverlayItem tied = title(tl, "tied", Math.round(28_000 * k), Math.round(31_000 * k));
        tl.attachOverlayToHostUnderStart(tied);
        webcam(tl);
        sound(tl, "music", 0, tl.getTotalDurationMs(), "bed");             // under the whole film
        sound(tl, "in", Math.round(10_300 * k), 300, "small");
        sound(tl, "late", Math.round(26_000 * k), 900, "small");
        com.fadcam.ui.faditor.model.AdjustmentLayer g = new com.fadcam.ui.faditor.model.AdjustmentLayer();
        g.setStartMs(Math.round(24_000 * k));
        g.setDurationMs(2000);
        tl.addAdjustmentLayer(g);
        com.fadcam.ui.faditor.model.WaveformOverlayInstance free = new com.fadcam.ui.faditor.model.WaveformOverlayInstance("free", "neon_bars");
        free.moveTimeRange(Math.round(23_000 * k), Math.round(23_000 * k) + 2000);
        tl.addWaveformOverlay(free);
        com.fadcam.ui.faditor.model.WaveformOverlayInstance on = new com.fadcam.ui.faditor.model.WaveformOverlayInstance("on the clip", "neon_bars");
        on.moveTimeRange(Math.round(5000 * k), Math.round(30_000 * k));
        tl.attachVisualizerToHostUnderStart(on);
        tl.addWaveformOverlay(on);
        if (!st.save(p)) throw new IllegalStateException("not saved");
    }

    /** Every layer's start and end by its name, which clip a tied title is tied to, and its keys. */
    private static Map<String, String> places(Timeline tl, long mark) {
        Map<String, String> m = new TreeMap<>();
        for (TextOverlayItem t : tl.getTextOverlays()) {
            String tie = "";
            for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(t.getHostClipId())) tie = " tied to clip " + i + " at " + t.getHostOffsetMs();
            if (tie.isEmpty() && t.getHostClipId() != null) tie = " tied to nothing";
            m.put("title " + t.getText(), t.getStartMs() + "-" + (t.getEndMs() == Long.MAX_VALUE ? "end" : "" + t.getEndMs()) + tie
                    + ("with keys".equals(t.getText()) ? " " + new com.google.gson.Gson().toJson(t.timelinePose()) : ""));
        }
        for (AudioClip s : tl.getAudioClips()) m.merge("sound " + s.getSourceUri().getLastPathSegment(), s.getOffsetMs() + "-" + s.getEndOnTimelineMs()
                + " from " + s.getInPointMs() + " to " + s.getOutPointMs() + " of the song", (x, y) -> x + " and " + y);
        for (com.fadcam.ui.faditor.model.AdjustmentLayer l : tl.getAdjustmentLayers()) m.put("grade", l.getStartMs() + "-" + l.getEndMs());
        for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : tl.getWaveformOverlays()) m.put("visualizer " + w.getId(), w.getStartMs() + "-" + w.getEndMs());
        for (Clip c : tl.getOverlayClips()) {
            String with = "no clip";
            for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(c.getLinkedClipId())) with = "clip " + i;
            m.merge("webcam", c.getOverlayStartMs() + "+" + c.getTrimmedDurationMs() + " from " + c.getInPointMs() + ", one with " + with, (x, y) -> x + "; " + y);
        }
        m.put("bookmark", "" + mark);
        m.put("black at the end", com.fadcam.ui.faditor.model.SpineTail.plan(tl).neededMs + " ms");
        return m;
    }

    /** 0: none; 1: silent, as Studio puts a screen recording's webcam in; 2: heard; 3: cut loose; 4: moved; 5: silent and shorter than the film. */
    private static int webcam;

    private static void webcam(Timeline tl) {
        if (webcam == 0) return;
        Clip a = tl.getClip(0), c = new Clip(android.net.Uri.parse("file:///bench/media/webcam.mp4"), LONG);
        c.setInPointMs(0);
        c.setOutPointMs(webcam == 5 ? 17_000 : LONG);
        c.setSpeedMultiplier(a.getSpeedMultiplier());
        c.setLayerId("video");
        c.setAudioMuted(webcam != 2);
        c.setOverlayAudioEnabled(webcam == 2);
        if (webcam != 3) Timeline.linkClips(a, c);
        if (webcam == 4) c.setOverlayStartMs(3500);
        tl.addOverlayClip(c);
    }

    private static void compare(String name, Map<String, String> hand, List<Idea.Step> steps) {
        String was = DoItE2E.json();
        AIChatState.drainSteps(PID);
        AIChatState.liveWriteRequest = "cuts-" + name;
        DirectRunner.Result r = DirectRunner.run(ctx, PID, steps, "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        check(name + ": he could", r.error == null && r.changed, r.error + " / " + r.details);
        Map<String, String> his = places(st.load(PID).getTimeline(), MarkBook.load(dir()).points.get(0).timeMs);   // saved, and opened again
        for (Map.Entry<String, String> e : hand.entrySet()) {
            check(name + ": " + e.getKey() + " as by hand", same(e.getValue(), his.get(e.getKey())), "by hand " + e.getValue() + ", his " + his.get(e.getKey()));
        }
        check(name + ": one Undo", DirectRunner.undo(ctx, PID) && was.equals(DoItE2E.json()) && MarkBook.load(dir()).points.get(0).timeMs == MARK, "not all is back");
    }

    /**
     * At one and a half times the speed a cut of whole milliseconds does not fall on a whole one of the film. One script may be off by
     * one; cuts asked for one by one are each rounded and saved: a third of a millisecond each, so twenty stay far under a frame.
     */
    private static long rounded, worst;

    private static boolean same(String hand, String his) {
        if (rounded == 0 || his == null) return hand.equals(his);
        String[] a = hand.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)"), b = his.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)");
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals(b[i])) continue;
            if (!a[i].matches("\\d+") || !b[i].matches("\\d+")) return false;
            long off = Math.abs(Long.parseLong(a[i]) - Long.parseLong(b[i]));
            worst = Math.max(worst, off);
            if (off > rounded) return false;
        }
        return true;
    }

    /**
     * The picture a moment after each cut: the film's moment and the webcam's are one, by hand (Clean) and by him.
     */
    private static void inStep(String name) {
        for (boolean his : new boolean[]{false, true}) {
            layers(1f);
            Timeline tl;
            if (his) {
                DirectRunner.run(ctx, PID, script(cuts(false)), "Joybot: cut", null, null);
                tl = st.load(PID).getTimeline();
            } else {
                tl = cutByHand(cuts(false), new long[1]);
            }
            StringBuilder off = new StringBuilder();
            for (int i = 0; i < tl.getClipCount() - 1; i++) {
                long at = tl.getClipStartMs(i) + 300, film = tl.getClip(i).getInPointMs() + 300, cam = -1;
                for (Clip c : tl.getOverlayClips()) if (at >= c.getOverlayStartMs() && at < c.getOverlayStartMs() + c.getTrimmedDurationMs()) cam = c.getInPointMs() + at - c.getOverlayStartMs();
                if (cam != film && (webcam != 5 || cam >= 0 || film < 17_000)) off.append(" clip ").append(i).append(": ").append(cam < 0 ? "no webcam" : (cam - film) + " ms");
            }
            check(name + (his ? ": his" : ": by hand") + ", the webcam is in step", off.length() == 0, "off by" + off);
        }
    }

    /** Another speed for the clip, and the two clips changed about: the hand's own steps against his. */
    private static void otherEdits(float speed, boolean turned) {
        layers(1f);
        Timeline tl = st.load(PID).getTimeline();
        MarkerWorkspace.State m = MarkBook.load(dir());
        tl.marks().set(m);
        com.fadcam.ui.faditor.undo.ClipSpeedEdit edit = new com.fadcam.ui.faditor.undo.ClipSpeedEdit(tl, tl.getClip(0));
        Map<String, Long> before = tl.beginStructural();
        if (turned) tl.moveClip(0, 1); else edit.set(speed);
        tl.endStructural(before);
        tl.resyncAttachedVisualizers();   // the editor does it after every edit
        Map<String, String> hand = places(tl, m.points.get(0).timeMs);
        layers(1f);
        compare(turned ? "the two clips changed about" : "the clip at " + speed + "x", hand, Collections.singletonList(turned
                ? new Idea.Step("apply_edit_script", HistoryE2E.args("script", "{\"version\":1,\"description\":\"Turn them\",\"operations\":[{\"type\":\"REORDER_CLIPS\",\"newOrder\":[\"b\",\"a\"]}]}"))
                : new Idea.Step("set_clip_speed", HistoryE2E.args("clipId", "a", "speed", speed))));
    }

    private static Map<String, String> byHand(float speed, long[][] cuts) {
        layers(speed);
        long[] mark = new long[1];
        Timeline tl = cutByHand(cuts, mark);
        return places(tl, mark[0]);
    }

    private static Timeline cutByHand(long[][] cuts, long[] mark) {
        Timeline tl = st.load(PID).getTimeline();
        MarkerWorkspace.State m = MarkBook.load(dir());
        tl.marks().set(m);
        cutByHand(tl, 0, cuts);
        mark[0] = m.points.get(0).timeMs;
        return tl;
    }

    /** The same cuts by hand, Clean pressed anew for each. */
    private static Map<String, String> byHandOneByOne(float speed, long[][] cuts) {
        layers(speed);
        Timeline tl = st.load(PID).getTimeline();
        MarkerWorkspace.State m = MarkBook.load(dir());
        tl.marks().set(m);
        for (long[] c : cuts) {
            int i = 0;
            while (tl.getClip(i).getOutPointMs() < c[1]) i++;   // its pieces lie in the order of the film
            cutByHand(tl, i, new long[][]{c});
        }
        return places(tl, m.points.get(0).timeMs);
    }

    private static void cutByHand(Timeline tl, int clip, long[][] cuts) {
        long end = tl.getClip(clip).getOutPointMs();
        AudioClip in = FilmGapCut.standIn(tl, clip);
        List<AudioClip> pieces = new ArrayList<>();
        long from = tl.getClip(clip).getInPointMs();
        for (long[] c : cuts) { if (c[0] > from) pieces.add(piece(in, from, c[0])); from = c[1]; }
        pieces.add(piece(in, from, end));
        FilmGapCut cut = new FilmGapCut(tl, clip, in, pieces);
        // A webcam filmed with the clip: the editor's Clean asks PipsAlong, with the film's own stand-in first.
        com.fadcam.ui.faditor.audio.PipsAlong pips = com.fadcam.ui.faditor.audio.PipsAlong.heard(tl, true);
        List<long[]> spans = new ArrayList<>();
        for (long[] c : cuts) spans.add(new long[]{in.sourceToTimelineMs(c[0]), in.sourceToTimelineMs(c[1])});
        List<AudioClip> with = new ArrayList<>(Collections.singletonList(in));
        with.addAll(pips.sounds());
        com.fadcam.ui.faditor.audio.PipsAlong.Swap pictures = pips.cut(tl, with, spans);
        cut.swapIn();
        pictures.in(tl);
        cut.close(Collections.emptyList(), pictures.made);
        undo = () -> { cut.swapOut(); pictures.out(tl); };
    }

    /** Takes the last cut by hand back, as its Undo step does. */
    private static Runnable undo;

    /** One Undo of Clean: the webcam is whole, at its place, and one with the film again. */
    private static void cleanUndone(String name) {
        layers(1f);
        Timeline tl = cutByHand(cuts(false), new long[1]);
        int pieces = tl.getOverlayClips().size();
        undo.run();
        Clip c = tl.getOverlayClips().get(0);
        check(name + ": Clean and one Undo, the webcam is one with the film again", pieces == 6 && tl.getOverlayClips().size() == 1 && c.getOverlayStartMs() == 0
                && c.getInPointMs() == 0 && c.getOutPointMs() == LONG && tl.findLinkedClip(tl.getClip(0)) == c && tl.findLinkedClip(c) == tl.getClip(0),
                pieces + " pieces, then " + tl.getOverlayClips().size() + " from " + c.getInPointMs() + " at " + c.getOverlayStartMs());
    }

    /**
     * Clean where the clip is cut up by itself (the editor's applySilenceCuts): nothing follows a cut, or the clip repeats. The webcam is
     * left whole, as the notice says, or cut along, and then the notice doesn't say so; one Undo and it is as it was, Redo the same again.
     */
    private static void cleanByItself(String name, boolean gap) {
        layers(1f);
        Timeline tl = st.load(PID).getTimeline();
        if (gap) tl.setRippleMode("gap"); else tl.getClip(0).setLoopAfterMs(5000);
        Clip film = tl.getClip(0), cam = tl.getOverlayClips().get(0);
        List<long[]> keep = new ArrayList<>();
        long from = 0;
        for (long[] c : cuts(false)) { keep.add(new long[]{from, c[0]}); from = c[1]; }
        keep.add(new long[]{from, LONG});
        Map<String, Long> before = tl.beginStructural();
        com.fadcam.ui.faditor.undo.EditActions.ReplaceClipsAction a = new com.fadcam.ui.faditor.undo.EditActions.ReplaceClipsAction(tl, 0, film,
                com.fadcam.ui.faditor.undo.EditActions.ReplaceClipsAction.pieces(film, keep));
        boolean says = com.fadcam.ui.faditor.audio.PipsAlong.leftBehind(tl, film, keep);
        a.execute();
        com.fadcam.ui.faditor.model.RippleAnswer.close(tl, before);
        int cut = tl.getOverlayClips().size();
        check(name + ": the notice says what was done", cut == (says ? 1 : 6) && says == gap && (cut > 1 || tl.getOverlayClips().get(0) == cam), cut + " pieces, and it says left behind: " + says);
        String whole = cam.getInPointMs() + "-" + cam.getOutPointMs() + " at " + cam.getOverlayStartMs();
        before = tl.beginStructural();
        a.undo();
        com.fadcam.ui.faditor.model.RippleAnswer.close(tl, before);
        check(name + ": one Undo, the webcam is one with the film again", tl.getOverlayClips().size() == 1 && tl.getOverlayClips().get(0) == cam && whole.equals("0-" + LONG + " at 0")
                && tl.findLinkedClip(film) == cam && tl.findLinkedClip(cam) == film, tl.getOverlayClips().size() + " pieces, " + whole + ", one with the film: " + (tl.findLinkedClip(cam) == film));
        before = tl.beginStructural();
        a.execute();
        com.fadcam.ui.faditor.model.RippleAnswer.close(tl, before);
        check(name + ": Redo, and it is as it was cut", tl.getOverlayClips().size() == cut, tl.getOverlayClips().size() + " pieces, not " + cut);
    }

    private static void asByHand(String what, float speed, long[][] cuts) {
        Map<String, String> hand = byHand(speed, cuts);
        for (boolean one : new boolean[]{true, false}) {
            if (!one && cuts.length == 1) continue;
            String name = what + (one ? "" : ", one by one");
            layers(speed);
            worst = 0;
            rounded = speed != 1.5f ? 0 : one ? 1 : Math.max(1, cuts.length / 3);
            compare(name, hand, one ? script(cuts) : each(cuts));
            if (rounded > 0) System.out.println("     " + name + ": at most " + worst + " ms from the same cuts by hand");
            rounded = 0;
        }
    }

    // The other microphones of a talk (STU-botlanes).

    /** What the bench hears: a name with "mic" is somebody talking, half of it quiet; "gone" can't be read; all else is music. */
    private static void ears() {
        com.fadcam.ui.faditor.ai.actions.EarsDoor.put(new com.fadcam.ui.faditor.ai.actions.EarsDoor.Hears() {
            @Override public int[] levels(String s, long from, long to) { return new int[0]; }
            @Override public File clean(String s, String chain) { return new File("none"); }
            @Override public List<long[]> notQuiet(String s, long from, long to) throws Exception {
                if (s.contains("gone")) throw new java.io.FileNotFoundException(s);
                List<long[]> l = new ArrayList<>();
                if (!s.contains("mic")) l.add(new long[]{from, to});
                else for (long t = from; t < to; t += 1000) l.add(new long[]{t, Math.min(to, t + 500)});
                return l;
            }
        });
    }

    private static AudioClip mic(Timeline tl, String name, float speed, long from, long to) {
        AudioClip s = new AudioClip(name, android.net.Uri.parse("file:///bench/media/" + name + ".mp3"), to - from);
        s.setLabel(name);
        s.setInPointMs(0);
        s.setOutPointMs(to - from);
        s.setSpeed(speed);
        s.setOffsetMs(Math.round(from / speed));
        s.setLayerId(name);
        tl.addAudioClip(s);
        return s;
    }

    /** How far a microphone's moments are at worst from the film's own; a moment that is gone in the one and there in the other is told. */
    private static String step(Timeline tl, String name, long from, long to) {
        long worst = 0;
        int seen = 0;
        StringBuilder odd = new StringBuilder();
        for (long t = from + 50; t < Math.min(to, LONG); t += 100) {
            long film = -1, heard = -1;
            for (int i = 0; i < tl.getClipCount(); i++) {
                Clip c = tl.getClip(i);
                if (String.valueOf(c.getSourceUri()).endsWith("/a.mp4") && t >= c.getInPointMs() && t < c.getOutPointMs()) film = tl.getClipStartMs(i) + Math.round((t - c.getInPointMs()) / (double) c.getSpeedMultiplier());
            }
            for (AudioClip a : tl.getAudioClips()) {
                if (name.equals(a.getLayerId()) && t - from >= a.getInPointMs() && t - from < a.getOutPointMs()) heard = a.sourceToTimelineMs(t - from);
            }
            if (film < 0 != heard < 0) odd.append(' ').append(t).append(film < 0 ? " is still heard;" : " is not heard;");
            else if (film >= 0) { worst = Math.max(worst, Math.abs(film - heard)); seen++; }
        }
        return (odd.length() > 0 ? odd.toString() : "") + (worst > 2 ? " up to " + worst + " ms off" : "") + (seen < 50 ? " only " + seen + " moments" : "");
    }

    private static DirectRunner.Result cut(List<Idea.Step> steps) {
        AIChatState.drainSteps(PID);
        AIChatState.liveWriteRequest = "mics";
        DirectRunner.Result r = DirectRunner.run(ctx, PID, steps, "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        return r;
    }

    private static List<Idea.Step> leaving(String id) {
        Map<String, Object> m = new TreeMap<>(script(cuts(false)).get(0).args);
        m.put("leaveAsIs", Arrays.asList(id));
        return Collections.singletonList(new Idea.Step("apply_edit_script", m));
    }

    private static String pieces(Timeline tl, String lane) {
        StringBuilder b = new StringBuilder();
        for (AudioClip x : tl.getAudioClips()) if (lane.equals(x.getLayerId())) b.append(x.getOffsetMs()).append('-').append(x.getEndOnTimelineMs()).append(' ');
        return b.toString().trim();
    }

    private static void mics() {
        for (float speed : new float[]{1f, 1.5f, 2f}) {
            for (boolean one : new boolean[]{true, false}) {
                String name = "two microphones at speed " + speed + (one ? "" : ", one by one");
                fresh(speed);
                FaditorProject p = st.load(PID);
                Timeline tl = p.getTimeline();
                mic(tl, "mic one", speed, 0, 44_000);
                mic(tl, "mic late", speed, 4300, 60_000);
                mic(tl, "mic muted", speed, 0, 39_000).setMuted(true);
                mic(tl, "music", 1f, 0, 30_000);
                st.save(p);
                String was = DoItE2E.json();
                DirectRunner.Result r = cut(one ? script(cuts(false)) : each(cuts(false)));
                tl = st.load(PID).getTimeline();
                check(name + ": he could", r.error == null && r.changed, r.error);
                long off = 0;
                for (String m : new String[]{"mic one", "mic muted", "mic late"}) {
                    String is = step(tl, m, m.endsWith("late") ? 4300 : 0, m.endsWith("late") ? 60_000 : m.endsWith("one") ? 44_000 : 39_000);
                    check(name + ": " + m + " is in step", is.isEmpty(), is);
                }
                check(name + ": the music is whole", "0-30000".equals(pieces(tl, "music")), pieces(tl, "music"));
                check(name + ": one Undo", DirectRunner.undo(ctx, PID) && was.equals(DoItE2E.json()), "not all is back");
            }
        }
        fresh();
        FaditorProject p = st.load(PID);
        mic(p.getTimeline(), "mic one", 1f, 0, 44_000);
        mic(p.getTimeline(), "music", 1f, 0, 30_000);
        st.save(p);
        String said = new com.fadcam.ui.faditor.ai.AIToolExecutor(ctx, PID, null).executeTool("apply_edit_script", new org.json.JSONObject(script(cuts(false)).get(0).args));
        System.out.println("     he says: " + said);
        check("he names the microphone he cut and the music he left", said.contains("in step: the sound “mic one”") && said.contains("music or room sound: the sound “music”"), said);

        // The end of the first clip goes and the second is put before it: the microphone's two pieces would lie over each other, so it stays
        // whole. He says what was done, not what he meant to do.
        fresh();
        p = st.load(PID);
        mic(p.getTimeline(), "mic one", 1f, 0, 44_000);
        mic(p.getTimeline(), "mic short", 1f, 0, 39_000);
        st.save(p);
        said = new com.fadcam.ui.faditor.ai.AIToolExecutor(ctx, PID, null).executeTool("apply_edit_script", new org.json.JSONObject(HistoryE2E.args("script",
                "{\"version\":1,\"description\":\"Cut and change places\",\"operations\":[{\"type\":\"REMOVE_SPAN\",\"clipId\":\"a\",\"startMs\":38000,\"endMs\":40000},"
                        + "{\"type\":\"REORDER_CLIPS\",\"newOrder\":[\"b\",\"a\"]}]}")));
        System.out.println("     he says: " + said);
        String whole = pieces(st.load(PID).getTimeline(), "mic one"), cutOne = pieces(st.load(PID).getTimeline(), "mic short");
        check("changed places: the one microphone is whole, the other cut", whole.split(" ").length == 1 && whole.split("-").length == 2
                && Long.parseLong(whole.split("-")[1]) - Long.parseLong(whole.split("-")[0]) == 44_000 && !cutOne.isEmpty()
                && Long.parseLong(cutOne.split("-")[1]) - Long.parseLong(cutOne.split("-")[0]) == 38_000, whole + " / " + cutOne);
        check("changed places: he doesn't say the whole one was cut, and names it as out of step", said.contains("in step: the sound “mic short”.")
                && said.contains("Could not be cut along") && said.indexOf("“mic one”") > said.indexOf("Could not be cut along"), said);

        for (String bad : new String[]{"locked", "gone"}) {
            fresh();
            p = st.load(PID);
            mic(p.getTimeline(), "mic one", 1f, 0, 44_000);
            mic(p.getTimeline(), "mic " + bad, 1f, 0, 44_000).setLocked(bad.equals("locked"));
            AudioClip bed = mic(p.getTimeline(), "music", 1f, 0, 30_000);
            bed.setLocked(true);                                     // music isn't cut, so its lock stops nothing
            st.save(p);
            String was = DoItE2E.json();
            DirectRunner.Result r = cut(script(cuts(false)));
            System.out.println("     " + bad + ": " + r.error);
            check("a microphone that is " + bad + " stops the cut and is named", r.error != null && r.error.contains("mic " + bad) && r.error.contains("leaveAsIs"), r.error);
            check("a microphone that is " + bad + ": nothing was changed", was.equals(DoItE2E.json()), "something was");
            r = cut(leaving("mic " + bad));
            Timeline tl = st.load(PID).getTimeline();
            check("a microphone that is " + bad + ", left as it is: the rest is cut", r.error == null && r.changed && step(tl, "mic one", 0, 44_000).isEmpty()
                    && "0-44000".equals(pieces(tl, "mic " + bad)), r.error + " " + step(tl, "mic one", 0, 44_000) + " / " + pieces(tl, "mic " + bad));
        }

        fresh();
        p = st.load(PID);
        AudioClip own = mic(p.getTimeline(), "mic free", 1f, 0, 44_000);
        own.setFreeOfFilm(true);
        st.save(p);
        cut(script(cuts(false)));
        check("a sound whose stitch to the film is open stays whole", "0-44000".equals(pieces(st.load(PID).getTimeline(), "mic free")), pieces(st.load(PID).getTimeline(), "mic free"));

        fresh();
        p = st.load(PID);
        Clip cam = new Clip(android.net.Uri.parse("file:///bench/media/mic cam.mp4"), LONG);
        cam.setInPointMs(0);
        cam.setOutPointMs(LONG);
        cam.setLayerId("video");
        cam.setAudioMuted(false);
        cam.setOverlayAudioEnabled(true);
        p.getTimeline().addOverlayClip(cam);
        st.save(p);
        cut(script(cuts(false)));
        Timeline tl = st.load(PID).getTimeline();
        StringBuilder off = new StringBuilder();
        for (Clip c : tl.getOverlayClips()) if (c.getOverlayStartMs() != word(tl, "a", c.getInPointMs())) off.append(c.getInPointMs()).append(" at ").append(c.getOverlayStartMs()).append("; ");
        check("a floating video that talks is cut and in step", tl.getOverlayClips().size() == 6 && off.length() == 0, tl.getOverlayClips().size() + " pieces; " + off);
    }

    public static void main(String[] a) throws Exception {
        File root = new File("tools/jvm-harness/out-joybot-runs/cuts");
        MarkerUndoE2E.wipe(root);
        ctx = new android.content.Context(new File(root, "files"), new File(System.getProperty("bench.assets")));
        DoItE2E.ctx = ctx;
        DoItE2E.st = st = new ProjectStorage(ctx);
        HistoryE2E.ctx = ctx;
        ears();
        mics();
        for (boolean beginning : new boolean[]{false, true}) {
            String how = beginning ? ", the first from the beginning" : "";
            struck("by hand, five words struck" + how, cuts(beginning));
            clean("by hand, Clean takes five" + how, cuts(beginning));
            joybot("Joybot, five in one script" + how, script(cuts(beginning)));
            joybot("Joybot, five cuts in one request" + how, each(cuts(beginning)));
        }
        long[][] single = {{10_000, 11_200}};
        clean("by hand, Clean takes one in the middle", single);
        joybot("Joybot, one cut in the middle", script(single));
        for (float speed : new float[]{1f, 2f, 1.5f}) {
            asByHand("one cut at speed " + speed, speed, single);
            asByHand("five cuts at speed " + speed, speed, cuts(false));
            asByHand("five cuts from the beginning at speed " + speed, speed, cuts(true));
        }
        long[][] twenty = new long[20][];
        for (int i = 0; i < 20; i++) twenty[i] = new long[]{1001 + 1900 * i, 1338 + 1900 * i + i};
        asByHand("twenty cuts at speed 1.5", 1.5f, twenty);   // the millisecond must not grow with the number of cuts
        Map<String, String> once = byHand(1.5f, twenty), singly = byHandOneByOne(1.5f, twenty);
        worst = 0;
        rounded = 100;
        for (Map.Entry<String, String> e : once.entrySet()) same(e.getValue(), singly.get(e.getKey()));
        System.out.println("     by hand, twenty cuts at speed 1.5 one by one: at most " + worst + " ms from the same cuts in one go");
        layers(1.5f);
        worst = 0;
        rounded = 1;
        compare("twenty cuts at speed 1.5, his one by one against the hand's one by one", singly, each(twenty));
        System.out.println("     his one by one against the hand's one by one: at most " + worst + " ms");
        rounded = 0;
        for (webcam = 1; webcam < 3; webcam++) {
            String with = webcam == 1 ? ", with its silent webcam" : ", with its webcam that is heard";
            asByHand("one cut" + with, 1f, single);
            asByHand("five cuts" + with, 1f, cuts(false));
            asByHand("five cuts from the beginning" + with + " at speed 2", 2f, cuts(true));
            inStep("five cuts" + with);
            cleanUndone("five cuts" + with);
            cleanByItself("Clean where nothing follows" + with, true);
            cleanByItself("Clean of a clip that repeats" + with, false);
        }
        webcam = 5;
        inStep("five cuts, with a silent webcam that ends at 17 s");
        for (webcam = 3; webcam < 5; webcam++) {
            for (boolean his : new boolean[]{false, true}) {
                layers(1f);
                if (his) DirectRunner.run(ctx, PID, script(cuts(false)), "Joybot: cut", null, null);
                List<Clip> now = (his ? st.load(PID).getTimeline() : cutByHand(cuts(false), new long[1])).getOverlayClips();
                long at = now.get(0).getOverlayStartMs(), due = webcam == 3 ? 0 : 2500;
                check("a webcam " + (webcam == 3 ? "cut loose" : "moved") + (his ? ", his" : ", by hand") + ": one picture still, where its film is",
                        now.size() == 1 && at == due && now.get(0).getInPointMs() == 0 && now.get(0).getOutPointMs() == LONG, now.size() + " pieces, the first at " + at);
            }
        }
        webcam = 0;
        otherEdits(2f, false);
        otherEdits(0.5f, false);
        otherEdits(1f, true);
        joybot("Joybot, cut the fillers", Collections.singletonList(Idea.Step.of("cut_all_fillers", "clipId", "a")));
        check("five fillers are skipped", CutJumps.of(st.load(PID).getTimeline()).count() == 0, "his Undo left some");
        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
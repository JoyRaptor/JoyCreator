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

/**
 * STU-joybotcuts: five cuts of ONE clip in one go (the ums and silences of a talk), the first from the clip's beginning and not.
 * A title, a sound and a bookmark late in that clip, and a title over the clip after it, stay on the word they were put on;
 * one Undo brings all back. By Joybot as one script and as five cuts in one request, and by hand: words struck out (a jump, the
 * clip keeps its length) and Clean (the clip becomes its pieces). Told in ms: how far each is off its word.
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

    private static void fresh() {
        JsonObject a = DoItE2E.clip("a", 1, 4, 7, 10, 13);
        a.addProperty("outPointMs", LONG);
        a.addProperty("sourceDurationMs", LONG);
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

    public static void main(String[] a) throws Exception {
        File root = new File("tools/jvm-harness/out-joybot-runs/cuts");
        MarkerUndoE2E.wipe(root);
        ctx = new android.content.Context(new File(root, "files"), new File(System.getProperty("bench.assets")));
        DoItE2E.ctx = ctx;
        DoItE2E.st = st = new ProjectStorage(ctx);
        HistoryE2E.ctx = ctx;
        for (boolean beginning : new boolean[]{false, true}) {
            String how = beginning ? ", the first from the beginning" : "";
            struck("by hand, five words struck" + how, cuts(beginning));
            clean("by hand, Clean takes five" + how, cuts(beginning));
            joybot("Joybot, five in one script" + how, script(cuts(beginning)));
            joybot("Joybot, five cuts in one request" + how, each(cuts(beginning)));
        }
        joybot("Joybot, cut the fillers", Collections.singletonList(Idea.Step.of("cut_all_fillers", "clipId", "a")));
        check("five fillers are skipped", CutJumps.of(st.load(PID).getTimeline()).count() == 0, "his Undo left some");
        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
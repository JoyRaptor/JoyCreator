package com.fadcam.looks;

import android.net.Uri;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-strikefreeze): short stretches taken out of film A, and every picture of the exported film held against the one that
 * is due there. Struck in the transcript (the clip keeps its length and the film jumps), cut out with the blade, and cut out by Joybot:
 * the same stretches, so the three films must be the same. With and without a webcam over the film.
 *
 * <p>The film itself is kept beside the pictures, to be read a second time by another decoder.</p>
 */
abstract class StateWalkStrikeFreeze {
    static final long[][] ONE = {{1800, 2000}}, THREE = {{800, 1000}, {1800, 2000}, {2800, 3000}};
    /** Longer: within 250 ms of a cut the Split tool is Heal, so the blade cannot take out 200 ms. */
    static final long[][] THREE_LONGER = {{800, 1100}, {1800, 2100}, {2800, 3100}};
    private static final int BY = 2;   // pictures off that are still right: where a piece begins is rounded

    interface Cut { void go(StateWalkMaskHand h, StateWalkFilmHand f, long[][] cuts) throws Exception; }

    static long[][] eight() {
        long[][] c = new long[8][];
        for (int i = 0; i < c.length; i++) c[i] = new long[]{200 + 450L * i, 400 + 450L * i};
        return c;
    }

    final void walk(String name, boolean webcam, long[][] cuts, Cut cut) throws Exception { walk(name, webcam, true, cuts, cut); }

    /** @param trueOrder false: a film from before layers were drawn in their true order, which goes another way through the export */
    final void walk(String name, boolean webcam, boolean trueOrder, long[][] cuts, Cut cut) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(name)) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = project(name, webcam, cuts);
            p.setTrueLayerOrder(trueOrder);
            h.open(p);
            if (h.project().isTrueLayerOrder() != trueOrder) throw new AssertionError("NOTHING PROVEN: opened, the film's layers are in " + (trueOrder ? "the old" : "true") + " order");
            f.ownFilms();
            cut.go(h, f, cuts);
            Look.sleep(2000);
            h.look.shot("1-cut");
            h.look.info("cut: " + f.told() + "; jumps " + told(f.timeline().getClip(0).getRemovedSpans()));
            h.look.step("2-every-picture-is-the-one-due", () -> {
                String film = h.export();
                keep(film, new File(h.look.dir, "film.mp4"));
                List<Double> at = new ArrayList<>();
                due(h, f.frames(film, 0, StateWalkFilmHand.A_MS, at), at, cuts);
            });
            h.end();
        }
    }

    /** Film A alone, its words where the cuts are, and over it perhaps the same recording once more, small and silent. */
    private static FaditorProject project(String name, boolean webcam, long[][] cuts) throws Exception {
        FaditorProject p = new FaditorProject("TEST " + name);
        Clip a = StateWalkFilmHand.project("films").getTimeline().getClip(0);
        p.getTimeline().addClip(a);
        p.setTrueLayerOrder(true);
        // The editor cuts a struck word from 70 ms before it to 50 ms after it: so a struck word is exactly the stretch the others cut.
        Transcript t = new Transcript();
        for (long[] c : cuts) t.words.add(new TranscriptWord("um", c[0] + 70, c[1] - 50));
        a.addTranscript(new NamedTranscript("words", "vosk", t));
        if (!webcam) return p;
        Clip c = new Clip(a.getSourceUri(), a.getSourceDurationMs());
        c.setOutPointMs(a.getOutPointMs());
        c.setAudioMuted(true);
        c.setLayerId("video");
        c.setOverlayStartMs(0);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.85f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
        c.setOverlayTransform(place);
        Timeline.linkClips(a, c);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        return p;
    }

    // ── the three ways ───────────────────────────────────────────────────

    static void struck(StateWalkMaskHand h, StateWalkFilmHand f, long[][] cuts) {
        f.tapClip(0, 100);
        h.press(h.a.findViewById(R.id.tool_transcript));
        Look.sleep(1500);
        Object words = Look.get(h.a, "currentTranscript");
        if (words == null) throw new AssertionError("the words did not open");
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < cuts.length; i++) all.add(i);
        Look.call(h.a, "strikeWords", words, all);
        Look.sleep(1500);
        String is = told(f.timeline().getClip(0).getRemovedSpans()), want = told(java.util.Arrays.asList(cuts));
        if (!is.equals(want)) throw new AssertionError("NOTHING PROVEN: struck are " + is + ", not " + want);
        View[] apply = {null};
        Look.main(() -> apply[0] = Look.first(v -> v.hasOnClickListeners() && Look.says(v, "Apply", true)));
        if (apply[0] == null) throw new AssertionError("the words have no Apply");
        h.press(apply[0]);
    }

    /** From the first to the last; what is cut already has moved the rest to the left. */
    static void blade(StateWalkMaskHand h, StateWalkFilmHand f, long[][] cuts) {
        long gone = 0;
        for (int i = 0; i < cuts.length; i++) {
            f.split(cuts[i][0] - gone, i);
            f.split(cuts[i][1] - gone, i + 1);
            f.tapClip(i + 1, 100);
            h.tool("Delete");
            gone += cuts[i][1] - cuts[i][0];
        }
        closed(f, cuts);
    }

    static void joybot(StateWalkMaskHand h, StateWalkFilmHand f, long[][] cuts) {
        Look.sleep(4000);                                            // what came before is saved by the clock
        StringBuilder ops = new StringBuilder();
        for (long[] c : cuts) {
            ops.append(ops.length() == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"").append(f.timeline().getClip(0).getId())
                    .append("\",\"startMs\":").append(c[0]).append(",\"endMs\":").append(c[1]).append('}');
        }
        AIChatState.liveWriteRequest = "strikefreeze";
        DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(Idea.Step.of("apply_edit_script", "script",
                "{\"version\":1,\"description\":\"Take the ums out\",\"operations\":[" + ops + "]}")), "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
        for (int i = 0; i < 20 && f.clips() == 1; i++) Look.sleep(500);
        closed(f, cuts);
    }

    private static void closed(StateWalkFilmHand f, long[][] cuts) {
        long gone = 0;
        for (long[] c : cuts) gone += c[1] - c[0];
        if (f.clips() != cuts.length + 1 || Math.abs(f.length() - (StateWalkFilmHand.A_MS - gone)) > 40) throw new AssertionError("NOTHING PROVEN: the film is " + f.told());
    }

    // ── what is read ─────────────────────────────────────────────────────

    /** Every picture of the film against the one due; of each piece how long its picture stands on the first one. */
    private static void due(StateWalkMaskHand h, List<StateWalkFilmHand.Seen> seen, List<Double> at, long[][] cuts) {
        int off = 0;
        StringBuilder wrong = new StringBuilder();
        double starts = 0;
        for (int k = 0; k <= cuts.length; k++) {
            double in = k == 0 ? 0 : cuts[k - 1][1], out = k == cuts.length ? StateWalkFilmHand.A_MS : cuts[k][0], ends = starts + out - in;
            double stands = 0, worst = 0, first = -1;
            int n = 0, bad = 0;
            boolean still = true;
            List<Double> late = new ArrayList<>();
            for (int i = 0; i < seen.size(); i++) {
                double t = at.get(i);
                if (t < starts - 1 || t >= ends - 1) continue;
                StateWalkFilmHand.Seen s = seen.get(i);
                double want = Math.floor((in + t - starts) * StateWalkFilmHand.FPS / 1000 + 0.02);
                n++;
                if (first < 0) first = s.frame;
                still &= s.film == 'A' && Math.abs(s.frame - first) < 0.6;
                if (still) stands = t - starts;
                if (s.film == 'A') late.add(want - s.frame);
                if (s.film != 'A' || Math.abs(s.frame - want) > BY) { bad++; worst = Math.max(worst, s.film == 'A' ? Math.abs(s.frame - want) : 999); }
            }
            String line = "piece " + (k + 1) + ", film A " + Math.round(in) + "-" + Math.round(out) + " at " + Math.round(starts) + " ms: " + n + " pictures, "
                    + bad + " not the one due, at most " + Math.round(worst) + " off; the first one stands for " + Math.round(stands) + " ms";
            Collections.sort(late);
            double usual = late.isEmpty() ? 0 : late.get(late.size() / 2);
            line += String.format(java.util.Locale.US, "; most come %.1f pictures (%.0f ms) late", usual, usual * 1000 / StateWalkFilmHand.FPS);
            h.look.info(line);
            if (bad > 0 || n == 0 || usual > 0.6) { off += bad; wrong.append(line).append("; "); }
            starts = ends;
        }
        if (wrong.length() > 0) throw new AssertionError(off + " pictures of the film are not the one due: " + wrong);
    }

    private static String told(List<long[]> spans) {
        StringBuilder b = new StringBuilder();
        for (long[] s : spans) b.append(s[0]).append('-').append(s[1]).append(' ');
        return b.toString().trim();
    }

    private static void keep(String film, File to) throws Exception {
        try (InputStream in = film.startsWith("content:") ? Look.app().getContentResolver().openInputStream(Uri.parse(film))
                : new FileInputStream(film.startsWith("file:") ? Uri.parse(film).getPath() : film); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }
}
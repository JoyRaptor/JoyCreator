package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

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

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-botwebcam): a screen film and the webcam filmed with it, silent as Studio puts it in. Five short
 * stretches go out of the film by Joybot's cut, by his "cut the fillers" (a jump, as a word struck by hand) or by Clean. Film and webcam are
 * the same recording here, so at any moment the small picture must show the frame the large one shows: in the preview and in the film,
 * at three places, and after leaving and opening again.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWebcamTest {
    private static final long[][] CUTS = {{300, 500}, {800, 1000}, {1300, 1500}, {1800, 2000}, {2300, 2500}};
    /** In the film's own file: after the first cut, after the third, after all. */
    private static final long[] MOMENTS = {650, 1650, 3200};
    private static final float SIZE = 0.4f, DOWN = 0.8f;

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private void open() throws Exception {
        FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST walk webcam");
        Clip a = films.getTimeline().getClip(0);
        p.getTimeline().addClip(a);
        p.getTimeline().addClip(films.getTimeline().getClip(1));
        p.setTrueLayerOrder(true);
        Clip c = new Clip(a.getSourceUri(), a.getSourceDurationMs());
        c.setOutPointMs(a.getOutPointMs());
        c.setAudioMuted(true);
        c.setLayerId("video");
        c.setOverlayStartMs(0);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, DOWN, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, SIZE, Easing.LINEAR);
        c.setOverlayTransform(place);
        Timeline.linkClips(a, c);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        Transcript t = new Transcript();
        for (long[] x : CUTS) t.words.add(new TranscriptWord("um", x[0] + 70, x[1] - 50));
        a.addTranscript(new NamedTranscript("words", "vosk", t));
        h.open(p);
    }

    /** How far the small picture is from the large one, in ms of the recording. */
    private long apart(String what, Bitmap b) {
        int w = b.getWidth(), high = b.getHeight();
        Bitmap small = Bitmap.createBitmap(b, Math.round(w * (0.5f - SIZE / 2)), Math.round(high * (DOWN - SIZE / 2)), Math.round(w * SIZE), Math.round(high * SIZE) - 1);
        StateWalkFilmHand.Seen film = StateWalkFilmHand.read(b), cam = StateWalkFilmHand.read(small);
        long off = Math.round((cam.frame - film.frame) * 1000 / StateWalkFilmHand.FPS);
        h.look.info(what + ": the film shows " + film + ", the webcam " + cam + (film.film == 'A' && cam.film == 'A' ? ", " + off + " ms apart" : ""));
        if (film.film != 'A') throw new AssertionError("NOTHING PROVEN, " + what + ": the film's picture is not read: " + film);
        if (cam.film != 'A') throw new AssertionError(what + ": no webcam where the film shows " + film);
        return off;
    }

    private void inStep(String what, Bitmap b) {
        long off = apart(what, b);
        if (Math.abs(off) > 100) throw new AssertionError(what + ": the webcam is " + off + " ms off the film");
    }

    /** The preview at this moment; the webcam's decoder may still be at work, so without one it is looked at again for eight seconds: slow is not wrong. */
    private Bitmap shown(String name, long at) throws Exception {
        Bitmap b = h.preview(at, name);
        for (int i = 0; i < 4; i++) {
            int w = b.getWidth(), high = b.getHeight();
            if (StateWalkFilmHand.read(Bitmap.createBitmap(b, Math.round(w * (0.5f - SIZE / 2)), Math.round(high * (DOWN - SIZE / 2)), Math.round(w * SIZE), Math.round(high * SIZE) - 1)).film == 'A') break;
            h.look.info(name + " at " + at + " ms: no webcam yet");
            Look.sleep(2000);
            b = h.preview(at, name + "-later-" + (i + 1));
        }
        return b;
    }

    private static long before(long ms) {
        long gone = 0;
        for (long[] c : CUTS) if (c[1] <= ms) gone += c[1] - c[0];
        return gone;
    }

    /** @param closed the film closed up; else its words are jumped over and the timeline is as long as it was */
    private void look(String when, boolean closed) {
        for (long m : MOMENTS) h.look.step(when + "-preview-" + m, () -> inStep(when + " at " + m, f.preview(when + "-" + m, 3, closed ? m - before(m) : m)));
    }

    /**
     * With words jumped over (not {@code closed}) the moment after the last cut is not asked of the film: there the film's picture comes one
     * picture behind the webcam's, 33 ms, and where the emulator's decoder loses pictures after a cut that is 200 ms. A fault of its own, as
     * old as the webcam over struck words: StateWalkStrikeCamTest asks every picture of such a film (STU-strikefreeze).
     */
    private void film(String film, boolean closed) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (long m : MOMENTS) {
                if (!closed && m == MOMENTS[2]) continue;
                Bitmap b = r.getFrameAtTime((m - before(m)) * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                h.look.step("3-film-" + m, () -> {
                    if (b == null) throw new AssertionError("no picture in the film at " + m);
                    h.save(b, "3-film-" + m);
                    inStep("the film at " + m, b);
                });
            }
        } finally { r.release(); }
    }

    private interface Cut { void go() throws Exception; }

    private void walk(String name, boolean closed, Cut cut) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(name)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            open();
            Look.sleep(4000);
            for (long m : MOMENTS) inStep("as made at " + m, h.preview(m, "0-made-" + m));
            int before = h.steps();
            cut.go();
            for (int i = 0; i < 20 && h.steps() == before; i++) Look.sleep(500);
            Look.sleep(2000);
            h.look.shot("1-cut");
            h.look.step("1-it-is-cut", () -> {
                long gone = 0;
                if (closed) gone = 4000 - Math.round(f.startOf(f.clips() - 1));
                else for (long[] c : f.timeline().getClip(0).getRemovedSpans()) gone += c[1] - c[0];
                if (gone != 1000 || h.steps() != before + 1) throw new AssertionError(gone + " ms are out, " + (h.steps() - before) + " steps; " + f.told());
            });
            look("2-cut", closed);
            h.look.step("3-the-film", () -> film(h.export(), closed));
            h.look.step("4-one-undo", () -> {
                h.undoTo(before);
                if (f.timeline().getOverlayClips().size() != 1 || f.timeline().findLinkedClip(f.timeline().getClip(0)) != f.timeline().getOverlayClips().get(0)) throw new AssertionError("the webcam is not one with the film again; " + f.told());
                inStep("undone", shown("4-undone", MOMENTS[2]));
                h.redoTo(before + 1);
            });
            Look.sleep(4000);
            h.leaveAndReopen();
            look("5-opened-again", closed);
            h.end();
        }
    }

    private void joybot(String name, Idea.Step step) {
        AIChatState.liveWriteRequest = name;
        DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(step), "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
    }

    @Test public void joybotCutsTheFillers() throws Exception {
        walk("walk-webcam-fillers", false, () -> joybot("walk-webcam-fillers", Idea.Step.of("cut_all_fillers", "clipId", f.timeline().getClip(0).getId())));
    }

    @Test public void joybotCutsFive() throws Exception {
        walk("walk-webcam-joybot", true, () -> {
            StringBuilder ops = new StringBuilder();
            for (long[] c : CUTS) {
                ops.append(ops.length() == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"").append(f.timeline().getClip(0).getId())
                        .append("\",\"startMs\":").append(c[0]).append(",\"endMs\":").append(c[1]).append('}');
            }
            joybot("walk-webcam-joybot", Idea.Step.of("apply_edit_script", "script", "{\"version\":1,\"description\":\"Take the ums out\",\"operations\":[" + ops + "]}"));
        });
    }

    /** The test's film has no sound to listen to: Clean is told what it would have heard, and does the rest itself. */
    private void clean() {
        List<long[]> heard = new ArrayList<>();
        long from = 0;
        for (long[] c : CUTS) { heard.add(new long[]{from, c[0]}); from = c[1]; }
        heard.add(new long[]{from, 4000});
        Look.call(h.a, "cutFilmGaps", f.timeline().getClip(0), heard, 0.5f, CUTS.length, 1000L);
    }

    @Test public void cleanTakesFive() throws Exception {
        walk("walk-webcam-clean", true, this::clean);
    }

    private static final String NOT_CUT = "The webcam beside it was not cut, so it is out of step now. Undo brings both back.";

    /** What the notice on screen says. */
    private static String notice() {
        StringBuilder b = new StringBuilder();
        Look.main(() -> words(com.fadcam.ui.dialogkit.JoyBanner.showing(), b));
        return b.toString();
    }

    private static void words(View v, StringBuilder b) {
        if (v instanceof android.widget.TextView) b.append(((android.widget.TextView) v).getText()).append(' ');
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) words(((android.view.ViewGroup) v).getChildAt(i), b);
    }

    /** Where nothing follows a cut, the webcam stays as it is, and Clean says so, once; what it says of Undo is so. */
    @Test public void cleanWhereNothingFollows() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-webcam-clean-gap")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            open();
            Look.sleep(4000);
            Look.main(() -> f.timeline().setRippleMode("gap"));
            for (long m : MOMENTS) inStep("as made at " + m, h.preview(m, "0-made-" + m));
            int before = h.steps();
            clean();
            Look.sleep(700);
            String said = notice();
            h.look.shot("1-cut");
            h.look.info("the notice: " + said);
            h.look.step("1-it-says-so-once", () -> {
                int at = said.indexOf(NOT_CUT);
                if (at < 0 || said.indexOf(NOT_CUT, at + 1) >= 0) throw new AssertionError("the notice: " + said);
            });
            h.look.step("2-and-it-is-so", () -> {
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
                // A second of the film is out before this moment and none of the webcam. Both decoders may still be at work: first the film's frame, then the webcam's.
                long off = 0;
                for (int i = 0; i < 4; i++) {
                    if (i > 0) Look.sleep(2000);
                    off = apart("after the cut", f.preview("2-cut-" + i, 3, MOMENTS[2] - 1000));
                    if (Math.abs(off + 1000) <= 100) return;
                }
                throw new AssertionError("the webcam should be 1000 ms behind the film and is " + off + " ms off");
            });
            h.look.step("3-one-undo-brings-both-back", () -> {
                h.undoTo(before);
                Timeline tl = f.timeline();
                if (tl.getOverlayClips().size() != 1 || tl.findLinkedClip(tl.getClip(0)) != tl.getOverlayClips().get(0) || tl.findLinkedClip(tl.getOverlayClips().get(0)) != tl.getClip(0)) throw new AssertionError("the webcam is not one with the film again; " + f.told());
                for (long m : MOMENTS) inStep("undone, at " + m, f.preview("3-undone-" + m, 3, m));
            });
            h.look.step("4-no-webcam-no-sentence", () -> {
                Look.main(() -> { f.timeline().getClip(0).setLinkedClipId(null); f.timeline().getOverlayClips().get(0).setLinkedClipId(null); });
                clean();
                Look.sleep(700);
                String plain = notice();
                if (plain.contains("webcam") || !plain.contains("Removed")) throw new AssertionError("the notice: " + plain);
            });
            h.end();
        }
    }
}

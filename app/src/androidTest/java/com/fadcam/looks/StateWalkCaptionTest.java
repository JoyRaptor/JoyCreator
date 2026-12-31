package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.transcript.CaptionStyle;
import com.fadcam.ui.faditor.transcript.CaptionStyleStore;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, captions: a word made bold from the transcript, then another style from the row under the picture. Each is one Undo and
 * shows here and in the film, the words fade in the film as in the preview, and all is there after leaving. The words are the test's
 * own: what listens to speech is ARM code this emulator cannot run. The style it begins with is thin, as Studio's own are all bold.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCaptionTest {
    /** While the words come in, then in the middle of the second, fourth and sixth word. */
    private static final long[] AT = {450, 800, 1600, 2400};
    private static final float TOP = 0.7f;
    private static final double WORDS = 0.04;
    private static final String THIN = "t-walk-thin";

    private static FaditorProject project() throws Exception {
        FaditorProject p = StateWalkShapeHand.films("captions", "A3000");
        Clip c = p.getTimeline().getClip(0);
        Transcript t = new Transcript();
        String[] words = {"we", "went", "along", "the", "river", "home"};
        for (int i = 0; i < words.length; i++) t.words.add(new TranscriptWord(words[i], 200 + i * 400, 580 + i * 400));
        NamedTranscript nt = c.addTranscript(new NamedTranscript("words", "vosk", t));
        Clip.CaptionBinding b = new Clip.CaptionBinding(nt.id, THIN, true, 0.5f, 0.85f, 0.1f, "Captions");
        b.fadeInMs = 700;
        c.addCaptionBinding(b);
        return p;
    }

    /** Points of light letters in the captions' part, and how light they are together. */
    private static double light(Bitmap b) {
        double all = 0;
        for (int y = Math.round(TOP * StateWalkMaskHand.H); y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int p = b.getPixel(x, y), l = Math.max(Color.red(p), Color.green(p));
            if (l > 140) all += (l - 140) / 115.0;
        }
        return all;
    }

    /** The word being said is yellow in the thin style: how much of it there is. */
    private static double yellow(Bitmap b) {
        double all = 0;
        for (int y = Math.round(TOP * StateWalkMaskHand.H); y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int p = b.getPixel(x, y);
            all += Math.max(0, Math.min(Color.red(p), Color.green(p)) - Color.blue(p)) / 255.0;
        }
        return all;
    }

    private static Bitmap words(Bitmap b) { return StateWalkEditHand.band(b, TOP, 1); }

    @Test public void theWordsAreInTheFilmAsTheyShow() throws Exception {
        CaptionStyleStore.ensureInit(Look.app());
        CaptionStyleStore.putQuietly(CaptionStyle.fromJson(new JSONObject(
                "{\"id\":\"" + THIN + "\",\"label\":\"thin\",\"bold\":false,\"anim\":\"POP\",\"pill\":true}")));
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-caption")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(project());
            Bitmap[] thin = e.sees("0-thin", AT);
            for (int i = 0; i < AT.length; i++) h.look.info("letters at " + AT[i] + ": " + Math.round(light(thin[i])));
            h.look.step("0-the-words-show", () -> { if (light(thin[1]) < 100) throw new AssertionError("no words at " + AT[1]); });
            h.look.step("0-they-come-in-slowly", () -> {
                if (light(thin[0]) > light(thin[1]) * 0.9) throw new AssertionError(Math.round(light(thin[0])) + " while they come in, " + Math.round(light(thin[1])) + " after");
            });
            int before = h.steps();

            e.s.choose(0);
            h.playhead(AT[1]);
            e.s.tool(R.id.tool_transcript);
            Look.sleep(1500);
            h.look.shot("transcript");
            e.holdWord(1);
            h.look.tap(h.a.findViewById(R.id.word_sync_b));
            Look.sleep(1200);
            h.look.shot("bold-pressed");
            h.look.tap(h.a.findViewById(R.id.word_scrub_close));
            Look.sleep(1500);
            View panel = h.a.findViewById(R.id.transcript_close);
            if (panel.isShown()) h.look.tap(panel);
            Look.sleep(1500);
            h.look.step("1-bold-is-one-step", () -> e.oneStep(before));
            Bitmap[] bold = e.sees("1-bold", AT);
            h.look.step("1-the-word-is-heavier", () -> {
                h.look.info("letters at " + AT[1] + ": " + Math.round(light(thin[1])) + ", with the bold word " + Math.round(light(bold[1])));
                e.changed("the words", words(bold[1]), words(thin[1]), 0.005);
                if (light(bold[1]) < light(thin[1]) * 1.03) throw new AssertionError("no heavier: " + Math.round(light(thin[1])) + " and then " + Math.round(light(bold[1])));
            });
            h.look.step("1-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[1]);
                h.undoTo(before);
                e.becomes("1-undone", thin[1]);
                h.same("the words, thin again", words(e.s.now("1-undone")), words(thin[1]));
                h.redoTo(before + 1);
                e.becomes("1-redone", bold[1]);
                h.same("the words, bold again", words(e.s.now("1-redone")), words(bold[1]));
            });
            h.redoTo(before + 1);
            h.look.step("2-the-film-has-the-bold-word", () -> {
                Bitmap[] film = e.film(h.export(), "2-film", AT, bold, TOP, 1, WORDS, true);
                double was = yellow(thin[1]), is = yellow(bold[1]), in = yellow(film[1]);
                h.look.info("yellow of the word: thin " + Math.round(was) + ", bold " + Math.round(is) + ", in the film " + Math.round(in));
                if (Math.abs(in - is) > Math.abs(in - was) / 2) throw new AssertionError("in the film the word is not as heavy: " + Math.round(in));
            });

            int one = h.steps();
            e.s.choose(0);
            h.playhead(AT[1]);
            e.s.tool(R.id.tool_captions);
            h.look.shot("captions-drawer");
            View row = h.a.findViewById(R.id.caption_style_bar);
            h.look.info("Captions on the strip " + (row.isShown() ? "shows" : "does not show") + " the row of styles");
            if (!row.isShown()) {
                h.closeDrawer();
                h.touchPicture(0.5f, 0.85f);
                Look.sleep(1500);
            }
            e.style("bright");
            h.look.step("3-a-style-is-one-step", () -> e.oneStep(one));
            Bitmap[] bright = e.sees("3-bright", AT);
            h.look.step("3-the-style-shows", () -> e.changed("the words", words(bright[1]), words(bold[1]), 0.05));
            h.look.step("3-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[1]);
                h.undoTo(one);
                e.becomes("3-undone", bold[1]);
                h.same("the words as before", words(e.s.now("3-undone")), words(bold[1]));
                h.redoTo(one + 1);
                e.becomes("3-redone", bright[1]);
                h.same("the words in their new style", words(e.s.now("3-redone")), words(bright[1]));
            });
            h.redoTo(one + 1);
            h.look.step("4-the-film-has-the-style", () -> e.film(h.export(), "4-film", AT, bright, TOP, 1, WORDS, true));
            h.leaveAndReopen();
            Bitmap[] back = e.sees("5-reopened", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("5-reopened-" + AT[i], () -> h.same("the words at " + AT[k], words(back[k]), words(bright[k])));
            }
            h.look.step("5-the-word-is-still-bold", () -> {
                if (!h.project().getTimeline().getClip(0).getTranscripts().get(0).transcript.words.get(1).bold) throw new AssertionError("the word is plain");
            });
            h.end();
        } finally {
            CaptionStyleStore.delete(THIN);
        }
    }
}

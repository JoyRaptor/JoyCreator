package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.CaptionExportRenderer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.CaptionOverlayView;
import com.fadcam.ui.faditor.transcript.CaptionStyle;
import com.fadcam.ui.faditor.transcript.CaptionStyleStore;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Captions under hard use (12-24): what the editor's preview draws is what the film gets.
 *
 * <p>{@link #everyLookLanguageAndPlaceDrawsAlike} compares the two drawers directly, over every style, fit, place,
 * language and moment. The others open the real editor on a black film and compare the caption layers it shows with the
 * film's own frame: which words, which track, which style and which place are the editor's wiring, not the drawers'.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioCaptionsTest {
    private static final int W = 640, H = 360;
    private static final String[] EN = {"every", "word", "of", "this", "talk", "matters", "to", "somebody", "out", "there"};
    private static final String[] AR = {"مرحبا", "بكم", "في", "هذا", "اليوم", "الجميل", "من", "الشتاء"};
    private static final String[] MIXED = {"שלום", "from", "(Tel", "Aviv)", "ירושלים", "2026", "again", "?!"};

    private final Context app = MotionEmu.ins().getTargetContext();
    private final List<String> wrong = new ArrayList<>();
    /** Behind the captions: neither their white nor their boxes' black. */
    private static final int GROUND = 0xFF606060;

    // ── The two drawers, side by side ────────────────────────────────────────────

    @Test public void everyLookLanguageAndPlaceDrawsAlike() throws Exception {
        File dir = MotionEmu.dir("captions-drawers");
        List<CaptionStyle> styles = new ArrayList<>();
        for (CaptionStyle s : CaptionStyle.presets()) styles.add(s);
        CaptionStyle uniform = CaptionStyle.byId("boxed").copyAs("t-uniform", "u");
        uniform.fitMode = CaptionStyle.FitMode.UNIFORM;
        uniform.fontKey = "serif";
        uniform.maxWords = 9;
        styles.add(uniform);
        CaptionStyle cue = CaptionStyle.byId("hot").copyAs("t-cue", "c");
        cue.fitMode = CaptionStyle.FitMode.PER_CUE;
        cue.outline = true;
        styles.add(cue);
        CaptionStyle slides = CaptionStyle.byId("meme").copyAs("t-slides", "s");
        slides.slideGroup = true;
        styles.add(slides);
        CaptionStyle gone = CaptionStyle.byId("boxed").copyAs("t-gone", "g");
        gone.fontKey = "file:/data/local/tmp/no-such-font.ttf";
        styles.add(gone);
        String[][] langs = {EN, AR, MIXED};
        String[] names = {"en", "ar", "mixed"};
        String[][] anims = {{"NONE", "WORD"}, {"RISE", "WORD"}, {"FADE", "LETTER"}};
        int cases = 0;
        double worst = 0;
        Bitmap bare = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        bare.eraseColor(GROUND);
        for (CaptionStyle s : styles) for (int l = 0; l < langs.length; l++) for (int place = 0; place < 9; place++) {
            String[] an = anims[place % 3];
            Transcript t = words(langs[l], 24, 0);
            t.words.get(2).bold = true;
            t.words.get(4).struck = true;
            for (long ms : new long[]{90, 1300, 2900}) {
                Bitmap seen = view(t, s, place % 3, place / 3, an, ms);
                Bitmap film = film(t, s, place % 3, place / 3, an, ms);
                double off = MotionFootageTransitionTest.differs(seen, film);
                cases++;
                worst = Math.max(worst, off);
                String name = s.id + "-" + names[l] + "-align" + place % 3 + "-grow" + place / 3 + "-" + an[0] + "-" + ms;
                if (ms > 500 && MotionFootageTransitionTest.differs(film, bare) < 0.001) wrong.add(name + " drew nothing");
                if (off > 0.0005) {
                    wrong.add(name + " " + pct(off) + "%");
                    if (wrong.size() < 12) {
                        MotionEmu.save(seen, new File(dir, name + "-preview.png"));
                        MotionEmu.save(film, new File(dir, name + "-film.png"));
                    }
                }
                if (place == 1 && ms == 1300) MotionEmu.save(film, new File(dir, "ok-" + s.id + "-" + names[l] + ".png"));
            }
        }
        MotionEmu.log("CAPTIONS drawers: " + cases + " cases, " + wrong.size() + " apart, worst " + pct(worst) + "%");
        assertTrue(wrong.size() + " of " + cases + " apart: " + wrong.subList(0, Math.min(12, wrong.size())), wrong.isEmpty());
    }

    private Bitmap view(Transcript t, CaptionStyle s, int justify, int anchor, String[] anim, long ms) {
        AtomicReference<Bitmap> out = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            CaptionOverlayView v = new CaptionOverlayView(app);
            v.setData(t, s, new CaptionOverlayView.Callback() {
                @NonNull @Override public RectF getVideoContentRect() { return new RectF(0, 0, W, H); }
                @Override public void onMoved() { }
                @Override public void onTapped() { }
                @Override public void onLongPressed() { }
            });
            v.setCenter(0.5f, 0.5f);
            v.setSizeFraction(0.09f);
            v.setBoxWidthFraction(0.6f);
            v.setAnchor(anchor);
            v.setJustify(justify);
            v.setCaptionAnimation(anim[0], anim[1], 0.4f, 0.2f);
            v.setCaptionFade(500, 0, 6000);
            v.setActiveSourceMs(ms, ms);
            v.layout(0, 0, W, H);
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(GROUND);
            v.draw(c);
            out.set(b);
        });
        return out.get();
    }

    private static Bitmap film(Transcript t, CaptionStyle s, int justify, int anchor, String[] anim, long ms) {
        CaptionExportRenderer r = new CaptionExportRenderer(t, s, 0.5f, 0.5f, 0.09f, 0.6f, W, H);
        r.setBoxAlign(anchor, justify);
        r.setCaptionAnimation(anim[0], anim[1], 0.4f, 0.2f);
        r.setCaptionFade(500, 0, 6000);
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(GROUND);
        c.drawBitmap(r.render(ms, ms), 0, 0, null);
        return b;
    }

    // ── The editor against the film ──────────────────────────────────────────────

    @Test public void theEditorShowsTheFilmsCaptions() throws Exception {
        CaptionStyleStore.ensureInit(app);
        // One track, boxed, against the left edge and growing down from its top.
        same("left-aligned", clip(c -> {
            Clip.CaptionBinding b = track(c, EN, "boxed", 0.3f);
            b.justify = 1;
            b.anchor = 1;
            b.boxWidthFraction = 0.6f;
        }), 1100, true, null);
        // Two languages on one clip; the English one is captioned while the Arabic one is open in the transcript panel.
        same("other-language-open", clip(c -> {
            track(c, EN, "pop", 0.8f);
            c.addTranscript(new NamedTranscript("Arabic", "vosk", words(AR, 8, 0)));
        }), 1100, true, null);
        // Both languages at once.
        same("two-languages", clip(c -> {
            track(c, EN, "pop", 0.8f);
            track(c, AR, "boxed", 0.25f);
        }), 1100, true, null);
        // The first track is off, the second is on.
        same("first-track-off", clip(c -> {
            track(c, EN, "pop", 0.8f).enabled = false;
            track(c, AR, "boxed", 0.25f);
        }), 1100, true, null);
        // A style change part-way, with two tracks: it is the first track's.
        same("style-change-two-tracks", clip(c -> {
            track(c, EN, "pop", 0.8f);
            track(c, AR, "pop", 0.25f);
            c.addOrUpdateCaptionStyleKeyframe(0, "pop");
            c.addOrUpdateCaptionStyleKeyframe(700, "bright");
        }), 1100, true, null);
        // ... and with its first track off it is nobody's.
        same("style-change-first-off", clip(c -> {
            track(c, EN, "pop", 0.8f).enabled = false;
            track(c, AR, "pop", 0.25f);
            c.addOrUpdateCaptionStyleKeyframe(0, "pop");
            c.addOrUpdateCaptionStyleKeyframe(700, "bright");
        }), 1100, true, null);
        report("captions-of-clips");
    }

    @Test public void theEditorShowsTheFilmsCaptionsOfSounds() throws Exception {
        CaptionStyleStore.ensureInit(app);
        // Music first, with no words; the voice over it is the captioned one.
        same("voice-over-music", clip(null, sound(1900, null, 0), sound(1900, EN, 0.8f)), 1100, true, null);
        // Two captioned sounds at once.
        same("two-sounds", clip(null, sound(1900, EN, 0.8f), sound(1900, AR, 0.25f)), 1100, true, null);
        // The voice has ended, the picture goes on: its last words go with it.
        same("sound-ended", clip(null, sound(900, EN, 0.8f)), 1500, false, null);
        same("sound-still-on", clip(null, sound(900, EN, 0.8f)), 700, true, null);
        // Words that rise in, opened from a saved project.
        AudioClip rise = sound(1900, EN, 0.8f);
        rise.setCaptionAnimPreset("RISE");
        rise.setCaptionAnimGranularity("WORD");
        rise.setCaptionAnimZones(0.5f, 0f);
        same("sound-words-rise", clip(null, rise), 330, true, null);
        // Aligned right, growing up.
        AudioClip right = sound(1900, EN, 0.8f);
        right.getCaptionBindings().get(0).justify = 2;
        right.getCaptionBindings().get(0).anchor = 2;
        right.getCaptionBindings().get(0).boxWidthFraction = 0.6f;
        same("sound-right-aligned", clip(null, right), 1100, true, null);
        report("captions-of-sounds");
    }

    /**
     * The words change while the preview stands or plays: a word made bold (the drawer's own refresh), a word split in
     * two, words moved later, and each undone. The words change underneath the captions, as Undo and Joybot do it.
     */
    @Test public void editedWordsShowAtOnce() throws Exception {
        CaptionStyleStore.ensureInit(app);
        CaptionStyle thin = CaptionStyle.fromJson(new org.json.JSONObject(
                "{\"id\":\"t-thin\",\"label\":\"t\",\"bold\":false,\"anim\":\"POP\",\"pill\":true}"));
        CaptionStyleStore.putQuietly(thin);   // the built-in ones are all bold already
        Consumer<Transcript> bold = t -> {
            for (int i = 0; i < 4; i++) {
                TranscriptWord o = t.words.get(i);
                t.words.set(i, new TranscriptWord(o.text, o.startMs, o.endMs, false, false, true));
            }
            TranscriptWord w = t.words.get(4);
            t.words.set(4, new TranscriptWord(w.text, w.startMs, w.endMs, false, false, true));
        };
        Consumer<Transcript> split = t -> {
            TranscriptWord w = t.words.get(3);
            long mid = (w.startMs + w.endMs) / 2;
            t.words.set(3, new TranscriptWord("TH", w.startMs, mid));
            t.words.add(4, new TranscriptWord("ISS", mid, w.endMs));
        };
        Consumer<Transcript> later = t -> {
            for (int i = 2; i < t.words.size(); i++) {
                TranscriptWord w = t.words.get(i);
                t.words.set(i, new TranscriptWord(w.text, w.startMs + 900, w.endMs + 900));
            }
        };
        String[] names = {"bold", "split", "moved"};
        List<Consumer<Transcript>> edits = java.util.Arrays.asList(bold, split, later);
        for (int e = 0; e < edits.size(); e++) {
            Consumer<Transcript> edit = edits.get(e);
            for (int kind = 0; kind < 3; kind++) {
                boolean audio = kind == 1, two = kind == 2;
                java.util.function.Supplier<FaditorProject> plain = () -> audio
                        ? clip(null, thin(sound(1900, EN, 0.8f)))
                        : clip(c -> { track(c, EN, "t-thin", 0.8f); if (two) track(c, AR, "pop", 0.25f); });
                String name = names[e] + (audio ? "-sound" : two ? "-two-tracks" : "-clip");
                FaditorProject after = plain.get();
                edit.accept(wordsOf(after));
                double shows = apart(MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, plain.get(), 1100)),
                        MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, after, 1100)));
                MotionEmu.log("CAPTIONS " + name + " changes " + pct(shows) + "% of the film");
                if (shows < 0.02) wrong.add(name + " changes only " + pct(shows) + "% of the film: a stale preview would pass");
                same(name, plain.get(), 1100, true, ed -> edit.accept(wordsOf(projectOf(ed))), after);
                List<TranscriptWord> old = new ArrayList<>();
                same(name + "-undone", plain.get(), 1100, true, ed -> {
                    Transcript t = wordsOf(projectOf(ed));
                    old.addAll(t.copy().words);
                    edit.accept(t);
                    tick(ed, 1100);
                    t.words.clear();
                    t.words.addAll(old);
                }, plain.get());
            }
        }
        CaptionStyleStore.delete("t-thin");
        report("captions-edited");
    }

    /** A caption's words changed while it plays are on screen within a moment. */
    @Test public void aWordEditedWhilePlayingShows() throws Exception {
        FaditorProject p = clip(c -> {
            Clip.CaptionBinding b = track(c, EN, "pop", 0.8f);
            Transcript t = c.transcriptForBinding(b).transcript;
            t.words.clear();
            t.words.add(new TranscriptWord("BEFORE", 0, 1890));
        });
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity ed = activity(sc);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed, 100));
            Thread.sleep(2000);
            Bitmap before = seen(ed);
            MotionEmu.ins().runOnMainSync(() -> ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick());
            Thread.sleep(400);
            MotionEmu.ins().runOnMainSync(() ->
                    wordsOf(projectOf(ed)).words.set(0, new TranscriptWord("AFTERWARDS", 0, 1890)));
            Thread.sleep(500);
            Bitmap after = seen(ed);
            File dir = MotionEmu.dir("captions-playing");
            MotionEmu.save(before, new File(dir, "before.png"));
            MotionEmu.save(after, new File(dir, "after.png"));
            double changed = MotionFootageTransitionTest.differs(before, after);
            MotionEmu.log("CAPTIONS edited while playing: " + pct(changed) + "% changed, lit " + pct(lit(after)) + "%");
            assertTrue("the words show", lit(after) > 0.002);
            assertTrue("the new word shows while it plays (" + pct(changed) + "% changed)", changed > 0.005);
        }
    }

    // ── A three-hour talk ────────────────────────────────────────────────────────

    /** 27,000 words: what one moment of the preview costs, and one step of the size slider, against a short clip. */
    @Test public void aThreeHourTalkKeepsUp() throws Exception {
        int n = 27_000;
        Transcript talk = words(EN, n, 0), brief = words(EN, 40, 0);
        java.util.Random rnd = new java.util.Random(4);
        for (Transcript t : new Transcript[]{talk, brief}) {
            for (int i = 0; i < t.words.size(); i++) {   // the words of a real talk: some thousands of different ones
                TranscriptWord w = t.words.get(i);
                t.words.set(i, new TranscriptWord(word(rnd), w.startMs, w.endMs));
            }
        }
        CaptionStyle fit = CaptionStyle.byId("pop").copyAs("t-fit", "f");
        fit.fitMode = CaptionStyle.FitMode.UNIFORM;
        double[] talkMs = cost(talk, fit), briefMs = cost(brief, fit);
        CaptionExportRenderer r = new CaptionExportRenderer(talk, CaptionStyle.byId("pop"), 0.5f, 0.8f, 0.06f, 0.9f, W, H);
        long at = 3_000_000L;
        r.render(at);
        long t0 = System.nanoTime();
        for (int i = 0; i < 200; i++) r.render(at + i * 33);
        double film = (System.nanoTime() - t0) / 200 / 1e6;
        String line = String.format(java.util.Locale.US,
                "CAPTIONS talk of %d words: a moment %.2f ms (short clip %.2f), a size step %.1f ms (short clip %.1f), a film frame %.2f ms",
                n, talkMs[0], briefMs[0], talkMs[1], briefMs[1], film);
        MotionEmu.log(line);
        assertTrue("a moment of a long talk costs about what a short clip's does: " + line, talkMs[0] < briefMs[0] + 1.5);
        assertTrue("a step of the size slider stays under a tenth of a second: " + line, talkMs[1] < 100);
    }

    /** {a playhead moment drawn, one size step drawn}, in ms. */
    private double[] cost(Transcript t, CaptionStyle s) {
        double[] out = new double[2];
        MotionEmu.ins().runOnMainSync(() -> {
            CaptionOverlayView v = new CaptionOverlayView(app);
            v.setData(t, s, new CaptionOverlayView.Callback() {
                @NonNull @Override public RectF getVideoContentRect() { return new RectF(0, 0, W, H); }
                @Override public void onMoved() { }
                @Override public void onTapped() { }
                @Override public void onLongPressed() { }
            });
            v.layout(0, 0, W, H);
            Canvas c = new Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
            long end = t.words.get(t.words.size() - 1).endMs;
            for (int i = 0; i < 30; i++) { v.setActiveSourceMs(end / 2 + i * 33); v.draw(c); }
            out[0] = out[1] = Double.MAX_VALUE;   // the best of several: the emulator shares its machine
            for (int batch = 0; batch < 8; batch++) {
                long t0 = System.nanoTime();
                for (int i = 0; i < 40; i++) { v.setActiveSourceMs(end / 2 + (batch * 40 + i) * 33); v.draw(c); }
                out[0] = Math.min(out[0], (System.nanoTime() - t0) / 40 / 1e6);
            }
            for (int i = 0; i < 6; i++) {
                long t0 = System.nanoTime();
                v.setSizeFraction(0.06f + 0.004f * i);
                v.draw(c);
                out[1] = Math.min(out[1], (System.nanoTime() - t0) / 1e6);
            }
        });
        return out;
    }

    private static String word(java.util.Random r) {
        int k = (int) Math.min(5000, Math.abs(r.nextGaussian()) * 1200);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2 + k % 8; i++) sb.append((char) ('a' + (k * 31 + i * 7 + k / 26) % 26));
        return sb.toString();
    }

    // ── Pieces ───────────────────────────────────────────────────────────────────

    private void same(String name, FaditorProject p, long ms, boolean shows, Consumer<FaditorEditorActivity> then)
            throws Exception {
        same(name, p, ms, shows, then, p);
    }

    /** Opens {@code p} at {@code ms}, lets {@code then} run; the captions shown are the film's of {@code filmOf}. */
    private void same(String name, FaditorProject p, long ms, boolean shows, Consumer<FaditorEditorActivity> then,
                      FaditorProject filmOf) throws Exception {
        Bitmap film = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, filmOf, ms));
        Bitmap seen = null;
        double off = 1;
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity ed = activity(sc);
            Thread.sleep(3500);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed, ms));
            Thread.sleep(1500);
            if (then != null) {
                MotionEmu.ins().runOnMainSync(() -> { then.accept(ed); tick(ed, ms); });
                Thread.sleep(500);
            }
            for (int i = 0; i < 4 && off > 0.012; i++) {
                if (i > 0) Thread.sleep(1500);
                seen = MotionOrderParityTest.small(seen(ed));
                off = apart(seen, film);
            }
        }
        File dir = MotionEmu.dir("captions-editor");
        MotionEmu.save(film, new File(dir, name + "-film.png"));
        MotionEmu.save(seen, new File(dir, name + "-preview.png"));
        String line = name + ": " + pct(off) + "% apart, film lit " + pct(lit(film)) + "%, preview lit " + pct(lit(seen)) + "%";
        MotionEmu.log("CAPTIONS " + line);
        if (off > 0.012 || shows != lit(film) > 0.002 || shows != lit(seen) > 0.002) wrong.add(line);
    }

    /** Share of the picture that differs, at a quarter of its size: letters' soft edges are not a difference. */
    private static double apart(Bitmap a, Bitmap b) {
        return MotionFootageTransitionTest.differs(half(half(a)), half(half(b)));
    }

    /** Each pixel the mean of four (a quarter in one go picks pixels instead). */
    private static Bitmap half(Bitmap b) {
        return Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
    }

    private void report(String what) {
        MotionEmu.log("CAPTIONS " + what + ": " + (wrong.isEmpty() ? "all alike" : wrong.toString()));
        assertTrue(what + ": " + wrong, wrong.isEmpty());
    }

    /** One tick of the playhead, as playing, scrubbing and an undo send it. */
    private static void tick(FaditorEditorActivity ed, long ms) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod("updateCurrentTimeDisplay", long.class);
            m.setAccessible(true);
            m.invoke(ed, ms);
        } catch (InvocationTargetException e) {
            throw new AssertionError("the tick threw", e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** The caption layers now on screen, drawn over the picture's grey at the canvas's own size, without their handles. */
    private static Bitmap seen(FaditorEditorActivity ed) {
        AtomicReference<Bitmap> out = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            RectF r;
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("computeCanvasRect");
                m.setAccessible(true);
                r = (RectF) m.invoke(ed);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(r.width())), Math.max(1, Math.round(r.height())),
                    Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(GROUND);
            c.translate(-r.left, -r.top);
            draw(ed.getWindow().getDecorView(), c);
            out.set(b);
        });
        return out.get();
    }

    private static void draw(View v, Canvas c) {
        if (v instanceof CaptionOverlayView) {
            if (!v.isShown() || v.getAlpha() == 0f) return;
            CaptionOverlayView o = (CaptionOverlayView) v;
            o.setBoxChromeActive(false);
            o.draw(c);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) draw(g.getChildAt(i), c);
        }
    }

    private static FaditorProject projectOf(FaditorEditorActivity ed) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            return (FaditorProject) f.get(ed);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** The first captioned words of the film. */
    private static Transcript wordsOf(FaditorProject p) {
        Clip c = p.getTimeline().getClip(0);
        if (!c.getTranscripts().isEmpty()) return c.getTranscripts().get(0).transcript;
        return p.getTimeline().getAudioClips().get(0).getTranscripts().get(0).transcript;
    }

    /** A grey picture of 1.9 s with what {@code more} puts on it, and these sounds. */
    private FaditorProject clip(Consumer<Clip> more, AudioClip... sounds) {
        try {
            File black = new File(app.getCacheDir(), "captions-grey.png");
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            b.eraseColor(GROUND);
            try (FileOutputStream o = new FileOutputStream(black)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            FaditorProject p = new FaditorProject("TEST captions");
            Clip c = new Clip(Uri.fromFile(black), 1900);
            c.setSourceDurationMs(60_000L);
            c.setImageClip(true);
            c.setAudioMuted(true);
            if (more != null) more.accept(c);
            p.getTimeline().addClip(c);
            for (AudioClip a : sounds) p.getTimeline().addAudioClip(a);
            return p;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static Clip.CaptionBinding track(Clip c, String[] words, String style, float y) {
        NamedTranscript nt = c.addTranscript(new NamedTranscript("words at " + y, "vosk", words(words, 8, 0)));
        Clip.CaptionBinding b = new Clip.CaptionBinding(nt.id, style, true, 0.5f, y, 0.1f, "Captions");
        c.addCaptionBinding(b);
        return b;
    }

    private static AudioClip thin(AudioClip a) {
        a.getCaptionBindings().get(0).styleId = "t-thin";
        return a;
    }

    private AudioClip sound(long lengthMs, String[] words, float y) throws RuntimeException {
        File wav = new File(app.getCacheDir(), "captions-tone.wav");
        try {
            MotionOrderParityTest.tone(wav, 4);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        AudioClip a = new AudioClip(Uri.fromFile(wav), 4000);
        a.setSourceDurationMs(4000);
        a.setInPointMs(0);
        a.setOutPointMs(lengthMs);
        a.setOffsetMs(0);
        if (words != null) {
            NamedTranscript nt = new NamedTranscript("sound words " + y, "vosk", words(words, 16, 0));
            a.addTranscript(nt);
            a.addCaptionBinding(new AudioClip.CaptionBinding(nt.id, "pop", true, 0.5f, y, 0.1f, "Captions"));
            a.setCaptionsEnabled(true);
        }
        return a;
    }

    /** {@code n} words, one every 230 ms. */
    private static Transcript words(String[] from, int n, long startMs) {
        Transcript t = new Transcript();
        for (int i = 0; i < n; i++) t.words.add(new TranscriptWord(from[i % from.length], startMs + i * 230L, startMs + i * 230L + 215));
        return t;
    }

    private ActivityScenario<FaditorEditorActivity> open(FaditorProject p) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        return ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()));
    }

    private static FaditorEditorActivity activity(ActivityScenario<FaditorEditorActivity> sc) {
        AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
        sc.onActivity(ed::set);
        return ed.get();
    }

    /** Share of pixels brighter than the ground. */
    private static double lit(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), hit = 0;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int p : px) if (Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))) > 160) hit++;
        return hit / (double) px.length;
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}

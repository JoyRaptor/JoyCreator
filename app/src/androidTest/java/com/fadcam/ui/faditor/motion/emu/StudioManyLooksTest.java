package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.transcript.CaptionOverlayView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Looks under hard use (12-24): twenty on one film; a sprite sheet, a title, captions and a lyric look at one moment; and
 * a film whose look, fonts and caption style are gone. The paused preview shows what the film's own frame shows.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioManyLooksTest {
    static final String[] LOOKS = {"sound-city", "disco-ocean", "glass-peaks", "record-hop", "trap-halo",
            "halo-lyrics", "lyric-flight", "spiral-banner", "tunnel-ticker", "smoke-words", "weaving-ribbon", "neon-drive",
            "written-in-stars", "firework-words", "northern-lights", "outrun", "phosphor", "mandala", "neon-bars", "hypno"};

    private final Context app = MotionEmu.ins().getTargetContext();

    @Test public void twentyLooksOnOneFilm() throws Exception {
        File dir = MotionEmu.dir("many-looks");
        FaditorProject p = twenty(0, LOOKS.length - 1), bare = twenty(0, -1);
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Bitmap[] seen = new Bitmap[LOOKS.length];
        List<String> wrong = new ArrayList<>();
        long heap0;
        long heap1;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(
                new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()))) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(5000);
            hearAll(p, ed.get());
            heap0 = android.os.Debug.getNativeHeapAllocatedSize();
            for (int i = 0; i < LOOKS.length; i++) {
                final long ms = i * 1000L + 500;
                MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), ms));
                Bitmap last = null;
                for (int k = 0; k < 8 && seen[i] == null; k++) {
                    Thread.sleep(1500);
                    Bitmap now = MotionOrderParityTest.halved(MotionOrderParityTest.previewOnScreen(ed.get()));
                    if (last != null && k > 1 && MotionFootageTransitionTest.differs(now, last) < 0.002) seen[i] = now;
                    last = now;
                }
                if (seen[i] == null) seen[i] = last;
            }
            heap1 = android.os.Debug.getNativeHeapAllocatedSize();
        }
        Bitmap none = MotionOrderParityTest.halved(film(bare, bare, 500));
        List<String> tooSlow = new ArrayList<>();
        for (int i = 0; i < LOOKS.length; i++) {
            Bitmap film;
            try {
                // With the one before it only: a frame is reached through all that came earlier.
                film = MotionOrderParityTest.halved(film(twenty(Math.max(0, i - 1), i), twenty(i, i), i * 1000L + 500));
            } catch (androidx.media3.transformer.ExportException e) {
                if (!(e.getCause() instanceof IllegalStateException)) throw e;
                tooSlow.add(LOOKS[i]);
                continue;
            }
            MotionEmu.save(seen[i], new File(dir, i + "-" + LOOKS[i] + "-preview.png"));
            MotionEmu.save(film, new File(dir, i + "-" + LOOKS[i] + "-film.png"));
            double inFilm = MotionFootageTransitionTest.differs(film, none), inSeen = MotionFootageTransitionTest.differs(seen[i], none);
            double apart = MotionFootageTransitionTest.differs(filmsOwn(seen[i], false), filmsOwn(film, false));
            String line = LOOKS[i] + ": covers " + pct(inFilm) + "% of the film, " + pct(inSeen) + "% of the preview; "
                    + pct(apart) + "% apart at quarter size";
            MotionEmu.log("LOOKS " + line);
            if (inFilm < 0.005) {   // it stays wrong; is it so without the look before it?
                Bitmap alone = MotionOrderParityTest.halved(MotionFootageTransitionTest.render(app, twenty(i, i), i * 1000L + 500));
                MotionEmu.save(alone, new File(dir, i + "-" + LOOKS[i] + "-film-alone.png"));
                MotionEmu.log("LOOKS " + LOOKS[i] + " filmed blank; alone it covers " + pct(MotionFootageTransitionTest.differs(alone, none)) + "%");
            }
            if (inFilm < 0.005 || apart > 0.03 || Math.abs(inSeen - inFilm) > Math.max(0.03, 0.35 * inFilm)) wrong.add(line);
        }
        MotionEmu.log("LOOKS native memory over twenty looks: " + heap0 / 1048576 + " -> " + heap1 / 1048576 + " MB");
        MotionEmu.log("LOOKS not filmed, too slow for the emulator: " + tooSlow);
        assertTrue(wrong.toString(), wrong.isEmpty());
        assertTrue("twelve looks or more were compared, not " + tooSlow, tooSlow.size() <= LOOKS.length - 12);
        assertTrue("twenty looks do not pile up in memory: " + (heap1 - heap0) / 1048576 + " MB", heap1 - heap0 < 250L << 20);
    }

    @Test public void aSheetATitleCaptionsAndALyricLookAtOneMoment() throws Exception {
        compare("one-moment", crowded("lyric-flight", null, "boxed", true), crowded(null, null, "boxed", false), 0.03);
    }

    /** The look, the title's font and the captions' style are all gone: both sides fall back to the same things. */
    @Test public void goneLooksAndFontsFallBackAlike() throws Exception {
        compare("gone", crowded("no-such-look", "file:/data/local/tmp/no-such-font.ttf", "custom_no_such_style", true),
                crowded(null, null, "boxed", false), 0.03);
    }

    private void compare(String name, FaditorProject p, FaditorProject bare, double limit) throws Exception {
        File dir = MotionEmu.dir("many-looks");
        Bitmap seen = MotionOrderParityTest.previewAfter(app, p, ed -> {
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed, 1000));
            MotionOrderParityTest.sleepQuietly(1500);
            MotionEmu.ins().runOnMainSync(() -> handlesOff(ed.getWindow().getDecorView()));
        }, new long[1]);
        Bitmap film = MotionOrderParityTest.halved(film(p, p, 1000));
        Bitmap none = MotionOrderParityTest.halved(film(bare, bare, 1000));
        MotionEmu.save(seen, new File(dir, name + "-preview.png"));
        MotionEmu.save(film, new File(dir, name + "-film.png"));
        double inFilm = MotionFootageTransitionTest.differs(film, none);
        double apart = MotionFootageTransitionTest.differs(filmsOwn(seen, name.equals("gone")), filmsOwn(film, name.equals("gone")));
        String line = name + ": all of it covers " + pct(inFilm) + "% of the film; preview and film " + pct(apart)
                + "% apart at quarter size, " + pct(MotionFootageTransitionTest.differs(seen, film)) + "% at full size";
        MotionEmu.log("LOOKS " + line);
        assertTrue(line, inFilm > 0.05 && apart < limit);
    }

    /** Quarter size, each pixel the mean of its own, without the editor's sound meter and its note over a look that is gone. */
    private static Bitmap filmsOwn(Bitmap from, boolean note) {
        Bitmap b = from.copy(Bitmap.Config.ARGB_8888, true);
        int w = b.getWidth(), h = b.getHeight();
        Canvas c = new Canvas(b);
        android.graphics.Paint black = new android.graphics.Paint();
        c.drawRect(0.95f * w, 0, w, 0.23f * h, black);
        if (note) c.drawRect(0.05f * w, 0.21f * h, 0.62f * w, 0.33f * h, black);
        return Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, w / 2, h / 2, true), w / 4, h / 4, true);
    }

    /**
     * The film's own frame. The emulator's software encoder gives up when a picture takes its software GPU over a
     * second ("Timed out waiting on input fence"), as a heavy look's first frame may: asked once more, only for that.
     */
    /** {@code p}'s frame, or if the emulator's encoder gives up on it, {@code lighter}'s: the look on its own. */
    private Bitmap film(FaditorProject p, FaditorProject lighter, long ms) throws Exception {
        for (int go = 1; ; go++) {
            try {
                return MotionFootageTransitionTest.render(app, go == 1 ? p : lighter, ms);
            } catch (androidx.media3.transformer.ExportException e) {
                MotionEmu.log("LOOKS film at " + ms + " ms, go " + go + ": " + e.getErrorCodeName() + " " + e.getCause());
                if (go == 2 || !(e.getCause() instanceof IllegalStateException)) throw e;
                Thread.sleep(3000);
            }
        }
    }

    /** Until the first look can hear its song: a slow emulator takes many seconds, and draws it deaf before that. */
    private static void hearAll(FaditorProject p, FaditorEditorActivity ed) throws Exception {
        android.net.Uri song = p.getTimeline().getAudioClips().get(0).getSourceUri();
        java.lang.reflect.Method ready = Class.forName("com.fadcam.vislab.studio.SoundHits").getDeclaredMethod("ready", android.net.Uri.class);
        ready.setAccessible(true);
        MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed, 500));
        for (int i = 0; i < 90 && !(Boolean) ready.invoke(null, song); i++) Thread.sleep(1000);
        assertTrue("the song is heard", (Boolean) ready.invoke(null, song));
        Thread.sleep(2000);
    }

    private static void handlesOff(View v) {
        if (v instanceof CaptionOverlayView) ((CaptionOverlayView) v).setBoxChromeActive(false);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) handlesOff(((ViewGroup) v).getChildAt(i));
    }

    /** Black for {@code ms}, over a song with words. */
    private FaditorProject song(String name, long ms) throws Exception {
        File black = new File(app.getCacheDir(), "many-looks-black.png");
        File tone = new File(app.getCacheDir(), "many-looks-tone.wav");
        MotionOrderParityTest.solid(black, Color.BLACK, 640, 360);
        int s = (int) (ms / 1000) + 5;
        MotionOrderParityTest.tone(tone, s);
        FaditorProject p = MotionOrderParityTest.lyricProject(black, tone, false);
        p.setName("TEST " + name);
        Clip c = p.getTimeline().getClip(0);
        c.setOutPointMs(ms);
        AudioClip a = p.getTimeline().getAudioClips().get(0);
        a.setSourceDurationMs(s * 1000L);
        a.setOutPointMs(2500 + ms);
        com.fadcam.ui.faditor.transcript.Transcript t = a.getTranscript();
        String[] words = {"LIGHT", "YEARS", "AWAY", "WE", "FLY", "PAST", "THE", "STARS"};
        for (int i = t.words.size(); i * 250L < s * 1000L; i++) {
            t.words.add(new com.fadcam.ui.faditor.transcript.TranscriptWord(words[i % words.length], i * 250L, i * 250L + 240));
        }
        return p;
    }

    /** Looks {@code first} to {@code last}, each in its own second of the twenty. */
    private FaditorProject twenty(int first, int last) throws Exception {
        FaditorProject p = song("twenty looks", LOOKS.length * 1000L);
        String heard = p.getTimeline().getAudioClips().get(0).getId();
        for (int i = first; i <= last; i++) {
            p.getTimeline().addWaveformOverlay(look("look-" + i, heard, i * 1000L, (i + 1) * 1000L, LOOKS[i], 0.5f, 0.6f));
        }
        return p;
    }

    private static WaveformOverlayInstance look(String id, String heard, long from, long to, String look, float y, float h) {
        WaveformOverlayInstance wf = new WaveformOverlayInstance(id, "joy_retro_grid");
        wf.setAudioSourceRef(heard);
        wf.setTimeRange(from, to);
        wf.setCenter(0.5f, y);
        wf.setSize(0.9f, h);
        wf.setVisLook(look);
        return wf;
    }

    /** With {@code all}: a lyric look, a sheet's running cells, a title and the song's captions, all from 0 to 1.9 s. */
    private FaditorProject crowded(String look, String font, String captions, boolean all) throws Exception {
        FaditorProject p = song("one moment " + look, 1900);
        if (!all) return p;
        AudioClip a = p.getTimeline().getAudioClips().get(0);
        p.getTimeline().addWaveformOverlay(look("lyric", a.getId(), 0, 1900, look, 0.45f, 0.5f));
        File cells = new File(app.getCacheDir(), "many-looks-cells.png");
        Bitmap art = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(art);
        c.save();
        c.clipRect(0, 0, 100, 100);
        c.drawColor(Color.rgb(40, 220, 60));
        c.restore();
        c.clipRect(100, 0, 200, 100);
        c.drawColor(Color.rgb(230, 40, 200));
        try (FileOutputStream out = new FileOutputStream(cells)) { art.compress(Bitmap.CompressFormat.PNG, 100, out); }
        SpriteSheet sheet = new SpriteSheet("many-looks-cells", "Cells", Uri.fromFile(cells).toString());
        sheet.setGrid(2, 1);
        SpriteSheet.Preset blink = new SpriteSheet.Preset("blink", "Blink");
        blink.fps = 1.5f;
        blink.frames.add(0);
        blink.frames.add(1);
        sheet.getPresets().add(blink);
        p.getSpriteSheets().add(sheet);
        SpriteOverlayItem s = SpriteOverlayItem.create(sheet.getId());
        s.getFrameTrack().put(FrameTrack.Key.ofPreset(0, "blink"));
        s.setTimeRange(0, 1900);
        s.setSizeFraction(0.25f);
        s.setCenter(0.2f, 0.25f);
        s.setLayerId("sheet");
        p.getTimeline().addSpriteOverlay(s);
        TextOverlayItem title = new TextOverlayItem("Title سلام", Color.WHITE, 0.65f, 0.2f, 0.14f, 0f);
        title.setTimeRange(0, 1900);
        title.setLayerId("title");
        if (font != null) title.setFontFamily(font);
        p.getTimeline().addTextOverlay(title);
        a.addCaptionBinding(new AudioClip.CaptionBinding(a.getTranscripts().get(0).id, captions, true, 0.5f, 0.85f, 0.09f, "Captions"));
        a.setCaptionsEnabled(true);
        return p;
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}

package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/**
 * STATE walk, STU-maskwhere piece 1: a mask on a VISUALIZER, set with the Mask tab's own buttons. Alone, one Undo step a visit and
 * still there after leaving and opening again. With two pictures over it, and mixed in with Difference, it is walked in
 * StateWalkMaskVisualizerStackTest and StateWalkMaskVisualizerBlendTest. A visualizer always lies right over the film, so inside the
 * mask it shows and outside it the film does, in the paused preview and in the film that comes out.
 *
 * <p>The song is steady tones, so the look is the same picture at a moment however it was reached. The film is judged against a film
 * without the mask. The look is a smooth one: the fine pattern of "hypno" comes out of the film's own packing a little different when
 * there is less else in the picture (StateWalkMaskVisualizerRoadsTest has the figures), and that is not the thing under test.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerTest {
    private static final long[] AT = {500, 2000, 3500};
    private static final int WIDE = 40, HIGH = 36;

    /** A mono song: silence, or {@code tones}: two dozen steady ones from 60 Hz to 12 kHz, so that every bar of a spectrum stands. */
    static File song(boolean tones, int seconds) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-" + (tones ? "tones" : "silence") + seconds + ".wav");
        int rate = 48000, n = rate * seconds;
        ByteBuffer o = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        o.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        o.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        o.put("data".getBytes("US-ASCII")).putInt(n * 2);
        for (int i = 0; tones && i < n; i++) {
            double v = 0;
            for (int k = 0; k < 24; k++) v += Math.sin(2 * Math.PI * 60 * Math.pow(200, k / 23.0) * i / rate + k * k);
            o.putShort((short) (v / 24 * 30000));
        }
        try (FileOutputStream s = new FileOutputStream(f)) { s.write(o.array()); }
        return f;
    }

    /** With {@code stack}: a yellow picture moving across over it, and a green one mixed in with Multiply over both. {@code blend}: how the visualizer itself is mixed in. */
    private static FaditorProject film(String name, boolean visualizer, boolean stack, String blend) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask visualizer " + name, 4000);
        AudioClip song = new AudioClip(Uri.fromFile(song(true, 5)), 5000);
        song.setOutPointMs(4000);
        p.getTimeline().addAudioClip(song);
        if (stack) {
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "yellow", StateWalkMaskHand.YELLOW, 0.25f, 0.5f, 0.3f, 1, 0, 4000), StateWalkMaskHand.X, 0.25f, 0.55f);
            TextOverlayItem over = StateWalkMaskHand.picture(p, "green", StateWalkMaskHand.GREEN, 0.68f, 0.3f, 0.25f, 9, 0, 4000);
            over.setOverlayBlendMode(BlendModes.MULTIPLY);
            StateWalkMaskHand.slides(over, KeyframeSet.Y, 0.3f, 0.7f);
        }
        if (visualizer) visualizer(p, song, "neon-bars", 4000).setOverlayBlendMode(blend);
        return p;
    }

    static WaveformOverlayInstance visualizer(FaditorProject p, AudioClip song, String look, long ms) {
        WaveformOverlayInstance w = new WaveformOverlayInstance("walk-viz", "joy_retro_grid");
        w.setAudioSourceRef(song.getId());
        w.setTimeRange(0, ms);
        w.setCenter(0.5f, 0.5f);
        w.setSize(0.8f, 0.6f);
        w.setVisLook(look);
        p.getTimeline().addWaveformOverlay(w);
        return w;
    }

    /** A look is drawn on a thread of its own, and a slow machine takes seconds for one: time for it before the picture is read. */
    static Bitmap[] previews(StateWalkMaskHand h, String name) throws Exception {
        Bitmap[] b = new Bitmap[AT.length];
        for (int i = 0; i < AT.length; i++) {
            h.letGo();
            h.playhead(AT[i]);
            Look.sleep(4000);
            b[i] = h.preview(AT[i], name);
        }
        return b;
    }

    static Bitmap[] frames(StateWalkMaskHand h, String film, String name) throws Exception {
        Bitmap[] b = new Bitmap[AT.length];
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (int i = 0; i < AT.length; i++) {
                Bitmap f = r.getFrameAtTime(AT[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                if (f == null) throw new AssertionError("no frame at " + AT[i] + " in " + name);
                b[i] = Bitmap.createScaledBitmap(f.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                h.save(b[i], name + "-film-" + AT[i]);
            }
        } finally { r.release(); }
        return b;
    }

    static void judge(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] with, Bitmap[] without) {
        RectF mask = StateWalkMaskHand.mask(50, 50, WIDE, HIGH);
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(what + "-" + AT[i], () -> h.masked(what + "-" + AT[k], seen[k], with[k], without[k], mask, false));
        }
    }

    /** A tap in the picture does not choose a visualizer (run 53173527787): chosen on its lane, then the double tap on it that opens its drawer. */
    private static void tab(StateWalkMaskHand h) {
        h.playhead(2000);
        Look.main(() -> ((EditorTimelineView) Look.get(h.a, "editorTimeline")).selectLayerItemById("walk-viz"));
        Look.sleep(1500);
        h.touchPictureTwice(0.5f, 0.5f);
        boolean[] up = {false};
        for (int i = 0; i < 40 && !up[0]; i++) {
            Look.sleep(200);
            Look.main(() -> { ObjectDrawer d = (ObjectDrawer) Look.get(h.a, "objectDrawer"); up[0] = d != null && d.isShowing(); });
        }
        if (!up[0]) throw new AssertionError("a double tap on the chosen visualizer did not open its drawer");
        Look.sleep(900);
        h.tab("Mask");
    }

    static void mask(StateWalkMaskHand h) throws Exception {
        tab(h);
        h.addShape(50, 50, WIDE, HIGH);
        h.look.step("the-mask-starts-inside", () -> { if (!h.ticked(StateWalkMaskHand.INSIDE)) throw new AssertionError("a new mask cuts a hole"); });
        h.tick(StateWalkMaskHand.INSIDE, true);
        h.look.shot("mask-set");
        h.closeDrawer();
    }

    /** The number the saved project carries: from 18 on an app from before the mask opens it read-only. */
    private static void stamped(StateWalkMaskHand h, String when, boolean closed) throws Exception {
        Look.sleep(4000);   // saved by itself
        File f = new File(new ProjectStorage(Look.app()).projectDir(h.project().getId()), "project.json");
        int is = new JSONObject(new String(Files.readAllBytes(f.toPath()), "UTF-8")).getInt("schemaVersion");
        h.look.info(when + ": the saved project is version " + is);
        if (is >= 18 != closed) throw new AssertionError(when + ": the saved project is version " + is);
    }

    @Test public void aloneUndoneAndOpenedAgain() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-viz")) {
            h.open(film("without", false, false, BlendModes.NORMAL));
            Bitmap[] without = previews(h, "0-without");
            h.open(film("with", true, false, BlendModes.NORMAL));
            Bitmap[] with = previews(h, "1-unmasked");
            Bitmap[] filmWith = frames(h, h.export(), "1-unmasked");
            int before = h.steps();
            mask(h);
            h.look.step("2-one-step", () -> { if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps of Undo for one visit to the tab"); });
            judge(h, "2-masked", previews(h, "2-masked"), with, without);
            h.look.step("2-saved-for-this-app-only", () -> stamped(h, "with a mask", true));
            h.look.step("3-undone", () -> { h.undoTo(before); h.same("3-undone", previews(h, "3-undone")[1], with[1]); });
            h.look.step("3-undone-open-to-older-apps", () -> stamped(h, "the first mask undone", false));
            h.look.step("3-done-again", () -> h.redoTo(before + 1));
            Look.sleep(3000);   // saved by itself
            h.leaveAndReopen();
            judge(h, "4-opened-again", previews(h, "4-opened-again"), with, without);
            h.look.step("5-the-film", () -> judge(h, "5-film", frames(h, h.export(), "5-masked"), filmWith, without));
            h.look.step("6-taken-off", () -> {
                tab(h);
                h.pressInDrawer("Remove this shape");
                h.closeDrawer();
                stamped(h, "the mask taken off", false);
                h.same("6-taken-off", previews(h, "6-taken-off")[1], with[1]);
            });
            h.end();
        }
    }

    /** The bar at the picture's top right corner, which grows with the number of lanes, is Studio's own and lies over the picture. */
    private static Bitmap[] noBar(Bitmap[] seen) {
        for (int i = 0; i < seen.length; i++) {
            seen[i] = seen[i].copy(Bitmap.Config.ARGB_8888, true);
            for (int y = 0; y < 32; y++) for (int x = 300; x < StateWalkMaskHand.W; x++) seen[i].setPixel(x, y, 0xFF000000);
        }
        return seen;
    }

    /** The film is judged by films: a picture's soft rim is not the same in the preview, mask or none. */
    static void stacked(String group, String blend) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            h.open(film("stack without", false, true, blend));
            Bitmap[] without = noBar(previews(h, "0-without")), filmWithout = frames(h, h.export(), "0-without");
            h.open(film("stack with", true, true, blend));
            Bitmap[] with = noBar(previews(h, "1-unmasked"));
            Bitmap[] filmWith = frames(h, h.export(), "1-unmasked");
            mask(h);
            judge(h, "2-masked", noBar(previews(h, "2-masked")), with, without);
            h.look.step("3-the-film", () -> judge(h, "3-film", frames(h, h.export(), "3-masked"), filmWith, filmWithout));
            h.end();
        }
    }
}

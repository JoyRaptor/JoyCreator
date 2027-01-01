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

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * STATE walk, STU-maskwhere piece 2: a mask on a VISUALIZER, set with the Mask tab's own buttons. Alone, one Undo step a visit and
 * still there after leaving and opening again; in the middle of a stack, a yellow picture on its way across under it and a green one
 * mixed in with Multiply over it; and mixed in with Difference itself. Inside the mask the visualizer shows, outside it what lies
 * under it, in the paused preview and in the film.
 *
 * <p>The song is silent, so the look is the same picture at a moment however it was reached. The film is judged against a film
 * without the mask: a look is drawn at another size there than in the editor, and that is not the thing under test.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerTest {
    private static final long[] AT = {500, 2000, 3500};
    private static final int WIDE = 40, HIGH = 36;

    private static File silence() throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-silence.wav");
        int rate = 48000, n = rate * 5;
        ByteBuffer o = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        o.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        o.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        o.put("data".getBytes("US-ASCII")).putInt(n * 2);
        try (FileOutputStream s = new FileOutputStream(f)) { s.write(o.array()); }
        return f;
    }

    /** With {@code stack}: a yellow picture moving under it, a green one over it. {@code blend}: how the visualizer itself is mixed in. */
    private static FaditorProject film(String name, boolean visualizer, boolean stack, String blend) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask visualizer " + name, 4000);
        AudioClip song = new AudioClip(Uri.fromFile(silence()), 5000);
        song.setOutPointMs(4000);
        p.getTimeline().addAudioClip(song);
        if (stack) {
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.25f, 0.5f, 0.3f, 1, 0, 4000), StateWalkMaskHand.X, 0.25f, 0.55f);
            TextOverlayItem over = StateWalkMaskHand.picture(p, "over", StateWalkMaskHand.GREEN, 0.68f, 0.3f, 0.25f, 9, 0, 4000);
            over.setOverlayBlendMode(BlendModes.MULTIPLY);
            StateWalkMaskHand.slides(over, KeyframeSet.Y, 0.3f, 0.7f);
        }
        if (visualizer) {
            WaveformOverlayInstance w = new WaveformOverlayInstance("walk-viz", "joy_retro_grid");
            w.setAudioSourceRef(song.getId());
            w.setTimeRange(0, 4000);
            w.setCenter(0.5f, 0.5f);
            w.setSize(0.8f, 0.6f);
            w.setVisLook("hypno");
            w.setOverlayBlendMode(blend);
            p.getTimeline().addWaveformOverlay(w);
        }
        return p;
    }

    /** A look is drawn on a thread of its own, and a slow machine takes seconds for one: time for it before the picture is read. */
    private static Bitmap[] previews(StateWalkMaskHand h, String name) throws Exception {
        Bitmap[] b = new Bitmap[AT.length];
        for (int i = 0; i < AT.length; i++) {
            h.letGo();
            h.playhead(AT[i]);
            Look.sleep(4000);
            b[i] = h.preview(AT[i], name);
        }
        return b;
    }

    private static Bitmap[] frames(StateWalkMaskHand h, String film, String name) throws Exception {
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

    private static void judge(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] with, Bitmap[] without) {
        RectF mask = StateWalkMaskHand.mask(50, 50, WIDE, HIGH);
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(what + "-" + AT[i], () -> h.masked(what + "-" + AT[k], seen[k], with[k], without[k], mask, false));
        }
    }

    /** Chosen by a tap on it, its drawer by a double tap, then the Mask tab. */
    private static void mask(StateWalkMaskHand h) throws Exception {
        h.playhead(2000);
        h.maskTab("walk-viz", 0.5f, 0.5f, true);
        h.addMask(50, 50, WIDE, HIGH);
        h.look.shot("mask-set");
        h.closeDrawer();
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
            h.look.step("3-undone", () -> { h.undoTo(before); h.same("3-undone", previews(h, "3-undone")[1], with[1]); });
            h.look.step("3-done-again", () -> h.redoTo(before + 1));
            Look.sleep(3000);   // saved by itself
            h.leaveAndReopen();
            judge(h, "4-opened-again", previews(h, "4-opened-again"), with, without);
            h.look.step("5-the-film", () -> judge(h, "5-film", frames(h, h.export(), "5-masked"), filmWith, without));
            h.end();
        }
    }

    @Test public void whatLiesOverAndUnderStaysAsItWas() throws Exception { stacked("walk-mask-viz-stack", BlendModes.NORMAL); }

    @Test public void mixedInWithDifference() throws Exception { stacked("walk-mask-viz-blend", BlendModes.DIFFERENCE); }

    private static void stacked(String group, String blend) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            h.open(film("stack without", false, true, blend));
            Bitmap[] without = previews(h, "0-without");
            h.open(film("stack with", true, true, blend));
            Bitmap[] with = previews(h, "1-unmasked");
            Bitmap[] filmWith = frames(h, h.export(), "1-unmasked");
            mask(h);
            judge(h, "2-masked", previews(h, "2-masked"), with, without);
            h.look.step("3-the-film", () -> judge(h, "3-film", frames(h, h.export(), "3-masked"), filmWith, without));
            h.end();
        }
    }
}

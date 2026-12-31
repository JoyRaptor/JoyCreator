package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Map;

/**
 * A still picture moved from the film up to a layer (the Move drawer's arrow): 4 s of film, 2 s of a red picture, 4 s of film. On
 * the film the red shows. On the layer it lies over the film at the same 2 s, so the preview and the exported film both have to
 * show it there, and nowhere else.
 */
@RunWith(AndroidJUnit4.class)
public final class StillToLayerWalkTest {
    @Test public void stillToALayer() throws Exception {
        SoundWalkRig w = new SoundWalkRig("still-to-layer");
        FaditorProject from = w.project(), p = new FaditorProject("TEST still to layer");
        Clip red = new Clip(SolidColourFile.ensure(w.app, Color.RED, 0f), 2000);
        red.setImageClip(true);
        red.setAudioMuted(true);
        p.getTimeline().addClip(from.getTimeline().getClip(0));
        p.getTimeline().addClip(red);
        p.getTimeline().addClip(from.getTimeline().getClip(1));
        w.open(p);
        w.step("on the film", () -> {
            double in = red(w, 5), out = red(w, 2);
            w.shot("on-the-film");
            w.check(in > 0.3 && out < 0.01, "the red picture shows in its 2 s and not before: " + in + " of the preview at 5 s, " + out + " at 2 s");
        });
        w.step("up to a layer", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_move);
            w.shot("move-drawer");
            w.tap(R.id.move_layer_up);
            Emu.sleep(2000);
            Emu.shell("input keyevent 4");
            Emu.sleep(1500);
            w.check(SoundWalkRig.ui(() -> w.timeline().getClipCount() == 2 && w.timeline().getOverlayClips().size() == 1
                    && w.timeline().getOverlayClips().get(0).getOverlayStartMs() == 4000), "it lies on a layer now, from 4 s on");
            double in = red(w, 5);
            w.shot("on-a-layer-5s");
            double out = red(w, 2);
            w.check(in > 0.01, "the preview shows it at 5 s: " + in + " of the preview is red");
            w.check(out < 0.01, "and not at 2 s: " + out);
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("on-a-layer");
            double in = 0, out = 0;
            for (Map.Entry<Long, Bitmap> e : f.looks.entrySet()) {
                if (e.getValue() == null) continue;
                double s = e.getKey() / 1e6, r = red(e.getValue());
                w.say(String.format(java.util.Locale.US, "INFO  film at %.2f s: %.3f red", s, r));
                if (s > 4.1 && s < 5.9) {
                    if (r >= in) Emu.save(e.getValue(), new java.io.File(w.out, "film-in-its-2s.png"));
                    in = Math.max(in, r);
                } else if (s < 3.9 || s > 6.1) out = Math.max(out, r);
            }
            // The test film has a little red of its own, about a hundredth of the picture.
            w.check(in > out + 0.02, "the exported film shows it in its 2 s: " + in + " of the picture is red, " + out + " outside them");
            w.check(out < 0.02, "and nowhere else: " + out);
        });
        w.step("one Undo", () -> {
            w.undo();
            Emu.sleep(1500);
            double in = red(w, 5);
            w.check(SoundWalkRig.ui(() -> w.timeline().getClipCount() == 3 && w.timeline().getOverlayClips().isEmpty()) && in > 0.3,
                    "puts it back on the film, and it shows again: " + in);
        });
        w.end();
    }

    /** How much of the preview is red with the playhead at a moment. */
    private static double red(SoundWalkRig w, double second) throws Exception {
        w.goTo(second);
        Emu.sleep(2500);
        Rect r = w.place(w.see("the preview", v -> v.getId() == R.id.player_container, 5000));
        Bitmap b = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight())) throw new AssertionError("the preview is off the screen: " + r);
        return red(Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()));
    }

    private static double red(Bitmap b) {
        int n = 0, all = 0;
        for (int x = 0; x < b.getWidth(); x += 2) for (int y = 0; y < b.getHeight(); y += 2) {
            int c = b.getPixel(x, y);
            all++;
            if (Color.red(c) > 170 && Color.green(c) < 90 && Color.blue(c) < 90) n++;
        }
        return n / (double) all;
    }
}

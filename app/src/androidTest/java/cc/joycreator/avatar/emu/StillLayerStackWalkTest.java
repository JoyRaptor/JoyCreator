package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Map;

/**
 * Still pictures on layers together with a video on a layer: a red one over the video from 1 to 3 s shows, one under it from 5 to
 * 7 s is hidden by it, in the preview and in the exported film. Once plain, once with an effect on the video (the editor then draws
 * its layers another way).
 */
@RunWith(AndroidJUnit4.class)
public final class StillLayerStackWalkTest {
    @Test public void plain() throws Exception { stack(false); }

    @Test public void withAnEffect() throws Exception { stack(true); }

    private void stack(boolean effect) throws Exception {
        SoundWalkRig w = new SoundWalkRig("still-stack" + (effect ? "-effect" : ""));
        FaditorProject from = w.project(), p = new FaditorProject("TEST still stack " + effect);
        for (int i = 0; i < 2; i++) p.getTimeline().addClip(from.getTimeline().getClip(i));
        Clip video = new Clip(from.getTimeline().getClip(0).getSourceUri(), 8000);
        video.setAudioMuted(true);
        if (effect) {
            FxStack fx = new FxStack();
            fx.add("invert");
            video.setFx(fx);
        }
        lay(p, video, "video", 2, 0, 0.6f);
        for (int i = 0; i < 2; i++) {
            Clip red = new Clip(SolidColourFile.ensure(w.app, Color.RED, 0f), 2000);
            red.setImageClip(true);
            red.setAudioMuted(true);
            lay(p, red, i == 0 ? "over" : "under", i == 0 ? 3 : 1, 1000 + 4000 * i, 0.3f);
        }
        w.open(p);
        w.step("in the preview", () -> {
            double over = red(w, 2);
            w.shot("over");
            double none = red(w, 4), under = red(w, 6);
            w.shot("under");
            w.check(over > none + 0.02, "the picture over the video shows at 2 s: " + over + " of the preview is red, " + none + " without it");
            w.check(under < none + 0.01, "the one under the video is hidden by it at 6 s: " + under);
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("stack");
            double over = 0, none = 0, under = 0;
            for (Map.Entry<Long, Bitmap> e : f.looks.entrySet()) {
                if (e.getValue() == null) continue;
                double s = e.getKey() / 1e6, r = red(e.getValue());
                if (s > 1.2 && s < 2.8) over = Math.max(over, r);
                else if (s > 3.2 && s < 4.8) none = Math.max(none, r);
                else if (s > 5.2 && s < 6.8) under = Math.max(under, r);
            }
            w.check(over > none + 0.04, "the picture over the video is in the film: " + over + " is red, " + none + " without it");
            w.check(under < none + 0.01, "the one under the video is hidden there too: " + under);
        });
        w.end();
    }

    private static void lay(FaditorProject p, Clip c, String lane, int height, long from, float size) {
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(0, size, Easing.LINEAR);
        c.setOverlayTransform(at);
        c.setLayerId(lane);
        c.setOverlayStartMs(from);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags(lane).zIndex = height;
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
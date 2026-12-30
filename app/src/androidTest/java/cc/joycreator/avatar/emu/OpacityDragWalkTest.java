package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STU-w-voldrag: the Opacity tool by dragging on it, as SoundWalkVolumeTest does for Volume. A film clip at a quarter on the panel's
 * slider, then dragged up by half an inch: a quarter more, nothing else opens, one Undo; and the film is that faint there only.
 */
@RunWith(AndroidJUnit4.class)
public final class OpacityDragWalkTest {
    @Test public void opacity() throws Exception {
        SoundWalkRig w = new SoundWalkRig("opacity-drag");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        double[] low = {1}, set = {1};
        w.step("a quarter on the slider, a half by dragging", () -> {
            w.pickClip(0);
            w.tap(R.id.tool_opacity);
            Rect s = w.place(w.see("the opacity slider", v -> v.getId() == R.id.opacity_slider, 5000));
            float side = 16 * w.app.getResources().getDisplayMetrics().density;
            SoundWalkRig.tapAt(s.left + side + 0.25f * (s.width() - 2 * side), s.exactCenterY());
            Emu.sleep(900);
            w.tap(R.id.opacity_drawer_close);
            low[0] = opacity(w, 0);
            w.check(Math.abs(low[0] - 0.25) < 0.06, "the slider set about a quarter: " + low[0]);
            Rect r = w.place(w.see("Opacity", v -> v.getId() == R.id.tool_opacity, 5000));
            float inch = w.app.getResources().getDisplayMetrics().densityDpi;
            Emu.drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() - inch / 2, 400, 300);
            Emu.sleep(1200);
            w.shot("dragged");
            boolean sheet = w.look(v -> SoundWalkRig.says(v, "=All tools"), 1500) != null;
            set[0] = opacity(w, 0);
            w.check(!sheet, "the drag changes the opacity and opens nothing: " + (sheet ? "All tools came up over the editor" : "nothing came up") + ", opacity " + set[0]);
            if (sheet) {
                Emu.shell("input keyevent 4");
                Emu.sleep(1500);
            }
            w.check(Math.abs(set[0] - low[0] - 0.25) < 0.03, "half an inch is a quarter more: from " + low[0] + " to " + set[0]);
        });
        w.step("undo and redo", () -> {
            w.undo();
            w.check(Math.abs(opacity(w, 0) - low[0]) < 0.01, "one Undo takes the drag back alone: " + opacity(w, 0));
            w.redo();
            w.check(Math.abs(opacity(w, 0) - set[0]) < 0.01, "Redo brings it back: " + opacity(w, 0));
        });
        w.step("left, opened again, in the film", () -> {
            w.leaveAndReopen();
            w.check(Math.abs(opacity(w, 0) - set[0]) < 0.01 && opacity(w, 1) > 0.99, "opened again: " + opacity(w, 0) + ", the other clip " + opacity(w, 1));
            SoundWalkRig.Film f = w.film("faint");
            double first = light(f, 1.25) / light(was, 1.25), second = light(f, 7.45) / light(was, 7.45);
            w.check(Math.abs(first - set[0]) < 0.06, "the clip is that faint in the film: " + first + " of its light (set " + set[0] + ")");
            w.check(Math.abs(second - 1) < 0.03, "the other clip as it was: " + second);
            w.level(f, "song as it was", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 2, 4.2, 6, 7.5);
        });
        w.end();
    }

    private static double opacity(SoundWalkRig w, int clip) throws Exception {
        return SoundWalkRig.ui(() -> {
            Clip c = w.timeline().getClip(clip);
            return c.hasOpacityKeyframes() ? (double) c.opacityAtClipMs(c.getOpacityKeyframes().get(0).timeMs) : 1.0;
        });
    }

    /** The mean light of the film's picture nearest a moment. */
    private static double light(SoundWalkRig.Film f, double second) {
        long best = -1;
        for (Long t : f.looks.keySet()) if (f.looks.get(t) != null && (best < 0 || Math.abs(t / 1e6 - second) < Math.abs(best / 1e6 - second))) best = t;
        Bitmap b = f.looks.get(best);
        long sum = 0;
        for (int i = 0; i < b.getWidth(); i++) for (int j = 0; j < b.getHeight(); j++) {
            int p = b.getPixel(i, j);
            sum += Color.red(p) + Color.green(p) + Color.blue(p);
        }
        return sum / 3.0 / b.getWidth() / b.getHeight();
    }
}
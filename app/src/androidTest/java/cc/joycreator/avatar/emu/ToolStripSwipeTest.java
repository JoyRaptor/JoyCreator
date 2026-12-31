package cc.joycreator.avatar.emu;

import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STU-w-voldrag: whose a finger on the tool strip is. Up on Volume or Opacity, slow or quick: that tool's, and nothing opens. Up on
 * any other tool: All tools. Sideways, also from Volume: the strip scrolls and no value changes.
 */
@RunWith(AndroidJUnit4.class)
public final class ToolStripSwipeTest {
    @Test public void whoseTheFingerIs() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tool-strip");
        w.open(w.project());
        w.pick(w.sound("song"));
        for (int id : new int[]{R.id.tool_split, R.id.tool_duplicate, R.id.tool_speed}) {
            String name = w.app.getResources().getResourceEntryName(id);
            w.step("up on " + name, () -> {
                up(w, id, 300);
                w.shot(name);
                w.check(open(w), "All tools comes up from " + name);
                shut(w);
            });
        }
        for (int ms : new int[]{400, 60}) for (int id : new int[]{R.id.tool_mute, R.id.tool_opacity}) {
            String name = w.app.getResources().getResourceEntryName(id) + " in " + ms + " ms";
            w.step("up on " + name, () -> {
                double before = w.sound("song").getVolumeLevel();
                up(w, id, ms);
                boolean open = open(w);
                double after = w.sound("song").getVolumeLevel();
                w.check(!open, "nothing opens from " + name);
                if (id == R.id.tool_mute) w.check(after > before + 0.3 || after > 1.99, "it is louder: from " + before + " to " + after);
                else w.check(after == before, "the sound is as it was: " + after);
                if (open) shut(w);
            });
        }
        w.step("sideways from Volume", () -> {
            Rect r = w.place(w.see("Volume", v -> v.getId() == R.id.tool_mute, 5000));
            double before = w.sound("song").getVolumeLevel();
            View strip = w.see("the tool strip", v -> v.getId() == R.id.faditor_tools_scroll, 3000);
            int from = SoundWalkRig.ui(strip::getScrollX);
            float inch = w.app.getResources().getDisplayMetrics().densityDpi;
            boolean left = r.exactCenterX() > inch;
            // As a thumb does it: mostly sideways, a little up as well.
            Emu.drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX() + (left ? -0.8f : 0.8f) * inch, r.exactCenterY() - 0.15f * inch, 300, 0);
            Emu.sleep(1500);
            int to = SoundWalkRig.ui(strip::getScrollX);
            w.shot("sideways");
            w.check(Math.abs(to - from) > inch / 4, "the strip scrolls: from " + from + " to " + to);
            w.check(w.sound("song").getVolumeLevel() == before, "the volume is as it was: " + before + ", " + w.sound("song").getVolumeLevel());
            w.check(!open(w), "nothing opens");
        });
        w.end();
    }

    private static void up(SoundWalkRig w, int id, int ms) throws Exception {
        Rect r = w.place(w.see("the tool", v -> v.getId() == id, 5000));
        float inch = w.app.getResources().getDisplayMetrics().densityDpi;
        Emu.drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() - inch / 2, ms, 0);
        Emu.sleep(1200);
    }

    private static boolean open(SoundWalkRig w) throws Exception { return w.look(v -> SoundWalkRig.says(v, "=All tools"), 1500) != null; }

    private static void shut(SoundWalkRig w) throws Exception {
        Emu.shell("input keyevent 4");
        Emu.sleep(1500);
    }
}
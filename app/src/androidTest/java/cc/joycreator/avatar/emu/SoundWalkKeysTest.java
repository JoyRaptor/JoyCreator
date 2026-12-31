package cc.joycreator.avatar.emu;

import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: volume and pan keys set by hand, by finger to the film. On one sound the level's diamond at 1 s, then with keys on (holding
 * the Volume tool) a drag on it down at 5 s and up at 7 s, and the drawer's Level, which turns all of it down; on the other the pan's diamond at 2 s in the middle and all to the right at 6 s.
 * Undo and redo of all, the project left and opened again.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkKeysTest {
    @Test public void keys() throws Exception {
        SoundWalkRig w = new SoundWalkRig("keys");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.step("a volume key in the drawer", () -> {
            w.goTo(1);
            w.drawer(w.sound("song"));
            w.diamond();
            w.closeDrawer();
            w.check(w.sound("song").getVolumeKeyframes().size() == 1, "one key on song: " + told(w));
        });
        w.step("two pan keys", () -> {
            w.goTo(2);
            w.drawer(w.sound("hum"));
            w.tap(w.app.getString(R.string.aud1_pan_key_hover));
            w.closeDrawer();
            w.goTo(6);
            w.drawer(w.sound("hum"));
            w.set("Pan", "100");
            w.shot("pan-keys");
            w.closeDrawer();
            w.check(w.sound("hum").getPanKeys().size() == 2, "two pan keys on hum: " + told(w));
        });
        w.step("two more volume keys by the Volume tool", () -> {
            w.goTo(5);
            w.pick(w.sound("song"));
            Rect r = w.place(w.see("Volume", v -> v.getId() == R.id.tool_mute, 5000));
            float x = r.exactCenterX(), y = r.exactCenterY(), inch = w.app.getResources().getDisplayMetrics().densityDpi;
            Emu.drag(x, y, x, y, 100, 1000);
            Emu.sleep(1000);
            w.shot("keys-on");
            Emu.drag(x, y, x, y + inch / 2, 400, 300);
            Emu.sleep(1200);
            w.check(w.sound("song").getVolumeKeyframes().size() == 2, "holding the tool, then dragging down on it sets a key: " + told(w));
            w.goTo(7);
            w.pick(w.sound("song"));
            r = w.place(w.see("Volume", v -> v.getId() == R.id.tool_mute, 5000));
            x = r.exactCenterX();
            y = r.exactCenterY();
            Emu.drag(x, y, x, y - inch / 2, 400, 300);
            Emu.sleep(1200);
            w.shot("third-key");
            w.check(w.sound("song").getVolumeKeyframes().size() == 3, "and dragging up on it at another moment a third: " + told(w));
            Emu.drag(x, y, x, y, 100, 1000);
            Emu.sleep(1000);
        });
        w.step("undo and redo", () -> {
            String all = told(w);
            for (int i = 0; i < 5; i++) w.undo();
            w.check(w.sound("song").getVolumeKeyframes().isEmpty() && w.sound("hum").getPanKeys().isEmpty(), "five Undos take the five keys away: " + told(w));
            for (int i = 0; i < 5; i++) w.redo();
            w.check(all.equals(told(w)), "five Redos bring them back: " + told(w));
        });
        w.step("Level turns all of it down", () -> {
            String all = told(w);
            double one = w.sound("song").gainAtClipMs(1000), five = w.sound("song").gainAtClipMs(5000), seven = w.sound("song").gainAtClipMs(7000);
            w.goTo(5);
            w.drawer(w.sound("song"));
            w.set("Level", "50");
            w.shot("level-over-keys");
            w.closeDrawer();
            com.fadcam.ui.faditor.model.AudioClip c = w.sound("song");
            w.check(c.getVolumeKeyframes().size() == 3 && Math.abs(c.gainAtClipMs(1000) - one / 2) < 0.01
                    && Math.abs(c.gainAtClipMs(5000) - five / 2) < 0.01 && Math.abs(c.gainAtClipMs(7000) - seven / 2) < 0.01, "every key is half as loud and none is added: " + told(w));
            w.undo();
            w.check(all.equals(told(w)), "one Undo brings it back: " + told(w));
        });
        w.step("left and opened again, in the film", () -> {
            String all = told(w);
            w.leaveAndReopen();
            w.check(all.equals(told(w)), "the same keys opened again: " + told(w));
            double down = w.sound("song").gainAtClipMs(5000), up = w.sound("song").gainAtClipMs(7000);
            w.check(Math.abs(down - 0.5) < 0.06, "half an inch down is half as much less: " + down);
            w.check(Math.abs(up - 1) < 0.06, "half an inch up is half as much again: " + up);
            SoundWalkRig.Film f = w.film("keys");
            w.level(f, "song goes along its keys", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, 2, 3, 4, 5, 6, 7.5}, new double[]{1, 0.75 + down / 4, (1 + down) / 2, 0.25 + down * 0.75, down, (down + up) / 2, up});
            double[] at = {1, 3, 4, 5, 7}, pan = {0, 0.25, 0.5, 0.75, 1};
            StringBuilder s = new StringBuilder();
            boolean ok = true;
            for (int i = 0; i < at.length; i++) {
                double turn = (pan[i] + 1) * Math.PI / 4, l = f.at(at[i], SoundWalkRig.HUM) / SoundWalkRig.HUM_AT, r = f.at(at[i], SoundWalkRig.HUM, true) / SoundWalkRig.HUM_AT;
                double wantL = Math.cos(turn) * Math.sqrt(2), wantR = Math.sin(turn) * Math.sqrt(2);
                boolean near = Math.abs(l - wantL) < 0.06 && Math.abs(r - wantR) < 0.06;
                ok &= near;
                s.append(String.format(java.util.Locale.US, " %.0f s: %.2f %.2f (set %.2f %.2f)%s", at[i], l, r, wantL, wantR, near ? "" : " <--"));
            }
            w.check(ok, "hum travels from the middle to the right, left and right side:" + s);
            w.samePicture(was, f, "volume and pan keys");
        });
        w.end();
    }

    private static String told(SoundWalkRig w) throws Exception { return w.told() + "hum pan keys " + w.sound("hum").getPanKeys(); }
}

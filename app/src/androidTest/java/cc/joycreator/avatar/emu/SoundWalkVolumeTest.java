package cc.joycreator.avatar.emu;

import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: "volume" of a sound in Studio, walked by finger to the exported film. One sound to half on the Volume tool's bar, the
 * other to one and a half by dragging on the tool; undo and redo; the first one cut; the project left and opened again. The film's
 * two pitches have to stand at those levels all the way, and its picture as it was.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkVolumeTest {
    @Test public void volume() throws Exception {
        SoundWalkRig w = new SoundWalkRig("volume");
        w.open(w.project());
        w.shot("opened");
        SoundWalkRig.Film was = w.base();
        w.step("half on the tool's bar, one and a half by dragging", () -> {
            w.pick(w.sound("song"));
            w.volumeBar(0.5);
            w.shot("half");
            w.tap(R.id.volume_drawer_close);
            w.pick(w.sound("hum"));
            Rect r = w.place(w.see("Volume", v -> v.getId() == R.id.tool_mute, 5000));
            float inch = w.app.getResources().getDisplayMetrics().densityDpi;
            Emu.drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() - inch / 2, 400, 300);
            Emu.sleep(1200);
            w.shot("one-and-a-half");
            boolean sheet = w.look(v -> SoundWalkRig.says(v, "=All tools"), 1500) != null;
            w.check(!sheet, "the drag changes the volume and opens nothing: " + (sheet ? "All tools came up over the editor" : "nothing came up") + ", hum at " + w.sound("hum").getVolumeLevel());
            if (sheet) {
                Emu.shell("input keyevent 4");
                Emu.sleep(1500);
            }
            w.say("INFO  " + w.told());
        });
        w.step("undo and redo", () -> {
            w.undo();
            w.check(Math.abs(w.sound("hum").getVolumeLevel() - 1) < 0.01 && w.sound("song").getVolumeLevel() < 0.6, "one Undo takes the drag back alone: " + w.told());
            w.undo();
            w.check(Math.abs(w.sound("song").getVolumeLevel() - 1) < 0.01, "the next Undo takes the bar's change back: " + w.told());
            w.redo();
            w.redo();
            w.say("INFO  redone: " + w.told());
        });
        double song = w.sound("song").getVolumeLevel(), hum = w.sound("hum").getVolumeLevel();
        w.check(Math.abs(song - 0.5) < 0.05 && Math.abs(hum - 1.5) < 0.05, "the finger set about 0.5 and 1.5: " + w.told());
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("levels");
            w.level(f, "song at the level set", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, song, 0.5, 2, 3.9, 4.1, 6, 7.5);
            w.level(f, "hum at the level set", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, hum, 0.5, 2, 3.9, 4.1, 6, 7.5);
            w.samePicture(was, f, "two levels changed");
        });
        w.step("a cut, then left and opened again", () -> {
            w.cutOff("song", 5);
            w.leaveAndReopen();
            w.say("INFO  reopened: " + w.told());
            SoundWalkRig.Film f = w.film("cut");
            w.level(f, "song at the level set, gone after the cut at 5 s", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, 2, 4.8, 5.2, 7}, new double[]{song, song, song, 0, 0});
            w.level(f, "hum at the level set", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, hum, 0.5, 2, 4.8, 5.2, 7);
            w.samePicture(was, f, "a sound cut");
        });
        w.end();
    }
}

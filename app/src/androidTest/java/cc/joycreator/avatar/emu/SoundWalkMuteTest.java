package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: "mute" of a sound, by finger to the film. One sound muted in its drawer, the other ended earlier; undo and redo; left and
 * opened again. In the film the muted pitch is gone and the other is as it was. Unmuted with the Volume tool's speaker it is back.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkMuteTest {
    @Test public void mute() throws Exception {
        SoundWalkRig w = new SoundWalkRig("mute");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.step("mute in the drawer", () -> {
            w.drawer(w.sound("song"));
            w.shot("drawer");
            w.tap("=Mute");
            w.shot("muted");
            w.check(w.sound("song").isMuted() && !w.sound("hum").isMuted(), "Mute mutes this sound alone: " + w.told());
            w.closeDrawer();
        });
        w.step("undo and redo", () -> {
            w.undo();
            w.check(!w.sound("song").isMuted(), "Undo unmutes: " + w.told());
            w.redo();
            w.check(w.sound("song").isMuted(), "Redo mutes: " + w.told());
        });
        w.step("the other one ends earlier; left and opened again", () -> {
            w.goTo(5);
            w.drawer(w.sound("hum"));
            w.tap("=End here");
            w.closeDrawer();
            w.leaveAndReopen();
            SoundWalkRig.Film f = w.film("muted");
            w.level(f, "the muted song is not heard", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 0, 0.5, 2, 4.1, 6, 7.5);
            w.level(f, "hum as it was, to its end at 5 s", SoundWalkRig.HUM, SoundWalkRig.HUM_AT,
                    new double[]{0.5, 2, 4.8, 5.2, 7}, new double[]{1, 1, 1, 0, 0});
            w.samePicture(was, f, "a sound muted");
        });
        w.step("unmuted with the Volume tool's speaker", () -> {
            w.pick(w.sound("song"));
            w.tap(R.id.tool_mute);
            w.shot("volume-tool");
            w.tap(R.id.volume_drawer_icon);
            w.tap(R.id.volume_drawer_close);
            w.check(!w.sound("song").isMuted(), "the speaker unmutes: " + w.told());
            SoundWalkRig.Film f = w.film("unmuted");
            w.level(f, "song is back at its level", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 2, 4.1, 6, 7.5);
            w.samePicture(was, f, "a sound unmuted");
        });
        w.end();
    }
}

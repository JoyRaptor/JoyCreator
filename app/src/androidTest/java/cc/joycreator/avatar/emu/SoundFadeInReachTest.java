package cc.joycreator.avatar.emu;

import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STU-w-fade (a hand walk, 12-30): a sound's fade was only found by holding it, then More, then "Fade selected", or by two taps
 * on it; nothing in its own tools said fade. It is in the Volume panel, under the level: in and out for the sound that is
 * picked, each one Undo, and the film fades. And a film clip without a sound says so there, and on the tool.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundFadeInReachTest {
    private static final double[] AT = {0.5, 1, 1.5, 3, 4, 5, 6.5, 7, 7.5}, FADED = {0.25, 0.5, 0.75, 1, 1, 1, 0.75, 0.5, 0.25};

    @Test public void fadeIsInTheVolumePanel() throws Exception {
        SoundWalkRig w = new SoundWalkRig("fade-in-reach");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.step("a film clip without a sound", () -> {
            w.pickClip(0);
            View tile = w.look(v -> v.getId() == R.id.tool_mute, 5000);
            w.check(tile != null && w.look(v -> SoundWalkRig.says(v, "=No sound"), 5000) != null, "its Volume tool says there is no sound");
            w.tap(R.id.tool_mute);
            w.shot("silent-clip");
            w.check(w.look(v -> SoundWalkRig.says(v, "No sound in this clip"), 3000) != null, "the Volume panel says there is no sound in the clip");
            w.check(fade(w, "Fade in") == null, "no fade is offered where there is nothing to fade");
            w.tap(R.id.volume_drawer_close);
        });
        w.step("fade in and out in the Volume panel", () -> {
            w.goTo(4);
            w.pick(w.sound("song"));
            w.tap(R.id.tool_mute);
            Emu.sleep(700);
            w.shot("panel");
            w.check(fade(w, "Fade in") != null && fade(w, "Fade out") != null, "the panel has the fades of the sound");
            w.set("Fade in", "2");
            w.set("Fade out", "2");
            w.shot("faded");
            AudioClip song = w.sound("song");
            w.check(song.getFadeInMs() == 2000 && song.getFadeOutMs() == 2000, "both are set: " + w.told());
            w.pick(w.sound("hum"));
            w.shot("the-other-sound");
            View in = fade(w, "Fade in");
            w.check(in != null && SoundWalkRig.ui(() -> ((TextView) in).getText().toString()).startsWith("0"), "with the other sound picked it shows that one's: "
                    + (in == null ? "nothing" : SoundWalkRig.ui(() -> ((TextView) in).getText())));
            w.tap(R.id.volume_drawer_close);
            w.undo();
            w.check(w.sound("song").getFadeInMs() == 2000 && w.sound("song").getFadeOutMs() == 0, "one Undo takes back the fade out alone: " + w.told());
            w.redo();
            w.check(w.sound("song").getFadeOutMs() == 2000, "Redo fades it out again: " + w.told());
        });
        w.step("left, opened again, in the film", () -> {
            w.leaveAndReopen();
            SoundWalkRig.Film f = w.film("faded");
            w.level(f, "song fades", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, AT, FADED);
            w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, AT);
            w.samePicture(was, f, "a sound faded");
        });
        w.end();
    }

    private static View fade(SoundWalkRig w, String which) throws Exception {
        return w.look(v -> SoundWalkRig.says(v, which) && SoundWalkRig.says(v, "Tap to type"), 1500);
    }
}
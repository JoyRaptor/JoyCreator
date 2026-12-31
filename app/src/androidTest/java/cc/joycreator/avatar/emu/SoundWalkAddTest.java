package cc.joycreator.avatar.emu;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: "add a sound", by finger to the film: the Add button, "Music or sound", "Browse device", a file, with the playhead at 4 s. Undo and redo;
 * the new sound to half and cut at 6 s; left and opened again. The film has the new pitch from 4 to 6 s at half, and the two
 * sounds and the picture that were there as they were.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkAddTest {
    @Test public void add() throws Exception {
        SoundWalkRig w = new SoundWalkRig("add");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        SoundWalkRig.Picker files = new SoundWalkRig.Picker(w.tone("bell", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 3));
        Emu.ins().addMonitor(files);
        try {
            w.step("Add, Music or sound", () -> {
                w.goTo(4);
                w.tap(R.id.tool_add_asset);
                w.shot("add-sheet");
                View tile = w.see("Music or sound", 5000);
                w.tap(tile);
                w.tap("=Browse device");
                w.check(SoundWalkRig.until(10_000, () -> w.timeline().getAudioClips().size() == 3), "a third sound is there: " + w.told());
                w.check(files.asked == 1, "the file picker was asked once: " + files.asked);
                Emu.sleep(2500);
                w.shot("added");
            });
        } finally {
            Emu.ins().removeMonitor(files);
        }
        w.step("undo and redo", () -> {
            w.undo();
            w.check(w.timeline().getAudioClips().size() == 2, "one Undo takes it out: " + w.told());
            w.redo();
            w.check(w.timeline().getAudioClips().size() == 3, "Redo puts it back: " + w.told());
        });
        String bell = "";
        for (com.fadcam.ui.faditor.model.AudioClip c : w.timeline().getAudioClips()) if (!"song".equals(c.getLabel()) && !"hum".equals(c.getLabel())) bell = c.getLabel();
        final String name = bell;
        w.say("INFO  it is called " + name);
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("added");
            w.level(f, "the new sound from 4 to 7 s", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, new double[]{2, 3.8, 4.2, 5.5, 6.8, 7.2}, new double[]{0, 0, 1, 1, 1, 0});
            both(w, f);
            w.samePicture(was, f, "a sound added");
        });
        w.step("half, cut, left and opened again", () -> {
            w.pick(w.sound(name));
            w.volumeBar(0.5);
            w.tap(R.id.volume_drawer_close);
            double set = w.sound(name).getVolumeLevel();
            w.cutOff(name, 6);
            w.leaveAndReopen();
            w.say("INFO  reopened: " + w.told());
            SoundWalkRig.Film f = w.film("stacked");
            w.level(f, "the new sound from 4 to 6 s at the level set", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT,
                    new double[]{2, 3.8, 4.2, 5.8, 6.2, 7.2}, new double[]{0, 0, set, set, 0, 0});
            both(w, f);
            w.samePicture(was, f, "the added sound turned down and cut");
        });
        w.end();
    }

    private static void both(SoundWalkRig w, SoundWalkRig.Film f) {
        w.level(f, "song as it was", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 2, 3.8, 4.2, 5.8, 7.5);
        w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 3.8, 4.2, 5.8, 7.5);
    }
}

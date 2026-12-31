package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: a film's own sound, by finger to the exported film. The first clip's sound to half; the second clip's taken out with
 * "Extract audio", which must be heard once, in step and as loud as before; then that sound to half as well and the first clip
 * muted, undone and redone, the project left and opened again. "hum" on its lane and the picture stay as they were.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkOwnSoundTest {
    @Test public void ownSound() throws Exception {
        SoundWalkRig w = new SoundWalkRig("own-sound");
        w.open(w.projectWithOwnSound());
        SoundWalkRig.Film was = w.film("untouched");
        w.level(was, "the film's own sound in the untouched film", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 1, 0.5, 2, 3.8, 4.2, 6, 7.5);
        w.level(was, "hum in the untouched film", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 3.8, 4.2, 6, 7.5);
        double[] set = {1};
        w.step("the first clip to half", () -> {
            w.pickClip(0);
            w.volumeBar(0.5);
            w.shot("half");
            w.tap(R.id.volume_drawer_close);
            set[0] = level(w, 0);
            w.check(Math.abs(set[0] - 0.5) < 0.05 && level(w, 1) == 1, "one clip alone: " + set[0] + ", " + level(w, 1));
        });
        w.step("Extract audio from the second clip", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_audio);
            w.check(SoundWalkRig.until(60_000, () -> w.timeline().getAudioClips().size() == 2), "a sound of its own is there: " + w.told());
            Emu.sleep(2000);
            w.shot("extracted");
            w.undo();
            w.check(w.timeline().getAudioClips().size() == 1 && level(w, 1) == 1 && !SoundWalkRig.ui(() -> w.timeline().getClip(1).isAudioMuted()),
                    "one Undo takes the sound out and gives the clip its own back: " + w.told());
            w.redo();
            w.check(w.timeline().getAudioClips().size() == 2, "Redo: " + w.told());
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("half-and-extracted");
            w.level(f, "first clip at the level set, the second's extracted sound as loud as it was", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT,
                    new double[]{0.5, 2, 3.8, 4.2, 6, 7.5}, new double[]{set[0], set[0], set[0], 1, 1, 1});
            w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 3.8, 4.2, 6, 7.5);
            w.samePicture(was, f, "a clip turned down and one's sound extracted");
        });
        w.step("the extracted sound to half and cut at 6 s, the first clip muted; left and opened again", () -> {
            AudioClip out = extracted(w);
            w.pick(out);
            w.volumeBar(0.5);
            w.tap(R.id.volume_drawer_close);
            double half = extracted(w).getVolumeLevel();
            w.cutOff(out.getLabel(), 6);
            w.pickClip(0);
            w.tap(R.id.tool_mute);
            w.tap(R.id.volume_drawer_icon);
            w.shot("muted");
            w.tap(R.id.volume_drawer_close);
            w.leaveAndReopen();
            w.say("INFO  reopened: " + w.told());
            SoundWalkRig.Film f = w.film("stacked");
            w.level(f, "first clip silent, the extracted sound at the level set to 6 s", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT,
                    new double[]{0.5, 2, 3.8, 4.2, 5.8, 6.2, 7.5}, new double[]{0, 0, 0, half, half, 0, 0});
            w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 3.8, 4.2, 6, 7.5);
            w.samePicture(was, f, "a clip muted and an extracted sound cut");
        });
        w.end();
    }

    private static double level(SoundWalkRig w, int clip) throws Exception {
        return SoundWalkRig.ui(() -> (double) w.timeline().getClip(clip).getVolumeLevel());
    }

    private static AudioClip extracted(SoundWalkRig w) throws Exception {
        for (AudioClip c : w.timeline().getAudioClips()) if (!"hum".equals(c.getLabel())) return c;
        Assert.fail("no extracted sound");
        return null;
    }
}

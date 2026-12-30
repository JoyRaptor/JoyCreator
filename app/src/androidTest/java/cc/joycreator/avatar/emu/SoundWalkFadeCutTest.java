package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: "fade" of a sound in Studio, stacked with an earlier end: two sounds faded in and out over 2 s, one of them ended at 6 s,
 * the project left and opened again. That one has to fade out before its new end, the other one as before.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkFadeCutTest {
    private static final double[] AT = {0.5, 1, 1.5, 3, 4, 5, 6.5, 7, 7.5}, FADED = {0.25, 0.5, 0.75, 1, 1, 1, 0.75, 0.5, 0.25};

    @Test public void fadeThenCut() throws Exception {
        SoundWalkRig w = new SoundWalkRig("fade-cut");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.goTo(4);
        for (String one : new String[]{"song", "hum"}) w.step("two seconds in and out on " + one, () -> {
            w.drawer(w.sound(one));
            w.set("Fade in", "2");
            w.set("Fade out", "2");
            w.closeDrawer();
        });
        w.say("INFO  " + w.told());
        w.step("then an earlier end; left and opened again", () -> {
            w.goTo(6);
            w.drawer(w.sound("song"));
            w.tap("=End here");
            w.shot("earlier-end");
            w.closeDrawer();
            w.leaveAndReopen();
            w.say("INFO  reopened: " + w.told());
            SoundWalkRig.Film f = w.film("earlier-end");
            w.level(f, "hum keeps its fades", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, AT, FADED);
            w.level(f, "song keeps its fade in", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, new double[]{0.5, 1, 1.5, 3, 6.3}, new double[]{0.25, 0.5, 0.75, 1, 0});
            w.level(f, "song still fades out over the 2 s before its new end at 6 s", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{4.5, 5, 5.5}, new double[]{0.75, 0.5, 0.25});
            w.samePicture(was, f, "a faded sound ended earlier");
        });
        w.end();
    }
}

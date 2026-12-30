package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: a sound's fade in and fade out, by finger to the film, and stacked: a level set after the fades (one sound by its drawer's
 * Level, the other by the Volume tool), undo and redo, an earlier end, the project left and opened again.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkFadeTest {
    private static final double[] AT = {0.5, 1, 1.5, 3, 4, 5, 6.5, 7, 7.5}, FADED = {0.25, 0.5, 0.75, 1, 1, 1, 0.75, 0.5, 0.25};

    @Test public void fade() throws Exception {
        SoundWalkRig w = new SoundWalkRig("fade");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.goTo(4);
        for (String one : new String[]{"song", "hum"}) w.step("two seconds in and out on " + one, () -> {
            AudioClip c = w.sound(one);
            w.drawer(c);
            w.set("Fade in", "2");
            w.set("Fade out", "2");
            w.shot("fades-" + one);
            w.closeDrawer();
        });
        w.say("INFO  " + w.told());
        w.step("undo and redo", () -> {
            w.undo();
            w.say("INFO  undone: " + w.told());
            w.redo();
            w.say("INFO  redone: " + w.told());
        });
        w.step("the fades in the film", () -> {
            SoundWalkRig.Film f = w.film("fades");
            w.level(f, "song fades", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, AT, FADED);
            w.level(f, "hum fades", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, AT, FADED);
            w.samePicture(was, f, "two sounds faded");
        });
        double[] half = new double[AT.length];
        for (int i = 0; i < AT.length; i++) half[i] = FADED[i] / 2;
        w.step("then half as loud", () -> {
            w.goTo(4);
            w.drawer(w.sound("song"));
            w.set("Level", "50");
            w.shot("level-after-fades");
            w.closeDrawer();
            w.pick(w.sound("hum"));
            w.volumeBar(0.5);
            w.tap(com.fadcam.R.id.volume_drawer_close);
            w.say("INFO  half: " + w.told());
            SoundWalkRig.Film f = w.film("half");
            w.level(f, "song, faded, then its drawer's Level at 50 %: half as loud all the way", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, AT, half);
            w.level(f, "hum, faded, then the Volume tool at 50 %: half as loud all the way", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, AT, half);
            w.samePicture(was, f, "two sounds faded and turned down");
        });
        w.step("undone, then an earlier end; left and opened again", () -> {
            w.undo();
            w.undo();
            w.say("INFO  undone: " + w.told());
            w.goTo(6);
            w.drawer(w.sound("song"));
            w.tap("=End here");
            w.shot("earlier-end");
            w.closeDrawer();
            w.leaveAndReopen();
            w.say("INFO  reopened: " + w.told());
            SoundWalkRig.Film f = w.film("earlier-end");
            w.level(f, "hum has its fades again", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, AT, FADED);
            w.level(f, "song keeps its fade in", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, new double[]{0.5, 1, 1.5, 3, 6.3}, new double[]{0.25, 0.5, 0.75, 1, 0});
            w.level(f, "song still fades out over the 2 s before its new end at 6 s", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{4.5, 5, 5.5}, new double[]{0.75, 0.5, 0.25});
            w.samePicture(was, f, "a faded sound ended earlier");
        });
        w.end();
    }
}

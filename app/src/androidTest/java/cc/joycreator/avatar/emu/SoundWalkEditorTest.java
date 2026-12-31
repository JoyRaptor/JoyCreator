package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: the sound editor, by finger to the film. Quiet on a stretch picked in the close-up and the other sound panned to the
 * right in its drawer; then the first sound at twice its speed; then a stretch cut out in the close-up, undone, redone, the
 * project left and opened again.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkEditorTest {
    @Test public void editor() throws Exception {
        SoundWalkRig w = new SoundWalkRig("editor");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        double[][] quiet = {{3, 5}};
        w.step("Quiet on a stretch, in the close-up", () -> {
            w.goTo(4);
            w.pick(w.sound("song"));
            w.tap(R.id.tool_close_up);
            w.shot("close-up");
            w.sweep(3, 5);
            double[] got = w.swept();
            w.check(got != null && Math.abs(got[0] - 3) < 0.15 && Math.abs(got[1] - 5) < 0.15, "hold and sweep picks 3 to 5 s: " + java.util.Arrays.toString(got));
            Assert.assertNotNull(got);
            quiet[0] = got;
            w.tap("=Quiet");
            w.shot("quiet");
            w.undo();
            w.check(cards(w) == 0, "one Undo takes the Quiet off: " + cards(w));
            w.redo();
            w.check(cards(w) == 1, "Redo puts it back: " + cards(w));
            w.tap("Close the close-up");
        });
        w.step("the other sound to the right", () -> {
            w.drawer(w.sound("hum"));
            w.set("Pan", "100");
            w.shot("pan");
            w.closeDrawer();
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("quiet-and-pan");
            double a = quiet[0][0], b = quiet[0][1];
            w.level(f, "song silent in the picked stretch only", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, 2, a - 0.2, a + 0.2, (a + b) / 2, b - 0.2, b + 0.2, 7}, new double[]{1, 1, 1, 0, 0, 0, 1, 1});
            w.level(f, "hum gone on the left", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 0, 0.5, 2, 4, 6, 7.5);
            double right = f.at(4, SoundWalkRig.HUM, true) / SoundWalkRig.HUM_AT;
            w.check(right > 0.9, "hum on the right at full level: " + right);
            w.samePicture(was, f, "a stretch silenced and a sound panned");
        });
        w.step("song at twice its speed", () -> {
            w.pick(w.sound("song"));
            w.tap(R.id.tool_speed);
            w.shot("speed");
            w.tap("=2x");
            Emu.shell("input keyevent 4");
            Emu.sleep(1500);
            w.say("INFO  " + w.told());
            w.undo();
            w.check(Math.abs(w.sound("song").getEndOnTimelineMs() - 8000) < 20, "one Undo gives its length back: " + w.told());
            w.redo();
            w.check(Math.abs(w.sound("song").getEndOnTimelineMs() - 4000) < 20, "at 2x it is half as long: " + w.told());
            SoundWalkRig.Film f = w.film("twice");
            double a = quiet[0][0] / 2, b = quiet[0][1] / 2;
            w.level(f, "song at the same pitch, its silence at half the time, over at 4 s", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, a - 0.25, a + 0.25, b - 0.25, b + 0.25, 3.7, 4.3, 6}, new double[]{1, 1, 0, 0, 1, 1, 0, 0});
            w.samePicture(was, f, "a sound sped up");
        });
        w.step("a stretch cut out in the close-up", () -> {
            w.undo();
            w.goTo(1.5);
            w.pick(w.sound("song"));
            w.tap(R.id.tool_close_up);
            w.sweep(1, 2);
            double[] got = w.swept();
            Assert.assertNotNull("the sweep picked", got);
            w.tap("=Cut");
            Emu.sleep(3000);
            w.shot("cut");
            String cut = w.told();
            w.say("INFO  picked " + java.util.Arrays.toString(got) + "; after the cut: " + cut);
            w.undo();
            w.check(w.sounds("song").size() == 1, "one Undo puts it back: " + w.told());
            w.redo();
            w.check(cut.equals(w.told()), "Redo cuts again: " + w.told());
            w.leaveAndReopen();
            w.check(cut.equals(w.told()), "it is the same opened again: " + w.told());
            SoundWalkRig.Film f = w.film("cut");
            double less = got[1] - got[0], a = quiet[0][0] - less, b = quiet[0][1] - less;
            w.level(f, "song closed up by " + less + " s, its silence with it", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, got[0] + 0.3, a - 0.2, a + 0.2, b - 0.2, b + 0.2, 7.8 - less, 8.2 - less}, new double[]{1, 1, 1, 0, 0, 1, 1, 0});
            double right = f.at(6, SoundWalkRig.HUM, true) / SoundWalkRig.HUM_AT;
            w.check(right > 0.9 && f.at(6, SoundWalkRig.HUM) / SoundWalkRig.HUM_AT < SoundWalkRig.GONE, "hum still on the right at 6 s: " + right);
            w.samePicture(was, f, "a stretch of a sound cut out");
        });
        w.end();
    }

    private static int cards(SoundWalkRig w) throws Exception {
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = w.sound("song").getAudioFx();
        return s == null ? 0 : s.size();
    }
}

package cc.joycreator.avatar.emu;

import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * STATE: effect cards on a sound, by finger to the film. Echo, then a tone of its own at another pitch: the echo repeats the sound
 * and not the tone. The tone dragged above the echo, undone, redone, the project left and opened again: now the echo repeats both.
 * The other sound and the picture stay as they were.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkCardsTest {
    @Test public void cards() throws Exception {
        SoundWalkRig w = new SoundWalkRig("cards");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        double[] hz = {0}, set = {0}, alone = {0};
        w.step("Echo, then a tone", () -> {
            w.goTo(4);
            w.effects(w.sound("hum"));
            w.shot("effects-empty");
            w.addEffect("Echo");
            w.addEffect("Tone or noise");
            w.slide("Pitch", 0.8);
            w.slide("Volume", 0.1);   // low enough that all three together stay under what a film can hold
            w.shot("two-cards");
            w.say("INFO  " + w.cardsTold("hum"));
            List<AudioFxCard> c = w.cards("hum");
            Assert.assertEquals("two cards", 2, c.size());
            hz[0] = c.get(1).get("hz");
            set[0] = c.get(1).get("level");
            w.check("echo".equals(c.get(0).id) && "tone".equals(c.get(1).id) && Math.abs(hz[0] / 5024 - 1) < 0.15, "Echo above, a tone of about 5000 Hz below: " + hz[0]);
            for (int i = 0; i < 4; i++) w.undo();
            w.check(w.cards("hum").isEmpty(), "four Undos take the volume, the pitch, the tone and the echo away: " + w.cardsTold("hum"));
            for (int i = 0; i < 4; i++) w.redo();
            w.check(w.cards("hum").size() == 2 && Math.abs(w.cards("hum").get(1).get("hz") - hz[0]) < 1, "four Redos bring them back: " + w.cardsTold("hum"));
            w.leaveEffects();
        });
        double heard = SoundWalkRig.echoed(SoundWalkRig.HUM);
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("echo-then-tone");
            w.level(f, "hum with its repeats building up", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, new double[]{0.15, 0.45, 3, 5, 7.5}, new double[]{1, 1.35, heard, heard, heard});
            w.level(f, "the tone all through, not repeated", hz[0], set[0], 1, 0.5, 3, 5, 7.5);
            alone[0] = f.at(4, hz[0]);
            w.level(f, "song as before", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 3, 5, 7.5);
            w.samePicture(was, f, "two cards on a sound");
        });
        w.step("the tone dragged above the echo; left and opened again", () -> {
            w.effects(w.sound("hum"));
            w.tap("Fold Echo");
            w.tap("Fold Tone or noise");
            Rect low = w.place(w.see("Drag Tone or noise", 5000)), high = w.place(w.see("Drag Echo", 5000));
            low = w.place(w.see("Drag Tone or noise", 5000));
            high = w.place(w.see("Drag Echo", 5000));
            w.say("INFO  handles at " + high + " and " + low);
            Emu.drag(low.exactCenterX(), low.exactCenterY(), low.exactCenterX(), high.exactCenterY() - high.height() / 3f, 600, 300);
            Emu.sleep(1200);
            w.shot("other-order");
            w.check("tone".equals(w.cards("hum").get(0).id), "the tone is the first card now: " + w.cardsTold("hum"));
            w.undo();
            w.check("echo".equals(w.cards("hum").get(0).id), "one Undo gives the old order: " + w.cardsTold("hum"));
            w.redo();
            w.check("tone".equals(w.cards("hum").get(0).id), "Redo the new one: " + w.cardsTold("hum"));
            String kept = w.cardsTold("hum");
            w.leaveEffects();
            w.leaveAndReopen();
            w.check(kept.equals(w.cardsTold("hum")), "the same cards opened again: " + w.cardsTold("hum"));
            SoundWalkRig.Film f = w.film("tone-then-echo");
            w.level(f, "hum with its repeats", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, heard, 3, 5, 7.5);
            w.level(f, "the tone repeated too, against the film before", hz[0], alone[0], SoundWalkRig.echoed(hz[0]), 3, 5, 7.5);
            w.level(f, "song as before", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 3, 5, 7.5);
            w.samePicture(was, f, "two cards in the other order");
        });
        w.end();
    }
}

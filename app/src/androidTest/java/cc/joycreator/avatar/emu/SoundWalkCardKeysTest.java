package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: keys on an effect card, a card switched off and one taken away, by finger to the film. On one sound a tone that fades from
 * 2 to 6 s by two keys, an echo switched off and a reverb removed; on the other a very high tone behind which the EQ's
 * "Phone call" is set, which has to take that tone out and leave the sound. The project left and opened again before the film.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkCardKeysTest {
    @Test public void cardKeys() throws Exception {
        SoundWalkRig w = new SoundWalkRig("card-keys");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        double[] hz = {0, 0};
        w.step("a tone with two keys", () -> {
            w.goTo(2);
            w.effects(w.sound("hum"));
            w.addEffect("Tone or noise");
            w.slide("Pitch", 0.8);
            hz[0] = w.cards("hum").get(0).get("hz");
            w.diamond();
            w.check(w.cards("hum").get(0).keyTimes().size() == 1, "the diamond sets a key: " + w.cardsTold("hum"));
            w.leaveEffects();
            w.goTo(6);
            w.effects(w.sound("hum"));
            w.slide("Volume", 0);
            w.shot("two-keys");
            String two = w.cardsTold("hum");
            w.check(w.cards("hum").get(0).keyTimes().size() == 2, "a change at 6 s sets the next one: " + two);
            w.undo();
            w.check(w.cards("hum").get(0).keyTimes().size() == 1, "one Undo takes it away: " + w.cardsTold("hum"));
            w.redo();
            w.check(two.equals(w.cardsTold("hum")), "Redo sets it again: " + w.cardsTold("hum"));
        });
        w.step("an echo switched off, a reverb removed", () -> {
            w.addEffect("Echo");
            w.addEffect("Reverb");
            w.tap("Echo on or off");
            w.tap("Remove Reverb");
            w.shot("off-and-removed");
            w.check(w.cards("hum").size() == 2 && !w.cards("hum").get(1).enabled, "the tone and a silent echo are left: " + w.cardsTold("hum"));
            w.undo();
            w.undo();
            w.check(w.cards("hum").size() == 3 && w.cards("hum").get(1).enabled, "two Undos bring both back: " + w.cardsTold("hum"));
            w.redo();
            w.redo();
            w.check(w.cards("hum").size() == 2 && !w.cards("hum").get(1).enabled, "two Redos do both again: " + w.cardsTold("hum"));
            w.leaveEffects();
        });
        w.step("a very high tone and the EQ's Phone call on the other sound", () -> {
            w.effects(w.sound("song"));
            w.addEffect("Tone or noise");
            w.slide("Pitch", 0.9);
            hz[1] = w.cards("song").get(0).get("hz");
            w.addEffect("EQ");
            w.shot("eq");
            w.tap("Phone call");
            w.shot("phone-call");
            w.say("INFO  " + w.cardsTold("song"));
            w.leaveEffects();
        });
        w.step("left and opened again, in the film", () -> {
            String hum = w.cardsTold("hum"), song = w.cardsTold("song");
            w.leaveAndReopen();
            w.check(hum.equals(w.cardsTold("hum")) && song.equals(w.cardsTold("song")), "the same cards opened again: " + w.cardsTold("hum") + " " + w.cardsTold("song"));
            SoundWalkRig.Film f = w.film("keys");
            w.level(f, "the tone goes from full at 2 s to nothing at 6 s", hz[0], 0.3, new double[]{0.5, 1.7, 3, 4, 5, 6.3, 7.5}, new double[]{1, 1, 0.75, 0.5, 0.25, 0, 0});
            w.level(f, "hum as before: no echo, no reverb", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 3, 5, 7.5);
            double kept = f.at(4, SoundWalkRig.SONG) / SoundWalkRig.SONG_AT, high = f.at(4, hz[1]) / 0.3;
            w.check(high < 0.2 && kept > 0.4 && kept < 1.3, "Phone call takes the " + Math.round(hz[1]) + " Hz tone out and leaves song: " + high + " and " + kept);
            w.samePicture(was, f, "cards with keys");
        });
        w.end();
    }
}

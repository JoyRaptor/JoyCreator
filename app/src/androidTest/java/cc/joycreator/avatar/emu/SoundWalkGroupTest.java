package cc.joycreator.avatar.emu;

import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: sound groups, by finger to the film. One sound at half its own level and the other as it is, both sent to one group; the
 * group at half and with an echo; undo and redo; renamed; the project left and opened again. Then one sound taken out and the group muted.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkGroupTest {
    @Test public void groups() throws Exception {
        SoundWalkRig w = new SoundWalkRig("group");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.step("two sounds in a group", () -> {
            w.goTo(4);
            w.drawer(w.sound("song"));
            w.set("Level", "50");
            w.tap("Make a new group and send this sound to it");
            w.shot("new-group");
            w.closeDrawer();
            w.drawer(w.sound("hum"));
            w.tap("Send to Group 1");
            w.closeDrawer();
            w.check(groups(w).members(groups(w).groups().get(0).id).size() == 2, "both lanes are in it: " + groups(w).toJson());
        });
        w.step("the group at half, with an echo", () -> {
            w.drawer(w.sound("song"));
            w.slide("Group", 0.25);
            for (String fx : new String[]{"Echo", "Reverb", "EQ", "Tone or noise"}) reach(w, "Add " + fx + " to the whole group");
            w.shot("group-section");
            w.tap("Add Echo to the whole group");
            w.shot("group-echo");
            AudioGroup g = groups(w).groups().get(0);
            w.check(Math.abs(g.getVolume() - 0.5) < 0.04 && g.getAudioFx().size() == 1, "the group is at half and has an echo: " + groups(w).toJson());
            String now = groups(w).toJson().toString();
            w.undo();
            w.undo();
            g = groups(w).groups().get(0);
            w.check(g.getVolume() == 1 && g.getAudioFx().size() == 0, "two Undos take both back: " + groups(w).toJson());
            w.redo();
            w.redo();
            w.check(now.equals(groups(w).toJson().toString()), "two Redos bring both back: " + groups(w).toJson());
        });
        w.step("renamed", () -> {
            w.tap("=Rename group");
            View f = w.see("a text field", v -> v instanceof android.widget.EditText, 8000);
            SoundWalkRig.ui(() -> { ((android.widget.EditText) f).setText("Music"); return null; });
            Emu.sleep(2500);
            w.tap("=Rename");
            Emu.sleep(1000);
            w.check("Music".equals(groups(w).groups().get(0).getName()), "it is called Music: " + groups(w).toJson());
            w.closeDrawer();
        });
        double level = groups(w).isEmpty() ? 0.5 : groups(w).groups().get(0).getVolume();
        w.step("left and opened again, in the film", () -> {
            String now = groups(w).toJson().toString();
            w.leaveAndReopen();
            w.check(now.equals(groups(w).toJson().toString()), "the same group opened again: " + groups(w).toJson());
            SoundWalkRig.Film f = w.film("group");
            double song = 0.5 * level * SoundWalkRig.echoed(SoundWalkRig.SONG), hum = level * SoundWalkRig.echoed(SoundWalkRig.HUM);
            w.level(f, "song at its own half and the group's, with the group's echo", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, new double[]{0.15, 3, 5, 7.5}, new double[]{0.5 * level, song, song, song});
            w.level(f, "hum at the group's level with its echo", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, new double[]{0.15, 3, 5, 7.5}, new double[]{level, hum, hum, hum});
            w.samePicture(was, f, "two sounds in a group");
        });
        w.step("one taken out, the group muted", () -> {
            w.goTo(4);
            w.drawer(w.sound("hum"));
            w.tap("Take this lane out of its group");
            w.closeDrawer();
            w.drawer(w.sound("song"));
            w.tap("Silence everything in Music");
            w.shot("muted");
            w.closeDrawer();
            w.say("INFO  " + groups(w).toJson());
            SoundWalkRig.Film f = w.film("muted");
            w.level(f, "song silent with its group", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 0, 0.5, 3, 5, 7.5);
            w.level(f, "hum by itself again", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 3, 5, 7.5);
            w.samePicture(was, f, "a muted group");
        });
        w.step("the group removed", () -> {
            w.drawer(w.sound("song"));
            w.tap("=Remove group");
            w.check(groups(w).isEmpty(), "no group is left: " + groups(w).toJson());
            w.undo();
            w.check(groups(w).size() == 1 && groups(w).groups().get(0).isMuted(), "one Undo brings it back as it was: " + groups(w).toJson());
        });
        w.end();
    }

    private static AudioGroups groups(SoundWalkRig w) throws Exception { return w.timeline().getAudioGroups(); }

    /** A button that a finger can get to: whole on the screen once its row or page has been scrolled. */
    private static void reach(SoundWalkRig w, String what) throws Exception {
        View v = w.look(x -> SoundWalkRig.says(x, what), 1500);
        if (v == null) { w.check(false, "\"" + what + "\" is there for a finger: it is not on the page or has no width"); return; }
        w.place(v);
        Rect r = new Rect();
        boolean whole = SoundWalkRig.ui(() -> v.getGlobalVisibleRect(r) && r.width() >= v.getWidth() - 2 && r.height() >= v.getHeight() - 2);
        w.check(whole, "\"" + what + "\" shows whole: " + r + " of " + v.getWidth() + " x " + v.getHeight());
    }
}

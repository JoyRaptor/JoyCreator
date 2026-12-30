package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * A sound swapped for another file, told apart by pitch in the film. First for a sound whose file is there: every button in reach
 * is read for a way to do it, then the Media catalog's own row is touched. Then for a sound whose file has gone, which the catalog
 * does offer: turned to half beforehand, swapped, undone and redone, left and opened again.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkSwapTest {
    @Test public void swap() throws Exception {
        SoundWalkRig w = new SoundWalkRig("swap");
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        SoundWalkRig.Picker files = new SoundWalkRig.Picker(w.tone("bell", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 10));
        Emu.ins().addMonitor(files);
        try {
            w.step("a sound whose file is there", () -> {
                w.drawer(w.sound("song"));
                String way = way();
                for (String tab : new String[]{"=Effects", "=Move"}) {
                    View t = w.look(v -> SoundWalkRig.says(v, tab), 2000);
                    if (t == null) { w.say("INFO  no tab " + tab); continue; }
                    w.tap(t);
                    way += way();
                }
                w.shot("drawer");
                w.closeDrawer();
                w.say("INFO  what offers another file for a picked sound: " + (way.isEmpty() ? "nothing" : way));
                w.tap(R.id.editor_title);
                w.tap("More");
                w.tap("Relink media");
                Emu.sleep(1500);
                w.shot("catalog");
                View row = w.see("the song's row", v -> v instanceof TextView && SoundWalkRig.says(v, "song"), 5000);
                w.tap(row);
                Emu.sleep(2000);
                w.check(!way.isEmpty() || files.asked > 0, "a sound whose file is there can be swapped for another: nothing on its tools or in its drawer offers it, and its row in the Media catalog does nothing");
                Emu.shell("input keyevent 4");
                Emu.sleep(1500);
            });
            Uri before = w.sound("song").getSourceUri();
            w.step("turned to half, then its file is lost and swapped", () -> {
                w.pick(w.sound("song"));
                w.volumeBar(0.5);
                w.tap(R.id.volume_drawer_close);
                java.io.File gone = new java.io.File(before.getPath());
                w.tap(R.id.btn_close);
                Emu.sleep(2000);
                w.check(gone.delete(), "the song's file is taken away");
                w.again();
                w.shot("missing");
                files.asked = 0;
                View row = w.look(v -> SoundWalkRig.says(v, "Missing \u2014"), 8000);
                if (row == null) {
                    w.say("INFO  the catalog did not come up by itself");
                    w.tap(R.id.editor_title);
                    w.tap("More");
                    w.tap("Relink media");
                    row = w.see("Missing \u2014", 8000);
                }
                w.tap(row);
                w.check(SoundWalkRig.until(5000, () -> files.asked == 1), "the missing sound's row asks for a file");
                w.tap("=Replace");
                Emu.sleep(2500);
                w.shot("swapped");
                for (int i = 0; i < 3 && w.look(v -> SoundWalkRig.says(v, "Media catalog"), 800) != null; i++) {
                    Emu.shell("input keyevent 4");
                    Emu.sleep(1500);
                }
                View later = w.look(v -> SoundWalkRig.says(v, "=Later"), 1500);
                if (later != null) w.tap(later);
                w.shot("back-in-the-editor");
                w.check(!before.equals(only(w).getSourceUri()), "the sound has the other file: " + w.told());
            });
            w.step("undo and redo", () -> {
                Uri now = only(w).getSourceUri();
                w.undo();
                w.check(before.equals(only(w).getSourceUri()), "Undo gives the old file back");
                View list = w.look(v -> SoundWalkRig.says(v, "Media catalog"), 1500);
                if (list != null) { Emu.shell("input keyevent 4"); Emu.sleep(1500); }
                w.redo();
                w.check(now.equals(only(w).getSourceUri()), "Redo swaps again");
            });
            w.step("left, opened again, in the film", () -> {
                w.leaveAndReopen();
                w.say("INFO  reopened: " + w.told());
                double set = only(w).getVolumeLevel();
                w.check(Math.abs(set - 0.5) < 0.05, "it kept its level of a half: " + set);
                SoundWalkRig.Film f = w.film("swapped");
                w.level(f, "the other sound at the level set", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, set, 0.5, 2, 4.1, 6, 7.5);
                w.level(f, "the old sound is not heard", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 0, 0.5, 2, 4.1, 6, 7.5);
                w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 4.1, 6, 7.5);
                w.samePicture(was, f, "a sound swapped");
            });
        } finally {
            Emu.ins().removeMonitor(files);
        }
        w.end();
    }

    /** The sound that is not hum: a swap may give it the new file's name. */
    private static AudioClip only(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            for (AudioClip c : w.timeline().getAudioClips()) if (!"hum".equals(c.getLabel())) return c;
            throw new AssertionError("no other sound than hum");
        });
    }

    /** Whatever is shown that offers another file for a sound (the channel chip "Swap", left for right, is not one). */
    private static String way() throws Exception {
        return SoundWalkRig.ui(() -> {
            View v = SoundWalkRig.first(x -> {
                for (String s : new String[]{"replace", "relink", "change sound", "change the sound", "swap sound", "another sound", "another file", "change file"}) {
                    if (SoundWalkRig.says(x, s)) return true;
                }
                return false;
            });
            return v == null ? "" : "[" + (v instanceof TextView ? ((TextView) v).getText() : "") + " / " + v.getContentDescription() + "] ";
        });
    }
}

package cc.joycreator.avatar.emu;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.VoiceCleanChains;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.tools.sound.CleanUpTarget;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * STATE: a clean-up of a sound (Remove background noise), by finger to the film: heard first, cancelled, heard again, applied; no second one
 * beside it; undo and redo; the sound cut, the project left and opened again; switched off. The cleaning itself is NOT proven here: its
 * code runs on phones only. The copies it would write (the preview's and the whole clip's) lie ready under the names the app
 * gives them, with 1900 Hz in place of hum's 1000, so what is walked is everything around the cleaning.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkCleanUpTest {
    @Test public void cleanUp() throws Exception {
        SoundWalkRig w = new SoundWalkRig("clean-up");
        File cleaned = new File(w.app.getFilesDir(), "TEST_cleaned.m4a"), piece = new File(w.app.getFilesDir(), "TEST_cleaned_5s.m4a");
        w.asCopy(w.tone("cleaned", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 10), cleaned);
        w.asCopy(w.tone("cleaned5", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 5), piece);
        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        w.step("heard first, then cancelled", () -> {
            w.goTo(1);
            plant(w, cleaned, piece);
            w.effects(w.sound("hum"));
            w.addEffect("Remove background noise");
            Emu.sleep(2000);
            w.shot("preview");
            w.check(w.look(v -> SoundWalkRig.says(v, "=Apply to the whole clip"), 5000) != null, "the preview of about 5 s is up");
            w.tap("Switch between the sound as it was and cleaned up");
            w.shot("before");
            w.tap("=Cancel");
            w.check(!on(w) && w.look(v -> SoundWalkRig.says(v, "=Apply to the whole clip"), 1000) == null, "Cancel leaves the sound as it was");
        });
        w.step("applied", () -> {
            plant(w, cleaned, piece);
            w.addEffect("Remove background noise");
            Emu.sleep(2000);
            w.tap("=Apply to the whole clip");
            for (int i = 0; i < 30 && !on(w); i++) Emu.sleep(500);
            Assert.assertTrue("the cleaned copy plays", on(w));
            w.shot("applied");
            w.addEffect("Remove room echo");
            Emu.sleep(1000);
            w.shot("a-second-one");
            w.check(on(w) && w.look(v -> SoundWalkRig.says(v, "=Apply to the whole clip"), 1000) == null, "a second clean-up is not begun beside it");
            w.undo();
            w.check(!on(w), "one Undo gives the recording back");
            w.redo();
            w.check(on(w), "Redo the cleaned copy");
            w.leaveEffects();
        });
        w.step("cut, left and opened again, in the film", () -> {
            w.cutOff("hum", 6);
            w.leaveAndReopen();
            w.check(on(w), "the cleaned copy still plays opened again");
            SoundWalkRig.Film f = w.film("cleaned");
            w.level(f, "the cleaned copy until the cut at 6 s", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, new double[]{0.5, 3, 5.8, 6.3, 7.5}, new double[]{1, 1, 1, 0, 0});
            w.level(f, "nothing of the recording under it", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 0, 0.5, 3, 5.8, 7.5);
            w.level(f, "song as before", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 3, 5, 7.5);
            w.samePicture(was, f, "a sound cleaned");
        });
        w.step("switched off", () -> {
            w.goTo(3);
            w.effects(w.sound("hum"));
            w.tap("Off plays the original recording");
            w.shot("off");
            w.check(!on(w) && w.look(v -> SoundWalkRig.says(v, "The cleaned copy is kept"), 2000) != null, "Off plays the recording and keeps the copy");
            w.leaveEffects();
            SoundWalkRig.Film f = w.film("off");
            w.level(f, "the recording until the cut", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, new double[]{0.5, 3, 5.8, 6.3, 7.5}, new double[]{1, 1, 1, 0, 0});
            w.level(f, "nothing of the copy", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 0, 0.5, 3, 5.8, 7.5);
            w.samePicture(was, f, "a clean-up switched off");
        });
        w.end();
    }

    private static boolean on(SoundWalkRig w) throws Exception { return w.sound("hum").isBakedSource(); }

    /** Lays the copies where the app looks before it starts cleaning. Without them its ARM code would take the emulator's app down. */
    private static void plant(SoundWalkRig w, File whole, File piece) throws Exception {
        AudioClip c = w.sound("hum");
        BakedAudioCache cache = new BakedAudioCache(w.app);
        CleanUpTarget t = CleanUpTarget.of(c);
        File project = w.st.projectDir(((FaditorProject) SoundWalkRig.get(w.a, "project")).getId()), previews = new File(w.app.getCacheDir(), "voice-preview");
        Files.copy(whole.toPath(), cache.fileFor(project, new BakedAudioCache.Request(t.original(), t.bakeStartMs(), t.bakeEndMs(), VoiceCleanChains.NOISE)).toPath(),
                StandardCopyOption.REPLACE_EXISTING);
        long head = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        previews.mkdirs();
        for (long from = head - 20; from <= head + 20; from++) {   // the playhead rests on a picture, a few ms from what was typed
            File f = cache.fileFor(previews, BakedAudioCache.preview(t.original(), from, t.playsToMs(), VoiceCleanChains.NOISE));
            Files.copy(piece.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(piece.toPath(), BakedAudioCache.previewBefore(f).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

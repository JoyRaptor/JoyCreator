package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.view.View;

import androidx.documentfile.provider.DocumentFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.model.AudioClip;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;

/**
 * STU-w-soundin (a hand walk, 12-30): Add, "Music or sound" went straight to Android's file box. It shows the person's own
 * sounds first, as the film chooser shows their films, then the song that comes with the app, and the phone's files as one
 * choice among them. And a sound that is there can be changed for another where it lies: it keeps its place and its level,
 * one Undo brings the old one back, and the film has the new pitch.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundChooserTest {
    @Test public void ownSoundsFirstAndAnotherInPlace() throws Exception {
        SoundWalkRig w = new SoundWalkRig("chooser");
        StringBuilder said = new StringBuilder();
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(w.app, w.out, said);
        w.say("INFO  " + said.toString().replace('\n', ' '));
        File bell = w.tone("bell", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 10);
        DocumentFile folder = DocumentFile.fromTreeUri(w.app, JoyFolderHome.treeUri(w.app));
        DocumentFile kept = folder.createFile("audio/x-wav", "TEST library bell.wav");
        try (OutputStream o = w.app.getContentResolver().openOutputStream(kept.getUri())) { o.write(Files.readAllBytes(bell.toPath())); }

        w.open(w.project());
        SoundWalkRig.Film was = w.base();
        SoundWalkRig.Picker files = new SoundWalkRig.Picker(bell);
        Emu.ins().addMonitor(files);
        try {
            w.step("Add, Music or sound: the Library first", () -> {
                w.goTo(4);
                add(w);
                View card = w.look(v -> SoundWalkRig.says(v, "TEST library bell"), 30_000);
                w.shot("chooser");
                w.check(files.asked == 0, "Android's file box does not come up by itself: asked " + files.asked);
                w.check(card != null, "the sound in the Joy Creator folder is offered");
                w.check(w.look(v -> SoundWalkRig.says(v, "=Browse device"), 1000) != null, "the phone's files are one choice");
                w.check(w.look(v -> SoundWalkRig.says(v, "MusicScape demo song"), 1000) != null, "the song that comes with the app is offered");
                w.tap(card);
                w.check(SoundWalkRig.until(10_000, () -> w.timeline().getAudioClips().size() == 3), "a tap on it adds it: " + w.told());
                AudioClip c = last(w);
                w.check(Math.abs(c.getOffsetMs() - 4000) <= 60, "at the playhead: " + c.getOffsetMs() + " ms");
                w.undo();
                w.check(w.timeline().getAudioClips().size() == 2, "one Undo takes it out: " + w.told());
            });
            w.step("the song that comes with the app", () -> {
                add(w);
                w.tap("MusicScape demo song");
                w.check(SoundWalkRig.until(10_000, () -> w.timeline().getAudioClips().size() == 3), "it is added: " + w.told());
                w.check(last(w).getSourceDurationMs() > 5000, "it has a length: " + last(w).getSourceDurationMs() + " ms");
                w.undo();
            });
            w.step("the phone's files", () -> {
                files.asked = 0;
                add(w);
                w.tap("=Browse device");
                w.check(SoundWalkRig.until(10_000, () -> w.timeline().getAudioClips().size() == 3), "the picked file is added: " + w.told());
                w.check(files.asked == 1, "Android's file box was asked once: " + files.asked);
                w.undo();
            });
        } finally {
            Emu.ins().removeMonitor(files);
        }
        Uri before = w.sound("song").getSourceUri();
        w.step("another sound in the song's place", () -> {
            w.pick(w.sound("song"));
            w.volumeBar(0.5);
            w.tap(R.id.volume_drawer_close);
            View way = w.see("=Replace sound", 5000);
            w.shot("toolbar");
            w.tap(way);
            View card = w.look(v -> SoundWalkRig.says(v, "TEST library bell"), 30_000);
            w.shot("replace");
            w.check(card != null, "the sound in the Joy Creator folder is offered");
            w.tap(card);
            Emu.sleep(2500);
            w.shot("replaced");
            AudioClip c = first(w);
            w.check(!before.equals(c.getSourceUri()), "it has the other file");
            w.check(w.timeline().getAudioClips().size() == 2 && c.getOffsetMs() == 0 && c.getEndOnTimelineMs() == 8000 && Math.abs(c.getVolumeLevel() - 0.5) < 0.03,
                    "it keeps its place, its length and its level: " + w.told());
            w.undo();
            w.check(before.equals(first(w).getSourceUri()), "one Undo brings the old one back");
            w.redo();
            w.check(!before.equals(first(w).getSourceUri()), "Redo changes it again");
        });
        w.step("left, opened again, in the film", () -> {
            double set = first(w).getVolumeLevel();
            w.leaveAndReopen();
            SoundWalkRig.Film f = w.film("replaced");
            w.level(f, "the other sound at the level set", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, set, 0.5, 2, 4.1, 6, 7.5);
            w.level(f, "the old sound is not heard", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 0, 0.5, 2, 4.1, 6, 7.5);
            w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 4.1, 6, 7.5);
            w.samePicture(was, f, "a sound replaced");
        });
        w.end();
    }

    private static void add(SoundWalkRig w) throws Exception {
        w.tap(R.id.tool_add_asset);
        w.tap(w.see("Music or sound", 5000));
    }

    private static AudioClip last(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            for (AudioClip c : w.timeline().getAudioClips()) if (!"hum".equals(c.getLabel()) && !"song".equals(c.getLabel())) return c;
            throw new AssertionError("no new sound");
        });
    }

    /** The sound on song's lane, whatever it is called by now. */
    private static AudioClip first(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            List<AudioClip> all = w.timeline().getAudioClips();
            for (AudioClip c : all) if (!"hum".equals(c.getLabel())) return c;
            throw new AssertionError("no other sound than hum");
        });
    }
}
package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-replsilent: a film clip whose sound is off gets another film, which has a sound of its own. Either that sound is heard or the
 * person is told that it is off: a film silent without a word looks broken. Once with the first film's sound taken out by
 * "Extract audio" (it stays on its lane), once with it switched off in the Volume panel.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkReplacedSilentTest {
    private static final String OFF = "sound is off";

    @Test public void notSilentWithoutAWord() throws Exception {
        SoundWalkRig w = new SoundWalkRig("replaced-silent");
        com.fadcam.ui.faditor.model.FaditorProject p = w.projectWithOwnSound();
        Transcript words = new Transcript();
        words.words.add(new TranscriptWord("TEST", 500, 1500));
        p.getTimeline().getClip(0).addTranscript(new NamedTranscript("TEST", "test", words));
        w.open(p);
        File silent = new File(w.app.getFilesDir(), "TEST_walk_other.mp4");
        MotionFootageTransitionTest.filmBouncing(silent, SoundWalkRig.FPS, 8 * SoundWalkRig.FPS, 1, 240 / SoundWalkRig.FPS);
        File other = w.heard(silent, w.tone("new", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 8), "TEST_walk_other_heard.mp4");
        String[] told = {"", ""};
        w.step("switched off in Volume, then replaced", () -> {
            w.pickClip(0);
            w.tap(R.id.tool_mute);
            w.tap(R.id.volume_drawer_icon);
            w.check(off(w, 0), "the first clip's sound is off");
            w.tap(R.id.volume_drawer_close);
            told[0] = replace(w, 0, other, "after-volume");
            w.check(told[0].contains("words of the old film were removed"), "its old words are gone, and that is said too: " + told[0]);
        });
        w.step("taken out, then replaced", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_audio);
            w.check(SoundWalkRig.until(60_000, () -> w.timeline().getAudioClips().size() == 2), "a sound of its own is there: " + w.told());
            Emu.sleep(4000);
            told[1] = replace(w, 1, other, "after-extract");
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("replaced");
            double first = f.at(2, SoundWalkRig.SONG) / SoundWalkRig.SONG_AT, second = f.at(6, SoundWalkRig.SONG) / SoundWalkRig.SONG_AT;
            w.say("INFO  the new film's own sound: first clip " + first + ", second " + second + "; the old film's: " + f.at(2, SoundWalkRig.OTHER) / SoundWalkRig.OTHER_AT
                    + ", " + f.at(6, SoundWalkRig.OTHER) / SoundWalkRig.OTHER_AT + "; " + w.told());
            w.check(first > 0.9 || told[0].contains(OFF), "switched off in Volume: the new film is heard, or it is said that it is off: " + first + ", said " + told[0]);
            w.check(second > 0.9 || told[1].contains(OFF), "taken out: the new film is heard, or it is said that it is off: " + second + ", said " + told[1]);
        });
        w.step("turned on in Volume, as the note says", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_mute);
            w.shot("volume-off");
            if (off(w, 1)) w.tap(R.id.volume_drawer_icon);
            w.shot("volume-on");
            w.tap(R.id.volume_drawer_close);
            double second = w.film("turned-on").at(6, SoundWalkRig.SONG) / SoundWalkRig.SONG_AT;
            w.check(!off(w, 1) && second > 0.9, "one tap on the speaker and the new film is heard: " + second + " of its level");
        });
        w.step("a film without a sound in its place", () -> {
            String said = replace(w, 0, silent, "silent-film");
            w.check(said.contains("Video replaced") && !said.contains(OFF), "nothing is said of a sound that is not there: " + said);
        });
        w.end();
    }

    private static boolean off(SoundWalkRig w, int i) throws Exception {
        return SoundWalkRig.ui(() -> w.timeline().getClip(i).isAudioMuted());
    }

    /** Another film by the Replace button; what was said then. */
    private static String replace(SoundWalkRig w, int i, File other, String shot) throws Exception {
        android.net.Uri before = SoundWalkRig.ui(() -> w.timeline().getClip(i).getSourceUri());
        SoundWalkRig.Picker files = new SoundWalkRig.Picker(other);
        Emu.ins().addMonitor(files);
        try {
            w.pickClip(i);
            w.tap("=Replace");
            w.tap("=Browse device");
            w.check(SoundWalkRig.until(20_000, () -> !before.equals(w.timeline().getClip(i).getSourceUri())), "clip " + i + " has the other film");
            android.view.View note = w.look(v -> v instanceof android.widget.TextView
                    && (SoundWalkRig.says(v, OFF) || SoundWalkRig.says(v, "old film were removed") || SoundWalkRig.says(v, "Video replaced")), 10_000);
            String said = note == null ? "" : SoundWalkRig.ui(() -> ((android.widget.TextView) note).getText().toString());
            w.shot(shot);
            Clip c = SoundWalkRig.ui(() -> w.timeline().getClip(i));
            w.say("INFO  clip " + i + " replaced: sound " + (c.isAudioMuted() ? "off" : "on") + ", level " + c.getVolumeLevel() + ", said " + said);
            return said;
        } finally {
            Emu.ins().removeMonitor(files);
        }
    }
}

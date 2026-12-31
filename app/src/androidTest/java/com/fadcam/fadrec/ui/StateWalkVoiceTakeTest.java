package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.capture.voice.VoiceEngine;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

import cc.joycreator.avatar.emu.StateWalkFolder;

/**
 * STATE walk, a take of the voice: Capture on Audio, recorded, bookmarked, paused, carried on while the person is in the lobby
 * and out of the app, stopped and saved. It plays there and then; more is recorded onto its end; its Library button leads to its
 * card, and that opens and plays to the end. Audio has one recorder of its own: ours or the old one changes nothing here.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkVoiceTakeTest extends StateWalkTakeCase {
    private VoiceEngine voice;

    @After public void noTakeLeft() {
        if (voice == null) return;
        HoverRig.main(() -> {
            if (voice.isActive()) voice.stop();
            return null;
        });
        sleep(1500);
    }

    @Test public void fromTheButtonToTheSoundPlayed() throws Exception {
        Log.i(TAG, "SKIPPED: what is heard: the emulator's microphone is silent and it has no loudspeaker");
        picker(true);
        StateWalkFolder.choose(rig.app);
        picker(false);
        voice = VoiceEngine.get(rig.app);
        HoverRig.main(() -> {
            voice.newRecording();
            return null;
        });
        walkIn();
        mode(R.string.capture_ui_mode_audio_hint);
        rig.shot(shot("before"));
        push(R.string.voice_record);
        until("it records", 10_000, () -> voice.isRecording() && voice.sessionMs() > 3000);
        push(R.string.voice_bookmark);
        until("a bookmark", 5000, () -> voice.bookmarks().all().size() == 1);
        rig.shot(shot("recording"));
        push(R.string.voice_pause);
        until("paused", 6000, voice::isPaused);
        long at = voice.takeMs();
        sleep(4000);
        assertEquals("nothing is added while paused", at, voice.takeMs());
        push(R.string.voice_resume);
        until("going again", 6000, voice::isRecording);

        captureToLobby();
        assertTrue("it goes on in the lobby", voice.isRecording());
        lobbyToCapture();
        homeAndBack(5000);
        assertTrue("it went on out of the app", voice.isRecording() && voice.takeMs() > at + 8000);
        until("the recorder is still there", 8000, () -> says(word(R.string.voice_stop)) != null);
        rig.shot(shot("before_stop"));
        push(R.string.voice_stop);
        until("saved: it can be played", 15_000, () -> says(word(R.string.voice_play_play)) != null);
        long saved = voice.takeMs();
        rig.shot(shot("saved"));

        push(R.string.voice_play_play);
        until("it plays there and then", 8000, () -> says(word(R.string.voice_play_pause)) != null);
        sleep(2500);
        rig.shot(shot("playing"));
        push(R.string.voice_play_pause);
        until("and pauses", 5000, () -> says(word(R.string.voice_play_play)) != null);

        push(R.string.voice_play_record_more);
        until("more is recorded", 10_000, () -> voice.isRecording() && voice.takeMs() > saved + 4000);
        push(R.string.voice_stop);
        until("saved again", 15_000, () -> says(word(R.string.voice_play_play)) != null);
        int length = Math.round(voice.takeMs() / 1000f);
        assertTrue("longer than before", voice.takeMs() > saved + 3500);
        assertEquals("the bookmark is kept", 1, voice.bookmarks().all().size());

        push(R.string.voice_in_library);
        until("the Library", 30_000, () -> shown(byId(R.id.library_root)));
        sleep(3000);
        String name = sound(voice.store().dir());
        assertNotNull("one sound file of it", name);
        open(name);
        plays(length, false);
    }

    private void push(int words) {
        until(word(words) + " is there", 8000, () -> says(word(words)) != null);
        tap(says(word(words)));
    }

    /** The name of the one sound file made of the recording's parts. */
    private static String sound(File dir) {
        String found = null;
        String[] all = dir.list();
        if (all != null) for (String n : all) if (n.endsWith(".wav") && !n.startsWith("part-")) found = n.substring(0, n.length() - 4);
        return found;
    }
}
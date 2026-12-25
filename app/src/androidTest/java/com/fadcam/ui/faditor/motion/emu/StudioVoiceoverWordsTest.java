package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.clip;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.shot;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.tap;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.audio.SpeechTimes;
import com.fadcam.ui.faditor.audio.SpokenNote;
import com.fadcam.ui.faditor.audio.TextVoiceover;
import com.fadcam.ui.faditor.audio.VoiceoverFromTextDialog;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.transcript.NamedTranscript;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/** P073: the voiceover pop-up keeps what was typed, and a voiceover's words can be changed on the timeline, in the real editor. */
@RunWith(AndroidJUnit4.class)
public final class StudioVoiceoverWordsTest {
    private static final String TYPED = "Hello there. This is a TEST of the voice.";

    /** Typed, closed, opened again: the words are there. Then made, where the machine has a voice; if not, they are still there. */
    @Test public void whatWasTypedIsNeverLost() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        app.getSharedPreferences("joy_voiceover", 0).edit().clear().commit();
        FaditorProject p = new FaditorProject("p073-typed");
        p.getTimeline().addAudioClip(sound("music", "m", 0, 14_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            AtomicReference<TextVoiceover.Made> made = new AtomicReference<>();
            File dir = new File(app.getCacheDir(), "TEST_p073");
            Runnable show = () -> VoiceoverFromTextDialog.show(a, null, dir, (m, label) -> made.set(m));
            onMain(show);
            Thread.sleep(3000);
            type(TYPED);
            Thread.sleep(800);
            shot(p, "1-typed");
            tap("Cancel");
            Thread.sleep(1200);
            onMain(show);
            Thread.sleep(3000);
            assertEquals("the words are there again", TYPED, String.valueOf(box().getText()));
            shot(p, "2-again");
            tap("Make it");
            for (int i = 0; i < 60 && made.get() == null && (i < 10 || box() == null || !box().isEnabled()); i++) Thread.sleep(500);
            shot(p, "3-made");
            TextVoiceover.Made m = made.get();
            if (m == null) {
                MotionEmu.log("p073: no voice on this machine");
                assertEquals("a voice that fails leaves the words", TYPED, String.valueOf(box().getText()));
                tap("Cancel");
                return;
            }
            MotionEmu.log("p073: made " + m.durationMs + " ms, " + m.words.size() + " words timed");
            assertTrue("it lasts as long as such words do: " + m.durationMs, m.durationMs > 1200 && m.durationMs < 9000);
            assertTrue("every word has its time, or none has: " + m.words.size(), m.words.isEmpty() || m.words.size() == 9);
            SpokenNote note = SpokenNote.read(m.file);
            assertEquals("the file knows its words", TYPED, note == null ? null : note.text);
            assertNull("the pop-up is closed", box());
            onMain(show);
            Thread.sleep(2000);
            assertTrue("and the next one is empty", !TYPED.contentEquals(String.valueOf(box().getText())));
            tap("Cancel");
            m.file.delete();
        }
    }

    /** A 10 s voiceover says something else, first 6 s long, then 14: what comes after goes along; each is one Undo. */
    @Test public void changingTheWordsKeepsTheRestInStep() throws Exception {
        FaditorProject p = new FaditorProject("p073-change");
        AudioClip voice = sound("voice", "v", 0, 10_000, false);
        new SpokenNote("The old words", "", 1f, 1f).writeInto(new File(voice.getSourceUri().getPath()));
        voice.setVolumeLevel(0.5f);
        NamedTranscript old = made(voice, "The old words", 10_000).transcript("t1", "As typed");
        voice.addTranscript(old);
        p.getTimeline().addAudioClip(voice, false);
        p.getTimeline().addAudioClip(sound("next", "v", 10_000, 2000, false), false);
        p.getTimeline().addAudioClip(sound("guest", "g", 11_000, 1000, false), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> invoke(a, "showAudioDrawer", new Class<?>[]{AudioClip.class}, clip(a, "voice")));
            Thread.sleep(2000);
            shot(p, "1-drawer");
            tap("Change the words");
            Thread.sleep(2500);
            shot(p, "2-popup");
            assertEquals("the pop-up has its words", "The old words", String.valueOf(box().getText()));
            tap("Cancel");
            Thread.sleep(1200);

            for (long ms : new long[]{6000, 14_000}) {
                AudioClip other = sound("other" + ms, "x", 0, ms, true);
                TextVoiceover.Made m = made(other, "Quite other words", ms);
                onMain(() -> invoke(a, "changeTextVoiceover", new Class<?>[]{AudioClip.class, TextVoiceover.Made.class, String.class}, clip(a, "voice"), m, "Quite other words"));
                Thread.sleep(2500);
                shot(p, "3-changed-" + ms);
                String[] at = new String[1];
                onMain(() -> {
                    AudioClip v = timeline(a).getAudioClips().get(0);
                    NamedTranscript t = v.getActiveNamedTranscript();
                    at[0] = v.getOffsetMs() + "-" + v.getEndOnTimelineMs() + " next " + clip(a, "next").getOffsetMs() + " guest " + clip(a, "guest").getOffsetMs()
                            + " level " + v.getVolumeLevel() + " words " + (t == null ? "none" : t.id + " " + t.transcript.words.get(0).text);
                });
                MotionEmu.log("p073 changed to " + ms + ": " + at[0]);
                assertEquals("0-" + ms + " next " + ms + " guest " + (ms + 1000) + " level 0.5 words t1 Quite", at[0]);
                Thread.sleep(1000);
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(2000);
                onMain(() -> at[0] = clip(a, "voice").getEndOnTimelineMs() + " " + clip(a, "next").getOffsetMs() + " " + clip(a, "guest").getOffsetMs()
                        + " " + clip(a, "voice").getActiveNamedTranscript().transcript.words.get(1).text);
                assertEquals("one Undo puts all back", "10000 10000 11000 old", at[0]);
            }
        }
    }

    private static TextVoiceover.Made made(AudioClip from, String text, long ms) {
        String[] w = text.split(" ");
        SpeechTimes.Word[] words = new SpeechTimes.Word[w.length];
        for (int i = 0; i < w.length; i++) words[i] = new SpeechTimes.Word(w[i], i * 700, i * 700 + 600);
        return new TextVoiceover.Made(new File(from.getSourceUri().getPath()), ms, Arrays.asList(words));
    }

    /** The box being typed in, in the window on top; null when there is none. */
    private static AccessibilityNodeInfo box() {
        AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        return root == null ? null : box(root);
    }

    private static AccessibilityNodeInfo box(AccessibilityNodeInfo n) {
        if (n.isEditable() || "android.widget.EditText".contentEquals(String.valueOf(n.getClassName()))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i), hit = c == null ? null : box(c);
            if (hit != null) return hit;
        }
        return null;
    }

    private static void type(String text) {
        AccessibilityNodeInfo b = box();
        assertNotNull("a box to type in", b);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        assertTrue(b.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args));
    }
}

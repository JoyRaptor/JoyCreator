package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.clip;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.places;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.shot;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.tap;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sound.CloseUpView;
import com.fadcam.ui.faditor.sound.SoundDesk;
import com.fadcam.ui.faditor.sound.SoundStartView;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * W1-P014, editing sound in the real editor with a finger's own events: the Sound door, the close-up, a stretch swept
 * and cut and tapped back, ums and gaps, and the transcript reading a sound as sound. The TEST voice speaks at 0-2, 3-6
 * and 8-10 s.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSoundDeskTest {
    /** As drawn: 112 dp to the second. */
    private static final float DP_PER_S = 112f;

    /** Sound in New: one big Record, which stops itself; then the recording is there with its close-up. */
    @Test public void theSoundDoorRecordsAtOnce() throws Exception {
        MotionEmu.ins().getUiAutomation().grantRuntimePermission(MotionEmu.ins().getTargetContext().getPackageName(),
                android.Manifest.permission.RECORD_AUDIO);
        FaditorProject shots = new FaditorProject("p014-door");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(MotionEmu.ins().getTargetContext(),
                FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true))) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            shot(shots, "1-start");
            View start = find(a.findViewById(R.id.player_container), SoundStartView.class);
            onMain(() -> assertTrue("Record stands where the picture would be", start.isShown()));
            onMain(() -> ((ViewGroup) start).getChildAt(1).performClick());
            Thread.sleep(3500);
            shot(shots, "2-recording");
            onMain(() -> ((ViewGroup) start).getChildAt(1).performClick());
            Thread.sleep(3000);
            shot(shots, "3-recorded");
            onMain(() -> {
                assertEquals("one sound", 1, timeline(a).getAudioClips().size());
                AudioClip c = timeline(a).getAudioClips().get(0);
                assertEquals("Recording", c.getLabel());
                assertTrue("about as long as it ran: " + c.getTrimmedDurationMs(), c.getTrimmedDurationMs() > 2000);
                assertFalse("Record is gone", start.isShown());
                assertTrue("the close-up is there", desk(a).isShown());
            });
        }
    }

    /** E1: Quiet, Bleep and Clean on the picked stretch: the button lights, the bar stands under the wave, each is one Undo. */
    @Test public void cardsOnAStretch() throws Exception {
        FaditorProject p = new FaditorProject("p014-cards");
        p.getTimeline().addAudioClip(voice(), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            seek(a, 4500);
            Thread.sleep(3000);
            onMain(() -> desk(a).focus().pick(3500, 4400));
            Thread.sleep(800);
            shot(p, "1-picked");
            pressBar(a, "Quiet");
            Thread.sleep(1500);
            shot(p, "2-quiet");
            onMain(() -> assertEquals("quiet 3500-4400", cards(a)));
            pressBar(a, "Bleep");
            Thread.sleep(1500);
            shot(p, "3-bleep");
            onMain(() -> assertEquals("a bleep takes the quiet's place", "bleep 3500-4400", cards(a)));
            onMain(() -> desk(a).focus().pick(5300, 7400));
            pressBar(a, "Quiet");
            Thread.sleep(800);
            onMain(() -> desk(a).focus().pick(5300, 6800));
            Thread.sleep(400);
            boolean phone = !android.os.Build.SUPPORTED_ABIS[0].startsWith("x86");
            if (!phone) onMain(() -> plantClean(p, timeline(a).getAudioClips().get(0).getSourceUri()));
            pressBar(a, "Clean");
            Thread.sleep(700);
            shot(p, "4-cleaning");
            for (int i = 0; i < 240 && !cards(a).contains("clean"); i++) Thread.sleep(500);
            Thread.sleep(1200);
            shot(p, "5-cleaned");
            onMain(() -> assertEquals("bleep 3500-4400 quiet 5300-7400 clean 5300-6800", cards(a)));
            onMain(() -> {
                String f = timeline(a).getAudioClips().get(0).getAudioFx().get(2).file;
                assertTrue("its copy is there, 1.7 s of it: " + f + " " + new File(f).length(), new File(f).length() > 1.65 * 96_000 && new File(f).length() < 1.85 * 96_000);
            });
            onMain(() -> desk(a).focus().dropPick());
            Thread.sleep(600);
            shot(p, "6-bars");
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(2500);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            onMain(() -> assertEquals("Undo takes the clean one off", "bleep 3500-4400 quiet 5300-7400", cards(a)));
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(800);
            onMain(() -> assertEquals("Redo", "bleep 3500-4400 quiet 5300-7400 clean 5300-6800", cards(a)));
            onMain(() -> desk(a).focus().pick(5300, 6800));
            Thread.sleep(500);
            pressBar(a, "Clean");
            Thread.sleep(800);
            onMain(() -> assertEquals("a lit button takes it off", "bleep 3500-4400 quiet 5300-7400", cards(a)));
            shot(p, "7-off");
        }
    }

    /** A button of the picked stretch's own row: the tools under it have a Clean of their own. */
    private static void pressBar(FaditorEditorActivity a, String what) {
        onMain(() -> {
            ViewGroup tools = a.findViewById(R.id.faditor_tools_overlay);
            ViewGroup bar = (ViewGroup) tools.getChildAt(tools.getChildCount() - 1);
            assertEquals("the stretch's row is on top", "SoundBar", bar.getClass().getSimpleName());
            for (int i = 0; i < bar.getChildCount(); i++) {
                View b = bar.getChildAt(i);
                if (what.contentEquals(String.valueOf(b.getContentDescription()))) { assertTrue(b.isShown() && b.performClick()); return; }
            }
            throw new AssertionError("no " + what);
        });
    }

    /** The voice cleaner is an ARM library the cloud emulator cannot run: there its copy lies ready. */
    private static void plantClean(FaditorProject p, Uri file) {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        com.fadcam.ui.faditor.audio.BakedAudioCache c = new com.fadcam.ui.faditor.audio.BakedAudioCache(app);
        File f = c.fileFor(new com.fadcam.ui.faditor.project.ProjectStorage(app).projectDir(p.getId()),
                com.fadcam.ui.faditor.audio.BakedAudioCache.stretch(file, 5300, 6800));
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + 1700 * 96).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + 1700 * 96).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(48000).putInt(96000).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(1700 * 96);
        try { java.nio.file.Files.write(f.toPath(), b.array()); } catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    /** G1: music goes under the voice by itself, stays with it when it moves, and comes back when it is muted. */
    @Test public void musicStepsBackByItself() throws Exception {
        FaditorProject p = new FaditorProject("p014-steps-back");
        AudioClip talk = voice(), music = sound("music", "m", 0, 14_000, true);
        com.fadcam.ui.faditor.audio.StepBack.onMusic(music);
        p.getTimeline().addAudioClip(talk, false);
        p.getTimeline().addAudioClip(music, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            for (int i = 0; i < 40 && under(a, 4000) == 1; i++) Thread.sleep(500);
            shot(p, "1-under-the-voice");
            onMain(() -> {
                assertEquals("down while it talks", 0.25, under(a, 4000), 0.01);
                assertEquals("up after it", 1, under(a, 13_000), 0.01);
            });
            choose(a, "music");
            seek(a, 6500);
            Thread.sleep(2500);
            tap("Close-up");
            Thread.sleep(1500);
            shot(p, "2-close-up");
            onMain(() -> {
                for (AudioClip c : timeline(a).getAudioClips()) if ("voice".equals(c.getLabel())) c.setOffsetMs(4000);
                invoke(a, "scheduleAutoSave", new Class<?>[0]);
            });
            Thread.sleep(1500);
            onMain(() -> {
                assertEquals("the voice begins later now", 1, under(a, 2500), 0.01);
                assertEquals("and the music goes with it", 0.25, under(a, 13_000), 0.01);
            });
            shot(p, "3-moved");
            onMain(() -> {
                for (AudioClip c : timeline(a).getAudioClips()) if ("voice".equals(c.getLabel())) c.setMuted(true);
                invoke(a, "scheduleAutoSave", new Class<?>[0]);
            });
            Thread.sleep(1500);
            onMain(() -> assertEquals("a muted voice moves nothing", 1, under(a, 8000), 0.01));
        }
    }

    /** F3: two people in one recording: names in two goes, the quiet one brought up, a volume for each; every step is one Undo. */
    @Test public void twoVoices() throws Exception {
        FaditorProject p = new FaditorProject("p014-voices");
        AudioClip v = voice();
        turnDown(new File(v.getSourceUri().getPath()), 3000, 6000, 0.3);
        p.getTimeline().addAudioClip(v, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            seek(a, 4500);
            Thread.sleep(2500);
            tap("Voices");
            Thread.sleep(3000);
            shot(p, "1-no-names");
            onMain(() -> assertTrue("it heard who is quieter", String.valueOf(said(voices(a))).contains("The quiet moments are about 1")));
            tap("Say who talks");
            Thread.sleep(1200);
            typeName("Ann");
            shot(p, "2-who-talks-most");
            pressDialog("OK");
            Thread.sleep(1200);
            onMain(() -> desk(a).focus().pick(3000, 6010));
            Thread.sleep(600);
            shot(p, "3-picked");
            pressBar(a, "Who");
            Thread.sleep(1200);
            typeName("Ben");
            shot(p, "4-who-says-this");
            pressDialog("OK");
            Thread.sleep(1500);
            onMain(() -> {
                String[] who = com.fadcam.ui.faditor.transcript.PeopleNames.each(timeline(a).getAudioClips().get(0).getTranscript());
                assertEquals("Ann Ann Ann Ann Ben Ben Ben Ben Ben Ben Ben Ben Ann Ann", String.join(" ", who));
            });
            tap("Voices");
            Thread.sleep(2500);
            shot(p, "5-two-people");
            onMain(() -> assertTrue("Ben is the quiet one: " + said(voices(a)), said(voices(a)).contains("Ben is about 10 dB quieter")));
            tap("Even out by itself");
            Thread.sleep(1500);
            shot(p, "6-evened");
            onMain(() -> assertEquals("Ann 0, Ben 11, Ann 0", gains(a)));
            android.widget.SeekBar b = find((View) find(voices(a), "Ann").getParent(), android.widget.SeekBar.class);
            touch(b, b.getWidth() * 0.27f, b.getHeight() / 2f);
            Thread.sleep(1000);
            shot(p, "7-ann-down");
            String[] down = new String[1];
            onMain(() -> down[0] = gains(a));
            assertTrue("Ann goes down and Ben stays: " + down[0], down[0].matches("Ann -[4-8], Ben 11, Ann -[4-8]"));
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(2500);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            onMain(() -> assertEquals("one Undo: the slider", "Ann 0, Ben 11, Ann 0", gains(a)));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            onMain(() -> assertEquals("one Undo: evening out", "", gains(a)));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            onMain(() -> assertEquals("one Undo: Ben's name", 1, com.fadcam.ui.faditor.transcript.PeopleNames.all(
                    com.fadcam.ui.faditor.transcript.PeopleNames.each(timeline(a).getAudioClips().get(0).getTranscript())).size()));
            for (int i = 0; i < 3; i++) { onMain(() -> invoke(a, "performRedo", new Class<?>[0])); Thread.sleep(1200); }
            onMain(() -> assertEquals("Redo does all of it again", down[0], gains(a)));
        }
    }

    private static View voices(FaditorEditorActivity a) {
        View v = named(a.getWindow().getDecorView(), "VoicesPanel");
        assertTrue("Voices is open", v != null && v.isShown());
        return v;
    }

    /** Every word on a view. */
    private static String said(View v) {
        if (v instanceof android.widget.TextView) return ((android.widget.TextView) v).getText() + "\n";
        StringBuilder b = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(said(((ViewGroup) v).getChildAt(i)));
        return b.toString();
    }

    /** Who talks, turn by turn, and by how many dB each is changed; empty without the card. */
    private static String gains(FaditorEditorActivity a) {
        StringBuilder b = new StringBuilder();
        String last = null;
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = timeline(a).getAudioClips().get(0).getAudioFx();
        if (s != null) for (com.fadcam.ui.faditor.audio.fx.AudioFxCard c : s.cards()) {
            if (!"voices".equals(c.id)) continue;
            for (com.fadcam.ui.faditor.audio.fx.VoiceTurns.Turn t : c.turns) {
                String one = t.who + " " + Math.round(c.gainOf(t));
                if (!one.equals(last)) b.append(b.length() == 0 ? "" : ", ").append(one);
                last = one;
            }
        }
        return b.toString();
    }

    private static void typeName(String name) {
        onMain(() -> {
            java.util.List<View> all = new java.util.ArrayList<>(android.view.inspector.WindowInspector.getGlobalWindowViews());
            java.util.Collections.reverse(all);   // the dialog is the newest
            for (View w : all) {
                android.widget.EditText e = find(w, android.widget.EditText.class);
                if (e != null && e.isShown() && e.getHint() != null) { e.setText(name); return; }
            }
            throw new AssertionError("nowhere to type a name");
        });
    }

    private static void pressDialog(String what) {
        onMain(() -> {
            java.util.List<View> all = android.view.inspector.WindowInspector.getGlobalWindowViews();
            View b = find(all.get(all.size() - 1), what);
            for (View v = b; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) if (v.isClickable()) { v.performClick(); return; }
            throw new AssertionError("no " + what);
        });
    }

    /** The guest sits further from the microphone. */
    private static void turnDown(File wav, long fromMs, long toMs, double by) throws Exception {
        byte[] b = java.nio.file.Files.readAllBytes(wav.toPath());
        java.nio.ByteBuffer x = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int rate = x.getInt(24);
        for (int i = 44 + (int) (fromMs * rate / 1000) * 2; i < Math.min(b.length - 1, 44 + (int) (toMs * rate / 1000) * 2); i += 2) x.putShort(i, (short) (x.getShort(i) * by));
        java.nio.file.Files.write(wav.toPath(), b);
    }

    /** How loud the music is at a moment of the timeline. */
    private static double under(FaditorEditorActivity a, long ms) {
        for (AudioClip c : timeline(a).getAudioClips()) {
            com.fadcam.ui.faditor.audio.fx.AudioFxCard k = com.fadcam.ui.faditor.audio.StepBack.card(c);
            if (k == null) continue;
            if (k.curveMs == null) return 1;
            double g = k.curveGain[0];
            for (int i = 0; i < k.curveMs.length; i++) if (k.curveMs[i] + c.getOffsetMs() <= ms) g = k.curveGain[i];
            return g;
        }
        throw new AssertionError("the music lost its card");
    }

    private static String cards(FaditorEditorActivity a) {
        StringBuilder b = new StringBuilder();
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = timeline(a).getAudioClips().get(0).getAudioFx();
        if (s != null) for (com.fadcam.ui.faditor.audio.fx.AudioFxCard c : s.cards())
            b.append(com.fadcam.ui.faditor.sound.StretchEdit.kind(c)).append(' ').append(c.stretchFrom()).append('-').append(c.stretchTo()).append(' ');
        return b.toString().trim();
    }

    /** Hold and sweep in the close-up, Cut, and the + brings it back; each one Undo. */
    @Test public void aStretchIsSweptCutAndTappedBack() throws Exception {
        FaditorProject p = new FaditorProject("p014-stretch");
        p.getTimeline().addAudioClip(voice(), false);
        p.getTimeline().addAudioClip(sound("music", "m", 0, 14_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            seek(a, 4500);
            Thread.sleep(5000);
            shot(p, "1-close-up");
            CloseUpView w = closeUp(a);
            // "over the" is at 3.5 to 4.4 s
            sweep(w, xAt(w, a, 3520), xAt(w, a, 4350), w.getHeight() * 0.3f);
            Thread.sleep(600);
            shot(p, "2-picked");
            onMain(() -> assertTrue("a stretch is picked: " + desk(a).focus().from() + "-" + desk(a).focus().to(),
                    Math.abs(desk(a).focus().from() - 3470) < 60 && Math.abs(desk(a).focus().to() - 4430) < 60));
            tap("Cut");
            Thread.sleep(4000);
            shot(p, "3-cut");
            String[] got = new String[1];
            onMain(() -> got[0] = places(a, "voice"));
            assertTrue("two pieces that touch: " + got[0], got[0].matches("0:0-34\\d\\d 34\\d\\d:44\\d\\d-10000"));
            onMain(() -> assertEquals("the music is whole", 1, places(a, "music").split(" ").length));
            // The playhead stands on the seam: its + is in the middle, at the foot of the wave.
            float d = w.getResources().getDisplayMetrics().density;
            touch(w, w.getWidth() / 2f, w.getHeight() - 54 * d - 11 * d);
            Thread.sleep(2500);
            shot(p, "4-back");
            onMain(() -> assertEquals("the piece is back and it is one clip", "0:0-10000", places(a, "voice")));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("Undo of the +", got[0], places(a, "voice")));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("Undo of the cut", "0:0-10000", places(a, "voice")));
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("Redo cuts again", got[0], places(a, "voice")));
            shot(p, "5-redone");
            // The same + on the timeline's own row.
            EditorTimelineView t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 3470L));
            Thread.sleep(800);
            float[] at = new float[2];
            onMain(() -> {
                android.graphics.RectF[] row = new android.graphics.RectF[1];
                try {
                    java.lang.reflect.Field f = EditorTimelineView.class.getDeclaredField("soundBody");
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked") java.util.function.Function<String, android.graphics.RectF> body =
                            (java.util.function.Function<String, android.graphics.RectF>) f.get(t);
                    row[0] = body.apply(clip(a, "voice").getId());
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                at[0] = t.getWidth() / 2f;
                at[1] = row[0].bottom - 8 * d;
            });
            touch(t, at[0], at[1]);
            Thread.sleep(2500);
            shot(p, "6-back-on-timeline");
            onMain(() -> assertEquals("the + on the timeline puts it back too", "0:0-10000", places(a, "voice")));
        }
    }

    /** Somebody filmed while they talk, small over the sound: the picture is cut with the voice, and comes back with it. */
    @Test public void aPictureThatTalksIsCutWithTheVoice() throws Exception {
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_p014_cam.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 300);
        FaditorProject p = new FaditorProject("p014-talking-picture");
        p.getTimeline().addAudioClip(voice(), false);
        Clip cam = new Clip(Uri.fromFile(film), 10_000);
        cam.setLayerId("cam");
        cam.setAudioMuted(false);
        cam.setOverlayAudioEnabled(true);
        cam.addTranscript(voice().getTranscripts().get(0));   // it is known to talk
        p.getTimeline().addOverlayClip(cam);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            choose(a, "voice");
            seek(a, 4500);
            Thread.sleep(2500);
            shot(p, "1-before");
            onMain(() -> desk(a).focus().pick(3500, 4500));
            Thread.sleep(600);
            tap("Cut");
            Thread.sleep(4000);
            shot(p, "2-cut");
            onMain(() -> assertEquals("the picture is in the same pieces as the voice", places(a, "voice"), pictures(a)));
            onMain(() -> assertEquals("two of them", 2, timeline(a).getOverlayClips().size()));
            String[] cut = new String[1];
            onMain(() -> cut[0] = pictures(a));
            MotionEmu.log("P014 the picture " + cut[0]);
            seek(a, 6000);
            Thread.sleep(2500);
            shot(p, "3-after-the-cut");   // the film's own 7.0 s
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("one Undo", "0:0-10000", pictures(a)));
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("Redo", cut[0], pictures(a)));
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 3500L));
            Thread.sleep(2500);
            CloseUpView w = closeUp(a);
            float d = w.getResources().getDisplayMetrics().density;
            touch(w, w.getWidth() / 2f, w.getHeight() - 54 * d - 11 * d);   // the seam's +
            Thread.sleep(2500);
            shot(p, "4-back");
            onMain(() -> assertEquals("the voice is whole", "0:0-10000", places(a, "voice")));
            onMain(() -> assertEquals("the picture shows all of it again", "0:0-4500 4500:4500-10000", pictures(a)));
        }
    }

    /** Each picture-in-picture as "start:in-out", in order. */
    private static String pictures(FaditorEditorActivity a) {
        java.util.List<Clip> in = new java.util.ArrayList<>(timeline(a).getOverlayClips());
        in.sort(java.util.Comparator.comparingLong(Clip::getOverlayStartMs));
        StringBuilder b = new StringBuilder();
        for (Clip c : in) b.append(b.length() == 0 ? "" : " ").append(c.getOverlayStartMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs());
        return b.toString();
    }

    /** Ums, gaps: everything is marked first, a tap keeps one, one button cuts the rest, one Undo. */
    @Test public void umsAndGapsAreMarkedThenCut() throws Exception {
        FaditorProject p = new FaditorProject("p014-find");
        p.getTimeline().addAudioClip(voice(), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            seek(a, 1400);
            Thread.sleep(3000);
            tap("Ums, gaps");
            Thread.sleep(4000);
            shot(p, "1-marked");
            int[] n = new int[1];
            onMain(() -> n[0] = desk(a).focus().going().size());
            onMain(() -> { for (long[] g : desk(a).focus().going()) MotionEmu.log("P014 found " + g[0] + "-" + g[1]); });
            assertEquals("two gaps and one um", 3, n[0]);
            CloseUpView w = closeUp(a);
            touch(w, xAt(w, a, 200), w.getHeight() * 0.3f);   // the um
            Thread.sleep(500);
            shot(p, "2-kept-one");
            onMain(() -> assertEquals("the um stays", 2, desk(a).focus().going().size()));
            onMain(() -> find(a.getWindow().getDecorView(), "Cut 2").performClick());
            Thread.sleep(3000);
            shot(p, "3-cut");
            String[] got = new String[1];
            onMain(() -> got[0] = places(a, "voice"));
            assertEquals("three pieces: " + got[0], 3, got[0].split(" ").length);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("one Undo", "0:0-10000", places(a, "voice")));
        }
    }

    /** Tidy: the ends and the gaps are ticked, the ums are not; Do it is one cut and one Undo. */
    @Test public void tidyDoesWhatIsTicked() throws Exception {
        FaditorProject p = new FaditorProject("p014-tidy");
        NamedTranscript said = voice().getTranscripts().get(0);   // first: it writes the same file, 10 s long
        AudioClip v = sound("voice", "v", 0, 12_000, false);   // 2 s of quiet after the last word
        v.addTranscript(said);
        p.getTimeline().addAudioClip(v, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            Thread.sleep(3000);
            tap("Tidy");
            Thread.sleep(4000);
            shot(p, "1-tidy");
            onMain(() -> ((View) find(a.getWindow().getDecorView(), "Clean the voice").getParent().getParent()).performClick());   // off: this one is about the cuts
            Thread.sleep(300);
            tap("Do it");
            Thread.sleep(3000);
            shot(p, "2-tidied");
            String[] got = new String[1];
            onMain(() -> got[0] = places(a, "voice"));
            MotionEmu.log("P014 tidy " + got[0]);
            assertEquals("three pieces: " + got[0], 3, got[0].split(" ").length);
            assertTrue("the end is trimmed: " + got[0], Long.parseLong(got[0].substring(got[0].lastIndexOf('-') + 1)) < 10_500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> assertEquals("one Undo", "0:0-12000", places(a, "voice")));
        }
    }

    /** Tidy as it opens, with Clean the voice: the clean copy and the cuts together, and one Undo for both. */
    @Test public void tidyCleansTheVoiceToo() throws Exception {
        // The voice cleaner is an ARM library; the cloud emulator's translator stops the app on it (run of da41a70b2).
        org.junit.Assume.assumeFalse("needs a phone", android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        FaditorProject p = new FaditorProject("p014-tidy-clean");
        p.getTimeline().addAudioClip(voice(), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            Thread.sleep(3000);
            tap("Tidy");
            Thread.sleep(4000);
            tap("Do it");
            Thread.sleep(1500);
            shot(p, "1-cleaning");
            String[] got = {""};
            boolean[] clean = {false};
            long t0 = SystemClock.uptimeMillis();
            while (SystemClock.uptimeMillis() - t0 < 300_000 && got[0].split(" ").length < 3) {
                Thread.sleep(2000);
                onMain(() -> got[0] = places(a, "voice"));
            }
            Thread.sleep(2500);
            shot(p, "2-tidied");
            onMain(() -> {
                clean[0] = true;
                for (AudioClip c : timeline(a).getAudioClips()) clean[0] &= c.isBakedSource();
            });
            MotionEmu.log("P014 tidy clean " + got[0] + " after " + (SystemClock.uptimeMillis() - t0) + " ms, clean " + clean[0]);
            assertEquals("three pieces: " + got[0], 3, got[0].split(" ").length);
            assertTrue("every piece plays the clean copy", clean[0]);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2000);
            onMain(() -> {
                assertEquals("one Undo: the cuts", "0:0-10000", places(a, "voice"));
                assertFalse("and the cleaning", clip(a, "voice").isBakedSource());
            });
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(2000);
            onMain(() -> {
                assertEquals("Redo does both again", got[0], places(a, "voice"));
                assertTrue("clean again", clip(a, "voice").isBakedSource());
            });
            // A piece that comes back is clean too.
            CloseUpView w = closeUp(a);
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, (long) Integer.parseInt(got[0].split(" ")[1].split(":")[0])));
            Thread.sleep(800);
            touch(w, w.getWidth() / 2f, w.getHeight() - 65 * w.getResources().getDisplayMetrics().density);
            Thread.sleep(2500);
            shot(p, "3-one-back");
            onMain(() -> {
                assertEquals("two pieces", 2, places(a, "voice").split(" ").length);
                for (AudioClip c : timeline(a).getAudioClips()) assertTrue("clean", c.isBakedSource());
            });
        }
    }

    /** The transcript of a sound: speakers, ums, gaps; a sweep picks, Cut cuts, a tap on a cut word brings it back. */
    @Test public void theTranscriptReadsASoundAsSound() throws Exception {
        FaditorProject p = new FaditorProject("p014-words");
        AudioClip v = voice();
        v.getTranscript().setParagraphSpeaker(0, "Ann");
        p.getTimeline().addAudioClip(v, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            tap("Words");
            Thread.sleep(2500);
            shot(p, "1-words");
            TranscriptPanelView t = a.findViewById(R.id.transcript_view);
            onMain(() -> assertTrue("it reads as sound", t.inSoundMode()));
            float[] one = word(t, 5), two = word(t, 6);
            sweep(t, one[0], two[0], one[1]);
            Thread.sleep(600);
            shot(p, "2-swept");
            onMain(() -> assertTrue("two words are picked: " + desk(a).focus().from() + "-" + desk(a).focus().to(),
                    desk(a).focus().from() == 3470 && desk(a).focus().to() == 4430));
            onMain(() -> assertFalse("nothing is struck", t.getTranscript().words.get(5).struck));
            tap("Cut");
            Thread.sleep(3000);
            shot(p, "3-cut");
            onMain(() -> assertEquals("cut in two", 2, places(a, "voice").split(" ").length));
            one = word(t, 5);
            touch(t, one[0], one[1]);
            Thread.sleep(2500);
            shot(p, "4-back");
            onMain(() -> assertEquals("back", "0:0-10000", places(a, "voice")));
            onMain(() -> a.findViewById(R.id.transcript_clean).performClick());
            Thread.sleep(3000);
            shot(p, "5-found");
            onMain(() -> assertTrue("the transcript's own button marks them", desk(a).focus().finding()));
            seek(a, 4200);
            Thread.sleep(1200);
            shot(p, "6-word-lit");
            onMain(() -> assertEquals("the word under the playhead is lit", 6, t.getActiveIndex()));
            onMain(() -> {   // a paragraph parted: the name stays on every word, and it is one Undo
                a.findViewById(R.id.transcript_break).performClick();
                Transcript w = timeline(a).getAudioClips().get(0).getTranscript();
                assertEquals("two paragraphs", 2, com.fadcam.ui.faditor.transcript.TranscriptParagraphs.of(w).paragraphCount());
                for (String who : com.fadcam.ui.faditor.transcript.PeopleNames.each(w)) assertEquals("Ann", who);
                invoke(a, "performUndo", new Class<?>[0]);
            });
            Thread.sleep(800);
            onMain(() -> assertEquals("one Undo", 1, com.fadcam.ui.faditor.transcript.TranscriptParagraphs.of(timeline(a).getAudioClips().get(0).getTranscript()).paragraphCount()));
        }
    }

    /** Over a film the close-up opens with its button, see-through on the picture's foot, and Back closes it. */
    @Test public void overAFilmItOpensWithAButton() throws Exception {
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_p014_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 300);
        FaditorProject p = new FaditorProject("p014-film");
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 10_000));
        p.getTimeline().addAudioClip(voice(), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            onMain(() -> assertFalse("the picture is clear until it is asked for", desk(a).isShown()));
            choose(a, "voice");
            seek(a, 4000);
            Thread.sleep(1000);
            shot(p, "0-before");
            onMain(() -> a.findViewById(R.id.tool_close_up).performClick());
            Thread.sleep(3000);
            shot(p, "1-open");
            onMain(() -> assertTrue(desk(a).isShown()));
            CloseUpView w = closeUp(a);
            touch(w, xAt(w, a, 4200), w.getHeight() - 40 * w.getResources().getDisplayMetrics().density);   // a word
            Thread.sleep(500);
            shot(p, "2-word");
            onMain(() -> assertTrue("the word is picked", desk(a).focus().oneWord() >= 0));
            onMain(() -> a.getOnBackPressedDispatcher().onBackPressed());
            onMain(() -> assertFalse("Back lets go first", desk(a).focus().picked()));
            onMain(() -> a.getOnBackPressedDispatcher().onBackPressed());
            onMain(() -> assertFalse("then closes it", desk(a).isShown()));
        }
    }

    /** H2: Send just the sound: what each choice is, the last one remembered, and the file handed to the phone's share screen. */
    @Test public void sendingJustTheSound() throws Exception {
        FaditorProject p = new FaditorProject("p014-send");
        p.getTimeline().addAudioClip(voice(), false);
        MotionEmu.ins().getTargetContext().getSharedPreferences("studio_sound", 0).edit().remove("send_sound_as").commit();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            Thread.sleep(2500);
            tap("Send");
            Thread.sleep(1200);
            shot(p, "1-choices");
            pressSend(a, "MP3");
            pressSend(a, "Like a podcast");
            Thread.sleep(400);
            shot(p, "2-mp3-podcast");
            boolean phone = !android.os.Build.SUPPORTED_ABIS[0].startsWith("x86");
            if (!phone) {   // FFmpeg is an ARM library the cloud emulator cannot run; a plain M4A needs none
                pressSend(a, "M4A");
                pressSend(a, "As it is");
            }
            pressSend(a, "Send");
            for (int i = 0; i < 120 && toSend(a) != null; i++) Thread.sleep(500);
            assertEquals("the file was made", null, toSend(a));
            boolean[] asks = {false};
            for (int i = 0; i < 40 && !asks[0]; i++) {
                Thread.sleep(500);
                android.view.accessibility.AccessibilityNodeInfo top = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
                asks[0] = top != null && !MotionEmu.ins().getTargetContext().getPackageName().contentEquals(top.getPackageName());
            }
            Thread.sleep(1500);
            shot(p, "3-where-to");
            assertTrue("the phone's share screen is up", asks[0]);
            assertEquals(phone ? "mp3-podcast" : "m4a", MotionEmu.ins().getTargetContext().getSharedPreferences("studio_sound", 0).getString("send_sound_as", null));
            MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            Thread.sleep(1000);
        }
    }

    /** The file still being made, or null once it was handed on. */
    private static Object toSend(FaditorEditorActivity a) throws Exception {
        java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("soundToSend");
        f.setAccessible(true);
        return f.get(a);
    }

    private static void pressSend(FaditorEditorActivity a, String starts) {
        onMain(() -> {
            View panel = named(a.getWindow().getDecorView(), "SendPanel");
            View b = panel == null ? null : starts.equals("Send") ? ((ViewGroup) panel).getChildAt(((ViewGroup) panel).getChildCount() - 1) : find(panel, starts);
            assertTrue("there is " + starts, b != null);
            for (View v = b; v != panel; v = (View) v.getParent()) if (v.isClickable()) { assertTrue(v.performClick()); return; }
            throw new AssertionError(starts + " cannot be pressed");
        });
    }

    private static View named(View in, String name) {
        if (name.equals(in.getClass().getSimpleName())) return in;
        if (in instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
            View v = named(((ViewGroup) in).getChildAt(i), name);
            if (v != null) return v;
        }
        return null;
    }

    /** AUD-filmsound: Clean voice and Beats work on the selected film clip's own sound, not on the music under the playhead. */
    @Test public void theFilmsOwnSoundIsCleaned() throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "TEST_p014_own.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 300);
        FaditorProject p = new FaditorProject("p014-own-sound");
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 10_000));
        p.getTimeline().addAudioClip(sound("music", "m", 0, 10_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            seek(a, 4000);
            Thread.sleep(500);
            String[] was = new String[1];
            onMain(() -> {
                Clip c = timeline(a).getClip(0);
                was[0] = timeline(a).getAudioClips().get(0).getSourceUri().toString();
                // the cleaner itself needs a phone: its copy lies ready
                File f = new com.fadcam.ui.faditor.audio.BakedAudioCache(app).fileFor(
                        new com.fadcam.ui.faditor.project.ProjectStorage(app).projectDir(p.getId()),
                        new com.fadcam.ui.faditor.audio.BakedAudioCache.Request(c.getSourceUri(), 0, Math.max(1, c.getSourceDurationMs()),
                                com.fadcam.ui.faditor.audio.VoiceCleanChains.ALL));
                try {
                    java.nio.file.Files.copy(new File(Uri.parse(was[0]).getPath()).toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (java.io.IOException e) { throw new AssertionError(e); }
                a.findViewById(R.id.tool_fix_audio).performClick();
            });
            Thread.sleep(3000);
            shot(p, "1-cleaned");
            onMain(() -> {
                assertTrue("the film plays a cleaned copy", timeline(a).getClip(0).hasCleanSound());
                assertEquals("the music is left alone", was[0], timeline(a).getAudioClips().get(0).getSourceUri().toString());
            });
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1000);
            onMain(() -> assertFalse("one Undo", timeline(a).getClip(0).hasCleanSound()));
            choose(a, "music");
            Thread.sleep(500);
            onMain(() -> a.findViewById(R.id.tool_beats).performClick());
            Thread.sleep(1500);
            shot(p, "2-beats-of-the-music");
            // Joybot under the box never stands still, and closing the room waits for stillness: the box goes first
            MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            Thread.sleep(1000);
        }
    }

    /** Hunt 12-25: a sound that cannot be read says so instead of "Nothing to cut", and the next press reads it once it is back. */
    @Test public void aSoundThatCannotBeRead() throws Exception {
        FaditorProject p = new FaditorProject("p014-unread");
        AudioClip v = voice();
        p.getTimeline().addAudioClip(v, false);
        // there, but no sound in it (a file that is gone is asked for in a box of its own when the project opens)
        java.nio.file.Path file = new File(v.getSourceUri().getPath()).toPath();
        byte[] sound = java.nio.file.Files.readAllBytes(file);
        java.nio.file.Files.write(file, new byte[sound.length]);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            Thread.sleep(3000);
            tap("Ums, gaps");
            Thread.sleep(4000);
            shot(p, "1-unread");
            onMain(() -> assertTrue("it says it can't be read", find(a.getWindow().getDecorView(), "Can't read the sound") != null));
            onMain(() -> desk(a).focus().stopFinding());
            java.nio.file.Files.write(file, sound);
            Thread.sleep(500);
            tap("Ums, gaps");
            Thread.sleep(4000);
            shot(p, "2-back");
            int[] n = new int[1];
            onMain(() -> n[0] = desk(a).focus().going().size());
            assertEquals("two gaps and one um, once the file is back", 3, n[0]);
        }
    }

    /** Hunt 12-25: taking the sound out of a video leaves a whole file or none: a kind it can't hold, no sound, the clip deleted meanwhile. */
    @Test public void takingTheSoundOutLeavesNoHalfFiles() throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        File dir = new File(app.getFilesDir(), "faditor_audio");
        int before = count(dir);
        com.fadcam.ui.faditor.util.AudioExtractor x = new com.fadcam.ui.faditor.util.AudioExtractor(app);
        assertEquals("a WAV can't go in an M4A as it is", "failed", taken(x, voice().getSourceUri()));
        assertEquals("nothing is left of it", before, count(dir));
        assertEquals("a silent film has none", "failed", taken(x, Uri.fromFile(asset("bframes.mp4"))));
        assertEquals("nothing is left of that", before, count(dir));
        File film = asset("hum.mp4");      // 10 s, one tone
        String got = taken(x, Uri.fromFile(film));
        assertFalse("a film's sound comes out: " + got, "failed".equals(got));
        assertEquals("one file", before + 1, count(dir));
        assertTrue(new File(got).delete());
        FaditorProject p = new FaditorProject("p014-out");
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 10_000));
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 10_000));
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            seek(a, 2000);
            Thread.sleep(500);
            onMain(() -> {
                Clip c = (Clip) call(a, "getSelectedClip");
                invoke(a, "extractAudioFromCurrentClip", new Class<?>[0]);
                timeline(a).removeClip(timeline(a).indexOfClip(c));   // deleted while its sound is taken out
            });
            for (int i = 0; i < 40 && count(dir) == before; i++) Thread.sleep(100);
            assertEquals("its sound was being taken out", before + 1, count(dir));
            for (int i = 0; i < 90 && count(dir) > before; i++) Thread.sleep(1000);   // its wave is read first, slowly here
            assertEquals("and no file is left", before, count(dir));
            onMain(() -> assertEquals("no sound is added", 0, timeline(a).getAudioClips().size()));
        }
    }

    /** Edges 12-25: an MP3 whose bitrate changes comes in whole, and its gap is found where it is; an unreadable file is not added. */
    @Test public void anMp3ComesInExactly() throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("p014-mp3");
        p.getTimeline().addAudioClip(voice(), false);
        File mp3 = asset("talk-vbr.mp3");      // 40 s; quiet at 28-32
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        r.setDataSource(mp3.getPath());
        MotionEmu.log("P014 edges: the phone says the MP3 is " + r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms; it is 40000");
        r.release();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> invoke(a, "onAudioFilePicked", new Class<?>[]{Uri.class}, Uri.fromFile(mp3)));
            for (int i = 0; i < 60 && sounds(a) < 2; i++) Thread.sleep(250);
            assertEquals("it is added", 2, sounds(a));
            AudioClip c = timeline(a).getAudioClips().get(1);
            MotionEmu.log("P014 edges: in the project it is " + c.getSourceDurationMs() + " ms, " + c.getSourceUri().getLastPathSegment());
            assertEquals("its whole length", 40_000, c.getTrimmedDurationMs(), 120);
            assertTrue("a file of the project's own", c.getSourceUri().getPath().contains("/assets/") && c.getSourceUri().getPath().endsWith(".m4a"));
            java.util.List<long[]> keep = heard(app, c.getSourceUri(), c.getSourceDurationMs());
            assertEquals("one gap: " + told(keep), 2, keep.size());
            assertEquals("where it is: " + told(keep), 28_000, keep.get(0)[1], 250);
            assertEquals("where it is: " + told(keep), 32_000, keep.get(1)[0], 250);
            Thread.sleep(3000);
            shot(p, "1-in");
            // plays from the middle
            seek(a, 20_000);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(2500);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            File junk = new File(app.getCacheDir(), "TEST_p014_junk.mp3");
            java.nio.file.Files.write(junk.toPath(), new byte[5000]);
            int files = count(new File(new com.fadcam.ui.faditor.project.ProjectStorage(app).projectDir(p.getId()), "assets"));
            onMain(() -> invoke(a, "onAudioFilePicked", new Class<?>[]{Uri.class}, Uri.fromFile(junk)));
            Thread.sleep(1500);
            shot(p, "2-unreadable");
            onMain(() -> invoke(a, "insertAssetAtPlayhead", new Class<?>[]{com.fadcam.ui.faditor.assetbrowser.AssetItem.class},
                    new com.fadcam.ui.faditor.assetbrowser.AssetItem(Uri.fromFile(junk), "junk.mp3", com.fadcam.ui.faditor.assetbrowser.AssetItem.Type.AUDIO, "audio/mpeg")));
            Thread.sleep(1500);
            assertEquals("no five seconds of nothing", 2, sounds(a));
            assertEquals("and no copy of it stays", files, count(new File(new com.fadcam.ui.faditor.project.ProjectStorage(app).projectDir(p.getId()), "assets")));
        }
    }

    /** Edges 12-25: a click of a sound can be cut, and is said to be; one Undo. */
    @Test public void aVeryShortSound() throws Exception {
        FaditorProject p = new FaditorProject("p014-click");
        p.getTimeline().addAudioClip(sound("click", "v", 0, 40, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "click");
            Thread.sleep(2000);
            shot(p, "1-click");
            onMain(() -> desk(a).focus().pick(0, 40));
            Thread.sleep(500);
            pressBar(a, "Cut");
            for (int i = 0; i < 40 && sounds(a) > 0; i++) Thread.sleep(200);
            shot(p, "2-cut");
            assertEquals("gone", 0, sounds(a));
            onMain(() -> assertTrue("it says how much", find(a.getWindow().getDecorView(), "Cut 0.04 s") != null));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            assertEquals("0:0-40", placed(a, "click"));
        }
    }

    /** Edges 12-25: leaving while a cut still listens: Back calls it off, Home does it, an edit or closing calls it off; always said. */
    @Test public void leavingInTheMiddleOfACut() throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("p014-leaving");
        p.getTimeline().addAudioClip(voice(), false);
        p.getTimeline().addAudioClip(sound("other", "o", 0, 10_000, false), false);
        String whole = "0:0-10000", off = "Nothing was cut";
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            choose(a, "voice");
            seek(a, 4500);
            Thread.sleep(3000);
            // the other sound takes as long to listen to as the test likes
            java.util.List<com.fadcam.ui.faditor.util.SilenceDetector.Callback> held = new java.util.concurrent.CopyOnWriteArrayList<>();
            put(a, "silenceDetector", new com.fadcam.ui.faditor.util.SilenceDetector(app) {
                @Override public void detect(Uri uri, long in, long out, float s, Callback then) { held.add(then); }
            });
            java.util.List<long[]> talk = java.util.Arrays.asList(new long[]{0, 2000}, new long[]{3000, 6000}, new long[]{8000, 10_000});

            onMain(() -> desk(a).focus().pick(3500, 4400));
            pressBar(a, "Cut");
            Thread.sleep(500);
            assertEquals("it waits", 1, held.size());
            assertEquals(whole, placed(a, "voice"));
            onMain(a::onBackPressed);
            Thread.sleep(600);
            shot(p, "1-back");
            onMain(() -> assertTrue("Back calls it off and says so", find(a.getWindow().getDecorView(), off) != null && !a.isFinishing()));
            onMain(() -> held.remove(0).onError(new java.io.IOException("TEST")));   // not read, so the next press listens again
            Thread.sleep(500);
            assertEquals("nothing is cut later", whole, placed(a, "voice"));

            Thread.sleep(4000);
            onMain(() -> desk(a).focus().pick(3500, 4400));
            pressBar(a, "Cut");
            Thread.sleep(500);
            onMain(() -> {
                clip(a, "other").setOffsetMs(500);     // moved while it listens
                invoke(a, "syncTimelineOverlays", new Class<?>[0]);
                desk(a).look();
            });
            onMain(() -> held.remove(0).onError(new java.io.IOException("TEST")));
            Thread.sleep(600);
            shot(p, "2-changed");
            onMain(() -> assertTrue("a change calls it off and says so", find(a.getWindow().getDecorView(), off) != null));
            assertEquals(whole, placed(a, "voice"));
            onMain(() -> { clip(a, "other").setOffsetMs(0); desk(a).look(); });

            // a finger is sweeping when the phone rings: what is picked stays, nothing is cut
            CloseUpView w = closeUp(a);
            long t = SystemClock.uptimeMillis();
            finger(a, w, t, MotionEvent.ACTION_DOWN, xAt(w, a, 3520));
            Thread.sleep(700);
            finger(a, w, t, MotionEvent.ACTION_MOVE, xAt(w, a, 4350));
            Thread.sleep(200);
            sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            Thread.sleep(500);
            sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            Thread.sleep(1500);
            shot(p, "3-rang");
            onMain(() -> assertTrue("still picked", desk(a).focus().picked()));
            assertEquals(whole, placed(a, "voice"));

            onMain(() -> desk(a).focus().pick(3500, 4400));
            pressBar(a, "Cut");
            Thread.sleep(500);
            sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);      // Home, or a call that is taken
            onMain(() -> held.remove(0).onResult(talk, 2, 3000));
            Thread.sleep(1500);
            String cut = "0:0-3500 3500:4400-10000";
            assertEquals("Home: the cut is made", cut, placed(a, "voice"));
            assertEquals("in both", cut, placed(a, "other"));
            assertEquals("and saved, though nobody looks", cut, saved(app, p));
            sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            Thread.sleep(1000);
            shot(p, "4-home");
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(800);
            assertEquals("one Undo", whole, placed(a, "voice"));
        }
        assertEquals("closed: as it was left", whole, saved(app, p));
    }

    private static String saved(android.content.Context app, FaditorProject p) {
        com.fadcam.ui.faditor.project.ProjectStorage s = new com.fadcam.ui.faditor.project.ProjectStorage(app);
        StringBuilder b = new StringBuilder();
        for (AudioClip c : s.load(p.getId()).getTimeline().getAudioClips()) {
            if ("voice".equals(c.getLabel())) b.append(b.length() > 0 ? " " : "").append(c.getOffsetMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs());
        }
        return b.toString();
    }

    private static String placed(FaditorEditorActivity a, String label) {
        String[] s = new String[1];
        onMain(() -> s[0] = places(a, label));
        return s[0];
    }

    private static int sounds(FaditorEditorActivity a) {
        int[] n = new int[1];
        onMain(() -> n[0] = timeline(a).getAudioClips().size());
        return n[0];
    }

    /** A finger on the screen, through the editor's own door. */
    private static void finger(FaditorEditorActivity a, View v, long down, int act, float x) {
        onMain(() -> {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, at[0] + x, at[1] + v.getHeight() * 0.3f, 0);
            a.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    private static void put(Object o, String name, Object v) {
        onMain(() -> {
            try {
                java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField(name);
                f.setAccessible(true);
                f.set(o, v);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
    }

    private static java.util.List<long[]> heard(android.content.Context app, Uri u, long ms) throws Exception {
        java.util.concurrent.ArrayBlockingQueue<Object> got = new java.util.concurrent.ArrayBlockingQueue<>(1);
        com.fadcam.ui.faditor.util.SilenceDetector d = new com.fadcam.ui.faditor.util.SilenceDetector(app);
        d.detect(u, 0, ms, 0.35f, new com.fadcam.ui.faditor.util.SilenceDetector.Callback() {
            @Override public void onResult(java.util.List<long[]> keep, int gaps, long saved) { got.add(keep); }
            @Override public void onError(Exception e) { got.add(e); }
        });
        Object o = got.poll(60, java.util.concurrent.TimeUnit.SECONDS);
        d.shutdown();
        if (!(o instanceof java.util.List)) throw new AssertionError("not listened to: " + o);
        @SuppressWarnings("unchecked") java.util.List<long[]> keep = (java.util.List<long[]>) o;
        return keep;
    }

    private static String told(java.util.List<long[]> keep) {
        StringBuilder b = new StringBuilder();
        for (long[] k : keep) b.append(k[0]).append('-').append(k[1]).append(' ');
        return b.toString();
    }

    private static File asset(String name) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_p014_" + name);
        try (java.io.InputStream in = MotionEmu.ins().getContext().getAssets().open("clip/" + name)) {
            java.nio.file.Files.copy(in, f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return f;
    }

    private static int count(File dir) {
        String[] all = dir.list();
        return all == null ? 0 : all.length;
    }

    private static Object call(FaditorEditorActivity a, String name) {
        try {
            java.lang.reflect.Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
            m.setAccessible(true);
            return m.invoke(a);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    /** The file the sound went into, or "failed". */
    private static String taken(com.fadcam.ui.faditor.util.AudioExtractor x, Uri u) throws Exception {
        java.util.concurrent.ArrayBlockingQueue<String> got = new java.util.concurrent.ArrayBlockingQueue<>(1);
        x.extractAudio(u, new com.fadcam.ui.faditor.util.AudioExtractor.ExtractionCallback() {
            @Override public void onSuccess(File f, long ms) { got.add(ms > 9000 ? f.getPath() : "short: " + ms); }
            @Override public void onError(Exception e) { got.add("failed"); }
        });
        String s = got.poll(60, java.util.concurrent.TimeUnit.SECONDS);
        return s == null ? "no answer" : s;
    }

    // ── the pieces ───────────────────────────────────────────────────────────────────────────────────────────────

    private static AudioClip voice() throws Exception {
        AudioClip v = sound("voice", "v", 0, 10_000, false);
        Transcript t = new Transcript();
        String[] w = {"um", "this", "is", "it.", "We", "over", "the", "over", "the", "wide", "lake", "today", "Then", "right"};
        long[] at = {0, 600, 1000, 1500, 3000, 3500, 4000, 4500, 5000, 5300, 5600, 5850, 8100, 9000};
        long[] end = {400, 900, 1300, 1950, 3400, 3900, 4400, 4900, 5250, 5550, 5830, 6000, 8800, 9800};
        for (int i = 0; i < w.length; i++) t.words.add(new TranscriptWord(w[i], at[i], end[i]));
        v.addTranscript(new NamedTranscript("TEST", "test", t));
        return v;
    }

    private static SoundDesk desk(FaditorEditorActivity a) { return (SoundDesk) field(a, "soundDesk"); }

    private static CloseUpView closeUp(FaditorEditorActivity a) {
        return find(desk(a).closeUp(), CloseUpView.class);
    }

    private static void choose(FaditorEditorActivity a, String label) throws Exception {
        onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, label).getId()));
        Thread.sleep(500);
    }

    private static void seek(FaditorEditorActivity a, long ms) {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
    }

    private static float xAt(CloseUpView w, FaditorEditorActivity a, long ms) {
        long head = ((EditorTimelineView) field(a, "editorTimeline")).getPlayheadPositionMs();
        return w.getWidth() / 2f + (ms - head) / 1000f * DP_PER_S * w.getResources().getDisplayMetrics().density;
    }

    /** The middle of a word in the transcript. */
    private static float[] word(TranscriptPanelView t, int i) {
        float x = ((float[]) field(t, "wordX"))[i] + ((float[]) field(t, "wordW"))[i] / 2;
        float y = ((float[]) field(t, "wordY"))[i] + (Float) field(t, "lineHeight") / 2 - (Integer) field(t, "scrollY");
        return new float[]{x, y};
    }

    private static <T extends View> T find(View in, Class<T> kind) {
        if (kind.isInstance(in)) return kind.cast(in);
        if (in instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                T t = find(((ViewGroup) in).getChildAt(i), kind);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static View find(View in, String starts) {
        if (in instanceof android.widget.TextView && String.valueOf(((android.widget.TextView) in).getText()).startsWith(starts)) return in;
        if (in instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                View t = find(((ViewGroup) in).getChildAt(i), starts);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static void send(View v, long down, int act, float x, float y) {
        onMain(() -> {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, x, y, 0);
            v.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    private static void touch(View v, float x, float y) throws Exception {
        long t = SystemClock.uptimeMillis();
        send(v, t, MotionEvent.ACTION_DOWN, x, y);
        Thread.sleep(60);
        send(v, t, MotionEvent.ACTION_UP, x, y);
    }

    /** Hold, then slide across. */
    private static void sweep(View v, float x0, float x1, float y) throws Exception {
        long t = SystemClock.uptimeMillis();
        send(v, t, MotionEvent.ACTION_DOWN, x0, y);
        Thread.sleep(800);
        for (int i = 1; i <= 8; i++) {
            send(v, t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 8f, y);
            Thread.sleep(30);
        }
        send(v, t, MotionEvent.ACTION_UP, x1, y);
    }
}

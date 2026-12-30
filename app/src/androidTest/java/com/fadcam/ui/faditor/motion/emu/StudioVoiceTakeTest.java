package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.shot;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.system.Os;

import androidx.lifecycle.Lifecycle;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Recording a voice over a film in the real editor, used hard: the film's sound must not come back on the loudspeaker while
 * the microphone is open, a phone that fills up, the app killed half-way, several takes in a row, a take past the film's
 * end, a slideshow of photos, leaving the app. Nothing recorded may be lost, and one take is one Undo. Only what the editor
 * had before is called, so the class also runs on older code.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioVoiceTakeTest {
    private final Context app = MotionEmu.ins().getTargetContext();
    private final File full = new File(app.getFilesDir(), "TEST_full");

    @Before public void allow() {
        MotionEmu.ins().getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
    }

    @After public void room() { full.delete(); }

    /** On the loudspeaker everything stays silent the whole take: over cuts, a volume curve, a talking small picture, music. */
    @Test public void theFilmStaysSilentWhileTheMicrophoneIsOpen() throws Exception {
        FaditorProject p = new FaditorProject("take-silent");
        Clip one = clip(3000), curved = clip(3000), last = clip(3000), small = clip(8000);
        // a curve from 0.4 to 1
        curved.addOrUpdateVolumeKeyframe(0, 0.4f);
        curved.addOrUpdateVolumeKeyframe(2500, 1f);
        last.setAudioMuted(true);
        for (Clip c : new Clip[]{one, curved, last}) p.getTimeline().addClip(c);
        small.setOverlayAudioEnabled(true);
        small.setOverlayStartMs(2000);
        small.setLayerId("video-TEST");
        p.getTimeline().addOverlayClip(small);
        p.getTimeline().addAudioClip(sound("music", "m", 1500, 9000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(6000);
            press(a);
            Thread.sleep(400);
            Map<String, Float> loud = new LinkedHashMap<>();
            long till = SystemClock.uptimeMillis() + 8000;
            while (SystemClock.uptimeMillis() < till) {
                onMain(() -> loudest(a, loud));
                Thread.sleep(40);
            }
            long[] at = new long[1];
            onMain(() -> at[0] = head(a));
            shot(p, "1-recording");
            press(a);
            Thread.sleep(1200);
            MotionEmu.log("TAKE silent: loudest " + loud + ", film at " + at[0]);
            assertTrue("the film ran along: " + at[0], at[0] > 5000);
            for (Map.Entry<String, Float> e : loud.entrySet()) assertEquals(e.getKey() + " was let through while recording", 0f, e.getValue(), 0.001f);
            onMain(() -> assertEquals("the take is there", 2, timeline(a).getAudioClips().size()));
            // and it all sounds again afterwards
            seek(a, 500);
            Thread.sleep(600);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            Map<String, Float> after = new LinkedHashMap<>();
            till = SystemClock.uptimeMillis() + 4000;
            while (SystemClock.uptimeMillis() < till) {
                onMain(() -> loudest(a, after));
                Thread.sleep(40);
            }
            MotionEmu.log("TAKE silent: afterwards " + after);
            assertTrue("the film is heard again " + after, after.getOrDefault("film", 0f) > 0.3f);
            assertTrue("the music is heard again " + after, after.getOrDefault("sound 0", 0f) > 0.3f);
        }
    }

    /** The phone fills up in the middle: the take ends by itself, is kept, and is there after the project is opened again. */
    @Test public void aPhoneThatFillsUp() throws Exception {
        FaditorProject p = film("take-full", 10_000);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            press(a);
            Thread.sleep(3000);
            fill(100L << 10);
            Thread.sleep(2500);
            boolean[] still = new boolean[1];
            onMain(() -> still[0] = recording(a));
            onMain(() -> { if (recording(a)) stop(a); });
            Thread.sleep(1500);
            int[] n = new int[1];
            onMain(() -> n[0] = timeline(a).getAudioClips().size());
            full.delete();
            shot(p, "1-full");   // a picture needs room itself
            MotionEmu.log("TAKE full: still recording " + still[0] + ", takes " + n[0]);
            assertFalse("it stops by itself instead of running on and writing nothing", still[0]);
            assertEquals("what was said until then is kept", 1, n[0]);
        }
        full.delete();
        try (ActivityScenario<FaditorEditorActivity> sc = again(p.getId())) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            onMain(() -> {
                assertEquals("it is there once when the project is opened again", 1, timeline(a).getAudioClips().size());
                long ms = timeline(a).getAudioClips().get(0).getSourceDurationMs();
                assertTrue("all of it: " + ms, ms > 2500);
            });
        }
    }

    /** No room to begin with: it says so before a word is spoken, and the film keeps its sound. */
    @Test public void aFullPhoneIsToldBeforehand() throws Exception {
        FaditorProject p = film("take-no-room", 10_000);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            fill(8L << 20);
            press(a);
            Thread.sleep(1200);
            shot(p, "1-said");
            boolean[] on = new boolean[1];
            onMain(() -> on[0] = recording(a));
            onMain(() -> { if (recording(a)) stop(a); });
            full.delete();
            assertFalse("it does not begin what it cannot keep", on[0]);
            onMain(() -> a.findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(1500);
            Map<String, Float> loud = new LinkedHashMap<>();
            onMain(() -> loudest(a, loud));
            assertTrue("the film is not left silent " + loud, loud.getOrDefault("film", 0f) > 0.3f);
        }
    }

    /** Killed in the middle of a take over a film: opening the project brings the take back, at its place, as one Undo. */
    @Test public void killedInTheMiddle() throws Exception {
        FaditorProject p = film("take-killed", 10_000);
        killed(open(p), p, 2000);
    }

    /** The same in a project that began with Record and has nothing else in it yet. */
    @Test public void killedInTheVeryFirstTake() throws Exception {
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true));
        killed(sc, new FaditorProject("take-killed-first"), 0);
    }

    private void killed(ActivityScenario<FaditorEditorActivity> first, FaditorProject shots, long at) throws Exception {
        if (!onEmulator()) first.close();
        emulatorOnly();
        File keep = new File(app.getCacheDir(), "TEST_killed"), sounds = new File(app.getFilesDir(), "faditor_audio"), dir;
        wipe(keep);
        String[] is = new String[1];
        try (ActivityScenario<FaditorEditorActivity> sc = first) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            if (at > 0) seek(a, at);
            Thread.sleep(500);
            onMain(() -> is[0] = ((FaditorProject) StudioSoundOnlyTest.field(a, "project")).getId());
            dir = new ProjectStorage(app).projectDir(is[0]);
            press(a);
            Thread.sleep(3500);
            onMain(() -> assertTrue("it records", recording(a)));
            copy(sounds, new File(keep, "sounds"));      // the disk as a kill leaves it
            copy(dir, new File(keep, "project"));
            press(a);
            Thread.sleep(800);
        }
        wipe(sounds);
        wipe(dir);
        copy(new File(keep, "sounds"), sounds);
        copy(new File(keep, "project"), dir);
        try (ActivityScenario<FaditorEditorActivity> sc = again(is[0])) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(2500);
            shot(shots, "1-back");
            Thread.sleep(3500);
            onMain(() -> {
                assertEquals("the take is back", 1, timeline(a).getAudioClips().size());
                AudioClip c = timeline(a).getAudioClips().get(0);
                MotionEmu.log("TAKE killed: at " + c.getOffsetMs() + " in " + c.getInPointMs() + " long " + c.getSourceDurationMs());
                assertTrue("all but its last moment: " + c.getSourceDurationMs(), c.getSourceDurationMs() > 2800);
                assertTrue("where it was spoken: " + c.getOffsetMs(), Math.abs(c.getOffsetMs() - at) < 2000);
                assertFalse("its length is told", "00:00".contentEquals(((android.widget.TextView) peek(a, "timeTotal")).getText()));
                invoke(a, "performUndo", new Class<?>[0]);
                assertEquals("one Undo", 0, timeline(a).getAudioClips().size());
            });
            Thread.sleep(1500);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = again(is[0])) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            onMain(() -> assertEquals("and what was undone does not come back a second time", 0, timeline(a).getAudioClips().size()));
        }
    }

    /** Three takes in a row over music: each at its place on a lane where it is heard, each one Undo, and Stop answers at once. */
    @Test public void takesInARow() throws Exception {
        FaditorProject p = film("take-row", 12_000);
        p.getTimeline().addAudioClip(sound("music", "m", 0, 10_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            long[] slowest = new long[1];
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                long[] from = new long[1];
                onMain(() -> from[0] = head(a));
                press(a);
                long began = SystemClock.uptimeMillis();
                Thread.sleep(2500);
                long[] stop = new long[2];
                onMain(() -> {
                    long t = SystemClock.uptimeMillis();
                    stop[1] = t - began;
                    stop(a);
                    stop[0] = SystemClock.uptimeMillis() - t;
                });
                slowest[0] = Math.max(slowest[0], stop[0]);
                Thread.sleep(1500);
                int want = i + 2;
                onMain(() -> {
                    assertEquals(want, timeline(a).getAudioClips().size());
                    AudioClip c = newest(a);
                    said.append(" [from ").append(from[0]).append(": at ").append(c.getOffsetMs()).append(" in ").append(c.getInPointMs()).append(" of ")
                            .append(c.getSourceDurationMs()).append(", lasted ").append(stop[1]).append(", head ").append(head(a)).append(", stop ").append(stop[0]).append(']');
                    MotionEmu.log("TAKE row:" + said);
                    assertTrue("nothing of the end is cut off: " + c.getSourceDurationMs() + " of " + stop[1], c.getSourceDurationMs() > stop[1] - 250);
                    assertTrue("at its place: " + said, c.getOffsetMs() - from[0] < 60 && from[0] - c.getOffsetMs() < 2500);   // this microphone beeps from the start: kept, that much earlier
                    for (AudioClip o : timeline(a).getAudioClips()) {
                        if (o == c || c.getLayerId() == null || !c.getLayerId().equals(o.getLayerId())) continue;
                        assertTrue("two takes never lie on each other", o.getEndOnTimelineMs() <= c.getOffsetMs() || c.getEndOnTimelineMs() <= o.getOffsetMs());
                    }
                });
            }
            shot(p, "1-three");
            for (int left = 3; left >= 1; left--) {
                int want = left;
                onMain(() -> {
                    invoke(a, "performUndo", new Class<?>[0]);
                    assertEquals("one take, one Undo", want, timeline(a).getAudioClips().size());
                });
                Thread.sleep(700);
            }
            onMain(() -> {
                invoke(a, "performRedo", new Class<?>[0]);
                assertEquals("and Redo brings it back", 2, timeline(a).getAudioClips().size());
            });
            Thread.sleep(700);
            assertTrue("Stop answers at once: " + slowest[0] + " ms", slowest[0] < 600);
        }
    }

    /** A take that runs past the film's end is whole; the next one follows it, and the film does not start over from the front. */
    @Test public void pastTheFilmsEnd() throws Exception {
        FaditorProject p = film("take-past", 4000);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            seek(a, 2500);
            Thread.sleep(500);
            press(a);
            Thread.sleep(5000);
            shot(p, "1-past");
            press(a);
            Thread.sleep(1500);
            long[] end = new long[2];
            onMain(() -> { end[0] = newest(a).getEndOnTimelineMs(); end[1] = head(a); });
            shot(p, "2-stopped");
            MotionEmu.log("TAKE past: ends at " + end[0] + ", the playhead at " + end[1]);
            assertTrue("past the film's end at 4000: " + end[0], end[0] > 4300);   // a slow emulator starts the film seconds after the voice
            onMain(() -> assertTrue("whole: " + newest(a).getSourceDurationMs(), newest(a).getSourceDurationMs() > 4800));
            assertTrue("the playhead stands where the voice ended: " + end[1] + " of " + end[0], Math.abs(end[1] - end[0]) < 400);
            press(a);
            Thread.sleep(1500);
            long[] during = new long[1];
            onMain(() -> during[0] = head(a));
            Thread.sleep(1000);
            press(a);
            Thread.sleep(1500);
            shot(p, "3-second");
            onMain(() -> {
                MotionEmu.log("TAKE past: the second at " + newest(a).getOffsetMs() + ", the playhead was at " + during[0]);
                assertTrue("the second follows the first: " + newest(a).getOffsetMs(), Math.abs(newest(a).getOffsetMs() - end[0]) < 500);
                assertTrue("the film did not start over: " + during[0], during[0] > 3500);
            });
        }
    }

    /** Talking over a slideshow: the photos go by while it records, as they do when it plays. */
    @Test public void overPhotos() throws Exception {
        FaditorProject p = new FaditorProject("take-photos");
        for (int i = 0; i < 3; i++) {
            File f = new File(app.getCacheDir(), "TEST_take_" + i + ".png");
            Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
            b.eraseColor(new int[]{0xFF884422, 0xFF228844, 0xFF224488}[i]);
            MotionEmu.save(b, f);
            Clip c = new Clip(Uri.fromFile(f), 3000);
            c.setImageClip(true);
            c.setOutPointMs(3000);
            p.getTimeline().addClip(c);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            press(a);
            Thread.sleep(5000);
            long[] at = new long[1];
            onMain(() -> at[0] = head(a));
            shot(p, "1-recording");
            press(a);
            Thread.sleep(1500);
            MotionEmu.log("TAKE photos: at " + at[0]);
            assertTrue("the photos went by: " + at[0], at[0] > 3300);
            boolean[] on = new boolean[1];
            onMain(() -> on[0] = (Boolean) call(a, "puppetTransportRolling"));
            assertFalse("and they stop with it", on[0]);
        }
    }

    /** What is said lies where the film was when it was said, however long the film took to start. */
    @Test public void inStepWithTheFilm() throws Exception {
        FaditorProject p = film("take-step", 12_000);
        p.getTimeline().addAudioClip(sound("music", "m", 0, 10_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            for (long from : new long[]{3000, 0}) {
                seek(a, from);
                Thread.sleep(800);
                press(a);
                Thread.sleep(5500);
                List<Long> lag = new ArrayList<>();
                for (int i = 0; i < 20; i++) {   // the recording's own time less the film's
                    onMain(() -> lag.add(saidMs(a) - (head(a) - from)));
                    Thread.sleep(50);
                }
                java.util.Collections.sort(lag);
                press(a);
                Thread.sleep(1500);
                onMain(() -> {
                    AudioClip c = newest(a);
                    long put = c.getInPointMs() + from - c.getOffsetMs();   // how much earlier the clip puts the voice
                    MotionEmu.log("TAKE step: from " + from + " the film came " + lag.get(10) + " ms after the voice (" + lag.get(0) + " to " + lag.get(19)
                            + "); the clip lies at " + c.getOffsetMs() + " in " + c.getInPointMs());
                    // Something heard before the film moved is never cut: if it would lie before the film's beginning, the take begins there whole.
                    boolean whole = c.getOffsetMs() == 0 && c.getInPointMs() == 0 && lag.get(10) > from;
                    assertTrue("the voice is " + (lag.get(10) - put) + " ms late against the film", whole || Math.abs(lag.get(10) - put) <= 150);
                });
            }
        }
    }

    /** Leaving the app in the middle (a call that covers it, Home): the take ends, is kept and saved. */
    @Test public void leavingTheApp() throws Exception {
        FaditorProject p = film("take-left", 10_000);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            press(a);
            Thread.sleep(3000);
            sc.moveToState(Lifecycle.State.CREATED);
            Thread.sleep(1500);
            FaditorProject saved = new ProjectStorage(app).load(p.getId());
            assertEquals("saved with the take in it", 1, saved.getTimeline().getAudioClips().size());
            sc.moveToState(Lifecycle.State.RESUMED);
            Thread.sleep(2500);
            FaditorEditorActivity b = activity(sc);
            shot(p, "1-back");
            onMain(() -> {
                assertFalse(recording(b));
                assertEquals(1, timeline(b).getAudioClips().size());
            });
        }
    }

    // ── the pieces ───────────────────────────────────────────────────────────────────────────────────────────────

    private Clip clip(long ms) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_take_film.mp4");
        if (!f.exists()) MotionFootageTransitionTest.film(f, 640, 360, 360);
        Clip c = new Clip(Uri.fromFile(f), 12_000);
        c.setOutPointMs(ms);
        return c;
    }

    private FaditorProject film(String name, long ms) throws Exception {
        FaditorProject p = new FaditorProject(name);
        p.getTimeline().addClip(clip(ms));
        return p;
    }

    private ActivityScenario<FaditorEditorActivity> again(String id) {
        return ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id));
    }

    /** The microphone button, as a finger presses it: begins or stops. */
    private static void press(FaditorEditorActivity a) { onMain(() -> a.findViewById(R.id.btn_voiceover).performClick()); }

    private static void stop(FaditorEditorActivity a) { invoke(a, "stopVoiceoverRecording", new Class<?>[0]); }

    private static boolean recording(FaditorEditorActivity a) { return (Boolean) call(a, "recordingVoice"); }

    private static Object call(FaditorEditorActivity a, String name) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
            m.setAccessible(true);
            return m.invoke(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    private static void seek(FaditorEditorActivity a, long ms) {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
    }

    private static long head(FaditorEditorActivity a) { return ((EditorTimelineView) peek(a, "editorTimeline")).getPlayheadPositionMs(); }

    private static long recordedMs(FaditorEditorActivity a) {
        Object r = peek(a, "voiceoverRecorder");   // older code
        return ((com.fadcam.ui.faditor.audio.VoiceoverRecorder) (r != null ? r : peek(peek(a, "voiceTake"), "recorder"))).getDurationMs();
    }

    /**
     * How much has been said by now, by the microphone's own count at this moment. The file is always a little behind it
     * (what is still on its way through the phone), so counting the file makes every take look 70 to 150 ms early.
     */
    private static long saidMs(FaditorEditorActivity a) {
        android.media.AudioRecord mic = (android.media.AudioRecord) peek(peek(peek(a, "voiceTake"), "recorder"), "audioRecord");
        android.media.AudioTimestamp t = new android.media.AudioTimestamp();
        if (mic == null || mic.getTimestamp(t, android.media.AudioTimestamp.TIMEBASE_MONOTONIC) != android.media.AudioRecord.SUCCESS) return recordedMs(a);
        long said = t.framePosition * 1000L / mic.getSampleRate() + (System.nanoTime() - t.nanoTime) / 1_000_000L, onFile = recordedMs(a);
        assertTrue("the file is " + (said - onFile) + " ms behind the microphone", said >= onFile - 60 && said - onFile < 500);
        return said;
    }

    private static AudioClip newest(FaditorEditorActivity a) {
        AudioClip best = null;
        for (AudioClip c : timeline(a).getAudioClips()) {
            String f = c.getSourceUri().getLastPathSegment();
            if (f != null && f.startsWith("voiceover_") && (best == null || f.compareTo(best.getSourceUri().getLastPathSegment()) > 0)) best = c;
        }
        if (best == null) throw new AssertionError("no take");
        return best;
    }

    /** The loudest each player has been set so far, only while it plays. */
    private static void loudest(FaditorEditorActivity a, Map<String, Float> to) {
        Object pm = peek(a, "playerManager");
        note(to, "film", peek(pm, "player"));
        note(to, "film", peek(peek(pm, "gaplessEngine"), "player"));
        List<?> sounds = (List<?>) peek(a, "audioPlayers");
        for (int i = 0; sounds != null && i < sounds.size(); i++) note(to, "sound " + i, peek(sounds.get(i), "player"));
        note(to, "small picture", peek(peek(a, "overlayVideoLayer"), "player"));
        Object gates = peek(peek(a, "liveLanes"), "gates");
        if (gates instanceof Map) for (Object g : ((Map<?, ?>) gates).values()) to.merge("lanes", (Float) g, Math::max);
    }

    private static void note(Map<String, Float> to, String who, Object player) {
        if (!(player instanceof ExoPlayer) || !((ExoPlayer) player).getPlayWhenReady()) return;
        to.merge(who, ((ExoPlayer) player).getVolume(), Math::max);
    }

    private static Object peek(Object o, String name) {
        if (o == null) return null;
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                // its parent, then
            } catch (IllegalAccessException e) {
                return null;
            }
        }
        return null;
    }

    private static boolean onEmulator() { return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"); }

    /** Nobody's phone is filled up, and nobody's sounds are taken away and put back. */
    private static void emulatorOnly() { org.junit.Assume.assumeTrue("SKIPPED: emulators only", onEmulator()); }

    /** Fills the phone until only {@code left} bytes are free. */
    private void fill(long left) throws Exception {
        emulatorOnly();
        try (RandomAccessFile f = new RandomAccessFile(full, "rw")) {
            for (int i = 0; i < 6; i++) {
                long more = app.getFilesDir().getUsableSpace() - left;
                if (more <= 4096) break;
                try {
                    Os.posix_fallocate(f.getFD(), f.length(), more);
                } catch (android.system.ErrnoException e) {
                    left += 64 << 10;
                }
            }
        }
        MotionEmu.log("TAKE filled: " + app.getFilesDir().getUsableSpace() / 1024 + " KB free");
    }

    private static void copy(File from, File to) throws IOException {
        if (from.isDirectory()) {
            to.mkdirs();
            for (File f : from.listFiles()) copy(f, new File(to, f.getName()));
        } else if (from.exists()) {
            Files.copy(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) wipe(x);
        f.delete();
    }
}

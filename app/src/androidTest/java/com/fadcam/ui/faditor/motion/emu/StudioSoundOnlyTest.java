package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.audio.QuietTogether;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * W1-P014a, b, d and e, in the real editor, on a project of sounds (one with film): a 10 s TEST voice (it speaks at 0-2,
 * 3-6 and 8-10 s), through the editor's own methods and its own Undo. Only what the editor had before the fixes is
 * called, so the same class runs on the older code, where each of the four fails.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSoundOnlyTest {
    private static final int RATE = 44100;
    private static final List<long[]> KEEP =
            Arrays.asList(new long[]{0, 2000}, new long[]{3000, 6000}, new long[]{8000, 10_000});

    /** Cutting the gaps closes the voice up by 3 s: the clip after it, another lane's sound and a title come along. */
    @Test public void cuttingGapsKeepsEveryLaneInStep() throws Exception {
        FaditorProject p = new FaditorProject("p014a-gaps");
        AudioClip voice = sound("voice", "v", 0, 10_000, false);
        AudioClip next = sound("next", "v", 10_000, 2000, false);
        AudioClip guest = sound("guest", "g", 8500, 1000, false);
        for (AudioClip a : new AudioClip[]{voice, next, guest}) p.getTimeline().addAudioClip(a, false);
        TextOverlayItem t = new TextOverlayItem("TEST title", 0xFFFFFFFF, 0.5f, 0.3f, 0.06f, 0f);
        t.setTimeRange(8000, 9000);
        p.getTimeline().addTextOverlay(t);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            assertStarts(a, "as opened", 10_000, 8500, 8000);
            onMain(() -> {
                AudioClip v = clip(a, "voice");
                cut(a, v, QuietTogether.plan(v, KEEP, new java.util.HashMap<>()));
            });
            Thread.sleep(1200);
            shot(p, "1-cut");
            assertStarts(a, "after the cut, 3 s earlier", 7000, 5500, 5000);
            Thread.sleep(1500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2000);
            assertStarts(a, "one Undo puts all back", 10_000, 8500, 8000);
            assertEquals("the voice is one clip again", 10_000L, clip(a, "voice").getTrimmedDurationMs());
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(2000);
            assertStarts(a, "Redo cuts and moves again", 7000, 5500, 5000);
        }
    }

    /**
     * W1-P014f: a second microphone runs across the gaps, with music under both. The editor listens for itself: the two
     * microphones are cut at the same places and stay in step, the music is left whole, and one Undo puts all back.
     */
    @Test public void aSecondMicrophoneIsCutInStep() throws Exception {
        FaditorProject p = new FaditorProject("p014f-two-mics");
        p.getTimeline().addAudioClip(sound("voice", "v", 1000, 10_000, false), false);
        p.getTimeline().addAudioClip(sound("mic", "g", 1000, 10_000, false), false);
        p.getTimeline().addAudioClip(sound("music", "m", 0, 14_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> invoke(a, "showAudioCleanDialog", new Class<?>[]{AudioClip.class}, clip(a, "voice")));
            Thread.sleep(5000);
            shot(p, "1-asked");
            tap("Cut gaps");
            Thread.sleep(3000);
            shot(p, "2-cut");
            String[] v = new String[1], m = new String[1];
            int[] music = new int[1];
            Runnable read = () -> {
                v[0] = places(a, "voice");
                m[0] = places(a, "mic");
                music[0] = places(a, "music").split(" ").length;
            };
            onMain(read);
            MotionEmu.log("P014f voice " + v[0] + " | mic " + m[0] + " | music clips " + music[0]);
            assertEquals("the voice is in three pieces: " + v[0], 3, v[0].split(" ").length);
            assertEquals("the second microphone is cut at the same places", v[0], m[0]);
            assertEquals("the music is whole", 1, music[0]);
            Thread.sleep(1500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(read);
            assertEquals("one Undo puts the voice back", "1000:0-10000", v[0]);
            assertEquals("and the microphone", "1000:0-10000", m[0]);
        }
    }

    /**
     * W1-P014i: the same gaps cut out of a FILM clip, with a second clip after it, a microphone that ran beside the
     * camera, music, and a title over the last words. The microphone is cut with the film and the title goes with its
     * words; one Undo puts all back, Redo cuts again.
     */
    @Test public void cuttingAFilmsGapsKeepsEveryLaneInStep() throws Exception {
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_p014_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 300);
        FaditorProject p = new FaditorProject("p014i-film");
        Timeline tl = p.getTimeline();
        tl.addClip(new com.fadcam.ui.faditor.model.Clip(Uri.fromFile(film), 10_000));
        com.fadcam.ui.faditor.model.Clip second = new com.fadcam.ui.faditor.model.Clip(Uri.fromFile(film), 10_000);
        second.setOutPointMs(4000);
        tl.addClip(second);
        tl.addAudioClip(sound("mic", "g", 0, 10_000, false), false);
        tl.addAudioClip(sound("music", "m", 0, 14_000, true), false);
        TextOverlayItem t = new TextOverlayItem("TEST title", 0xFFFFFFFF, 0.5f, 0.3f, 0.06f, 0f);
        t.setTimeRange(8200, 9200);
        tl.addTextOverlay(t);
        tl.attachOverlayToHostUnderStart(t);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(5000);
            String[] got = new String[1];
            Runnable read = () -> {
                Timeline now = timeline(a);
                StringBuilder b = new StringBuilder("film");
                for (int i = 0; i < now.getClipCount(); i++) {
                    b.append(' ').append(now.getClipStartMs(i)).append(':').append(now.getClip(i).getInPointMs())
                            .append('-').append(now.getClip(i).getOutPointMs());
                }
                got[0] = b + " | mic " + places(a, "mic") + " | music " + places(a, "music") + " | title "
                        + now.getTextOverlays().get(0).getStartMs();
            };
            onMain(read);
            String was = got[0];
            onMain(() -> {
                invoke(a, "selectSegment", new Class<?>[]{int.class}, 0);
                timeline(a).getClip(0).setSilenceCandidates(new java.util.ArrayList<>(
                        Arrays.asList(new long[]{2000, 3000}, new long[]{6000, 8000})));
                invoke(a, "removeDetectedGaps", new Class<?>[0]);
            });
            Thread.sleep(5000);
            shot(p, "1-cut");
            onMain(read);
            String cut = got[0];
            MotionEmu.log("P014i as opened: " + was);
            MotionEmu.log("P014i cut: " + cut);
            // the gaps are a little shorter than the film's own: the microphone keeps the ends of its words
            String[] f = cut.substring(5, cut.indexOf(" | mic")).split(" ");
            assertEquals("the film is in three pieces, then the next clip, then the black under the end of the music: " + cut, 5, f.length);
            assertEquals("the microphone is cut at the same places", f[0] + " " + f[1] + " " + f[2],
                    cut.substring(cut.indexOf("mic ") + 4, cut.indexOf(" | music")));
            long next = Long.parseLong(f[3].substring(0, f[3].indexOf(':'))), saved = 10_000 - next;
            assertTrue("about 2 s went, and the next clip closed up: " + cut, saved > 1500 && saved <= 3000);
            assertTrue("the music is whole: " + cut, cut.contains("music 0:0-14000 "));
            assertTrue("the title goes with its words: " + cut, cut.endsWith("title " + (8200 - saved)));
            Thread.sleep(1500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2500);
            onMain(read);
            assertEquals("one Undo puts all back", was, got[0]);
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(2500);
            onMain(read);
            shot(p, "2-redone");
            assertEquals("Redo cuts again", cut, got[0]);
        }
    }

    /** W1-P014g: the ums are marked first; only "um" and the "like" between commas are, and they go in one Undo. */
    @Test public void umsAreShownBeforeTheyGo() throws Exception {
        FaditorProject p = new FaditorProject("p014g-ums");
        AudioClip voice = sound("voice", "v", 0, 10_000, false);
        voice.addTranscript(new NamedTranscript("TEST", "test", talk("um I like kites and it was, like, a very very good day")));
        p.getTimeline().addAudioClip(voice, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, "voice").getId()));
            Thread.sleep(500);
            onMain(() -> invoke(a, "openTranscriptPanel", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(() -> a.findViewById(R.id.transcript_clean).performClick());
            Thread.sleep(1500);
            shot(p, "1-shown");
            String[] gone = new String[1];
            Runnable read = () -> gone[0] = places(a, "voice");
            onMain(read);
            assertEquals("nothing goes before it is agreed", "0:0-10000", gone[0]);
            // "um" is at 0 to 0.6 s, "like," at 4.9 to 5.5 s; "I like" and "very very" are not marked to go.
            onMain(() -> {
                com.fadcam.ui.faditor.sound.SoundFocus f = ((com.fadcam.ui.faditor.sound.SoundDesk) field(a, "soundDesk")).focus();
                f.show(com.fadcam.ui.faditor.sound.SoundMarks.Kind.GAP, false);   // this one is about the words
                List<long[]> going = f.going();
                assertEquals("the um and the like between commas", 2, going.size());
                assertTrue("the um", going.get(0)[0] == 0 && going.get(0)[1] <= 700);
                assertTrue("the like", going.get(1)[0] >= 4800 && going.get(1)[1] <= 5600);
            });
            tap("Cut 2");
            Thread.sleep(2500);
            shot(p, "2-taken-out");
            onMain(read);
            assertEquals("two pieces are left: " + gone[0], 2, gone[0].split(" ").length);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            onMain(read);
            assertEquals("one Undo", "0:0-10000", gone[0]);
        }
    }

    /** A voice cut in three with its pieces set apart: the music goes down under each. */
    @Test public void musicDucksUnderEveryPieceOfTheVoice() throws Exception {
        FaditorProject p = new FaditorProject("p014b-duck");
        long[] at = {1000, 10_000, 20_000};
        for (int i = 0; i < 3; i++) {
            AudioClip v = sound("voice" + i, "v", at[i], 10_000, false);
            v.setInPointMs(KEEP.get(i)[0]);
            v.setOutPointMs(Math.min(10_000, KEEP.get(i)[1] + (i < 2 ? 900 : 0)));   // a breath after the words
            p.getTimeline().addAudioClip(v, false);
        }
        p.getTimeline().addAudioClip(sound("music", "m", 0, 30_000, true), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(8000);
            // Twice, as a person would: the first ask may only start the reading of the sounds.
            for (int i = 0; i < 2; i++) {
                onMain(() -> invoke(a, "applyDuck", new Class<?>[]{Track.class, Track.class}, lane(a, "music"), lane(a, "voice0")));
                Thread.sleep(8000);
            }
            shot(p, "1-ducked");
            float[] g = new float[5];
            onMain(() -> {
                AudioClip m = clip(a, "music");
                g[0] = m.gainAtClipMs(2000);      // under piece 1 (1-3 s)
                g[1] = m.gainAtClipMs(11_500);    // under piece 2 (10-13 s)
                g[2] = m.gainAtClipMs(21_000);    // under piece 3 (20-22 s)
                g[3] = m.gainAtClipMs(6500);      // between 1 and 2
                g[4] = m.gainAtClipMs(17_000);    // between 2 and 3
            });
            String line = "music under the pieces " + g[0] + ", " + g[1] + ", " + g[2] + "; between them " + g[3] + ", " + g[4];
            MotionEmu.log("P014b " + line);
            assertTrue("down under every piece: " + line, g[0] < 0.35f && g[1] < 0.35f && g[2] < 0.35f);
            assertTrue("and up between them: " + line, g[3] > 0.9f && g[4] > 0.9f);
        }
    }

    /** The words of a sound can be seen with no film, above the play button, and closing them gives the room back. */
    @Test public void theTranscriptShowsWithNoFilm() throws Exception {
        FaditorProject p = new FaditorProject("p014d-words");
        AudioClip voice = sound("voice", "v", 0, 10_000, false);
        voice.addTranscript(new NamedTranscript("TEST", "test", talk("um this is a very very good day to talk about kites")));
        p.getTimeline().addAudioClip(voice, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, "voice").getId()));
            Thread.sleep(500);
            // As after a scrub: the editor used to put the picture slot away here, which took the words with it and
            // threw the play button and the tools to the top of the screen.
            onMain(() -> invoke(a, "updateAudioOnlyLayout", new Class<?>[0]));
            Thread.sleep(500);
            shot(p, "0-before");
            assertTrue("the play button is by the thumb: " + playTop(a), playTop(a) > 0.5f);
            onMain(() -> invoke(a, "openTranscriptPanel", new Class<?>[0]));
            Thread.sleep(2000);
            shot(p, "1-words");
            Rect panel = new Rect(), play = new Rect();
            boolean[] seen = new boolean[2];
            onMain(() -> {
                View v = a.findViewById(R.id.transcript_panel), b = a.findViewById(R.id.btn_play_pause);
                seen[0] = v.isShown() && v.getGlobalVisibleRect(panel);
                seen[1] = b.isShown() && b.getGlobalVisibleRect(play);
            });
            MotionEmu.log("P014d panel " + seen[0] + " " + panel + ", play " + seen[1] + " " + play);
            assertTrue("the transcript is on screen", seen[0]);
            float dp = a.getResources().getDisplayMetrics().density;
            assertTrue("it has the whole width, there is no picture to share with: " + panel,
                    panel.width() > 0.9f * a.getResources().getDisplayMetrics().widthPixels);
            assertTrue("tall enough to read: " + panel, panel.height() > 120 * dp);
            assertTrue("the play button is still there, not covered", seen[1] && !Rect.intersects(panel, play));
            onMain(() -> invoke(a, "showTranscriptPanel", new Class<?>[]{boolean.class}, false));
            Thread.sleep(1200);
            shot(p, "2-closed");
            assertTrue("closed: the play button is still there: " + playTop(a), playTop(a) > 0.5f);
        }
    }

    /** With no film the strip on top shows the sounds and a touch on it goes there. */
    @Test public void theMinimapShowsSoundsWithNoFilm() throws Exception {
        FaditorProject p = new FaditorProject("p014e-map");
        p.getTimeline().addAudioClip(sound("one", "v", 0, 4000, false), false);
        p.getTimeline().addAudioClip(sound("two", "v", 12_000, 8000, false), false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            shot(p, "1-map");
            float[] share = new float[2];
            long[] head = new long[1];
            onMain(() -> {
                EditorTimelineView v = (EditorTimelineView) field(a, "editorTimeline");
                Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
                v.draw(new Canvas(b));
                float dp = v.getResources().getDisplayMetrics().density, h = (Float) field(v, "minimapHeightPx");
                int y = Math.round(h - 4f * dp);
                float x0 = 8 * dp, w = v.getWidth() - 16 * dp;
                share[0] = coloured(b, y, x0 + w * 0.02f, x0 + w * 0.18f);     // the first sound (0-4 of 20 s)
                share[1] = coloured(b, y, x0 + w * 0.40f, x0 + w * 0.55f);     // nothing plays (8-11 s)
                float x = x0 + w * 0.75f;
                long now = SystemClock.uptimeMillis();
                for (int act : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                    MotionEvent e = MotionEvent.obtain(now, now, act, x, 3 * dp, 0);
                    v.dispatchTouchEvent(e);
                    e.recycle();
                }
                head[0] = v.getPlayheadPositionMs();
            });
            // read again once the screen has settled: the touch alone would miss a playhead that jumps back
            Thread.sleep(3000);
            long[] later = new long[1];
            String[] clock = new String[1];
            onMain(() -> {
                later[0] = ((EditorTimelineView) field(a, "editorTimeline")).getPlayheadPositionMs();
                clock[0] = String.valueOf(((android.widget.TextView) a.findViewById(R.id.time_current)).getText());
            });
            shot(p, "2-jumped");
            MotionEmu.log("P014e coloured: over a sound " + share[0] + ", over nothing " + share[1] + "; the touch at 75% went to " + head[0] + ", 3 s later " + later[0] + ", the clock says " + clock[0]);
            assertTrue("a sound shows on the map: " + share[0], share[0] > 0.8f);
            assertTrue("and the silence between them does not: " + share[1], share[1] < 0.2f);
            assertTrue("a touch at three quarters goes to 15 s: " + head[0], Math.abs(head[0] - 15_000) < 300);
            assertTrue("and stays there: " + later[0], Math.abs(later[0] - 15_000) < 300);
            assertTrue("the clock follows: " + clock[0], clock[0].startsWith("00:15") || clock[0].startsWith("00:14"));
        }
    }

    private static float coloured(Bitmap b, int y, float from, float to) {
        int n = 0, hit = 0;
        for (int x = Math.round(from); x < to; x++, n++) {
            int c = b.getPixel(x, y), r = Color.red(c), g = Color.green(c), bl = Color.blue(c);
            if (Math.max(r, Math.max(g, bl)) - Math.min(r, Math.min(g, bl)) > 60) hit++;
        }
        return hit / (float) Math.max(1, n);
    }

    /** How far down the screen the play button starts, 0 to 1. */
    private static float playTop(FaditorEditorActivity a) {
        int[] at = new int[2];
        onMain(() -> a.findViewById(R.id.btn_play_pause).getLocationOnScreen(at));
        return at[1] / (float) a.getResources().getDisplayMetrics().heightPixels;
    }

    private static Transcript talk(String text) {
        Transcript tr = new Transcript();
        String[] w = text.split(" ");
        for (int i = 0; i < w.length; i++) tr.words.add(new TranscriptWord(w[i], i * 700, i * 700 + 600));
        return tr;
    }

    /** Every piece of a sound as "start:in-out", in order. */
    static String places(FaditorEditorActivity a, String label) {
        StringBuilder b = new StringBuilder();
        for (AudioClip c : timeline(a).getAudioClips()) {
            if (!label.equals(c.getLabel())) continue;
            if (b.length() > 0) b.append(' ');
            b.append(c.getOffsetMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs());
        }
        return b.toString();
    }

    private static void cut(FaditorEditorActivity a, AudioClip v, QuietTogether.Plan plan) {
        invoke(a, "cutAudioSilences", new Class<?>[]{AudioClip.class, QuietTogether.Plan.class}, v, plan);
    }

    /** Presses the button with this text in the window on top, as a finger would. */
    static void tap(String text) {
        android.view.accessibility.AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        for (int i = 0; i < 50 && root == null; i++) {   // the first one asked for in a run may take a while
            android.os.SystemClock.sleep(200);
            root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        }
        assertNotNull("a window is up", root);
        for (android.view.accessibility.AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
            if (n.getText() == null || !text.contentEquals(n.getText()) && !n.getText().toString().startsWith(text + ",")) continue;
            for (android.view.accessibility.AccessibilityNodeInfo c = n; c != null; c = c.getParent()) {
                if (c.isClickable() && c.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return;
            }
        }
        throw new AssertionError("no button says " + text);
    }

    // ── the project ──────────────────────────────────────────────────────────────────────────────────────────

    /** A TEST sound: a steady 220 Hz hum for music, else a voice speaking at 0-2, 3-6 and 8-10 s over a quiet room. */
    static AudioClip sound(String label, String lane, long at, long durMs, boolean steady) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_p014_" + label + ".wav");
        int n = (int) (durMs * RATE / 1000);
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes("US-ASCII")).putInt(n * 2);
        for (int i = 0; i < n; i++) {
            long ms = i * 1000L / RATE;
            boolean says = steady;
            for (long[] k : KEEP) says |= ms >= k[0] && ms < k[1];
            b.putShort((short) ((says ? 14_000 : 40) * Math.sin(2 * Math.PI * 220 * i / RATE)));
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        AudioClip a = new AudioClip(Uri.fromFile(f), durMs);
        a.setLabel(label);
        a.setLayerId(lane);
        a.setOffsetMs(at);
        return a;
    }

    static ActivityScenario<FaditorEditorActivity> open(FaditorProject p) {
        Context app = MotionEmu.ins().getTargetContext();
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        return ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()));
    }

    static FaditorEditorActivity activity(ActivityScenario<FaditorEditorActivity> sc) {
        AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
        sc.onActivity(ed::set);
        return ed.get();
    }

    static Timeline timeline(FaditorEditorActivity a) {
        return ((FaditorProject) field(a, "project")).getTimeline();
    }

    static AudioClip clip(FaditorEditorActivity a, String label) {
        for (AudioClip c : timeline(a).getAudioClips()) if (label.equals(c.getLabel())) return c;
        throw new AssertionError("no sound called " + label);
    }

    private static Track lane(FaditorEditorActivity a, String label) {
        AudioClip c = clip(a, label);
        for (Track t : timeline(a).getAudioTracks()) {
            for (com.fadcam.ui.faditor.layers.TimedItem it : t.getItems()) if (it.getAudioClip() == c) return t;
        }
        throw new AssertionError("no lane holds " + label);
    }

    private static void assertStarts(FaditorEditorActivity a, String what, long next, long guest, long title) {
        long[] got = new long[3];
        onMain(() -> {
            got[0] = clip(a, "next").getOffsetMs();
            got[1] = clip(a, "guest").getOffsetMs();
            got[2] = timeline(a).getTextOverlays().get(0).getStartMs();
        });
        String line = what + ": the next clip " + got[0] + " (want " + next + "), the guest " + got[1] + " (want " + guest
                + "), the title " + got[2] + " (want " + title + ")";
        MotionEmu.log("P014a " + line);
        assertTrue(line, got[0] == next && got[1] == guest && got[2] == title);
    }

    static void shot(FaditorProject p, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(),
                new File(MotionEmu.dir(p.getName()), name + ".png"));
    }

    /** Runs on the main thread; a failure there comes back here instead of taking the app down. */
    static void onMain(Runnable r) {
        AtomicReference<Throwable> t = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> { try { r.run(); } catch (Throwable e) { t.set(e); } });
        if (t.get() != null) throw new AssertionError(t.get());
    }

    static Object field(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            Object v = f.get(o);
            assertNotNull(name, v);
            return v;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }

    static void invoke(FaditorEditorActivity a, String name, Class<?>[] types, Object... args) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(a, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}

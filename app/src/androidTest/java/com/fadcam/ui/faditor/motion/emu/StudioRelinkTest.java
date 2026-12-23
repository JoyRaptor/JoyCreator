package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 12-23: files another app moved, deleted or cut short, in the real editor.
 * <ul>
 *   <li>A file picked for a missing SOUND goes to that sound, keeps its trim, and Undo puts the old link back. (It was
 *   added as a new sound; the missing one stayed missing.)</li>
 *   <li>Closing the file picker leaves nothing waiting. (The next film added replaced the clip.)</li>
 *   <li>One lost film in three pieces and on a layer: relinking one piece relinks all four, one Undo.</li>
 *   <li>A clip whose file is gone keeps its place, and play runs through it to the clip after it.</li>
 *   <li>An empty file at the start of a project: the project opens, and play goes on past it. (The "Opening project"
 *   cover stayed up for good while the player was rebuilt several times a second.)</li>
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioRelinkTest {

    @Test public void aFilePickedForAMissingSoundGoesToThatSound() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File sound = new File(app.getCacheDir(), "TEST_found.wav");
        wav(sound, 8);
        FaditorProject p = new FaditorProject("TEST relink sound");
        p.getTimeline().addClip(clip(film(app, "film", 180), 6000));
        AudioClip gone = new AudioClip(Uri.fromFile(new File(app.getCacheDir(), "TEST_gone.wav")), 8000);
        gone.setInPointMs(2000);
        gone.setOutPointMs(5000);
        p.getTimeline().addAudioClip(gone);
        Uri lost = gone.getSourceUri();
        FaditorEditorActivity a = open(app, p);
        Answer picker = new Answer(Activity.RESULT_OK, Uri.fromFile(sound));
        MotionEmu.ins().addMonitor(picker);
        try {
            onMain(() -> invoke(a, "relinkAllMissing"));
            for (int i = 0; i < 40 && !click("Replace"); i++) Thread.sleep(250);
            Thread.sleep(2500);
            shot("1-sound");
            Timeline tl = timeline(a);
            assertEquals("the file picker was asked", 1, picker.asked.get());
            assertEquals("no sound was added", 1, tl.getAudioClips().size());
            AudioClip now = tl.getAudioClips().get(0);
            assertEquals("the sound has the picked file", Uri.fromFile(sound), now.getSourceUri());
            assertEquals("its start is kept", 2000, now.getInPointMs());
            assertEquals("its end is kept", 5000, now.getOutPointMs());
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1500);
            assertEquals("Undo: the old link is back", lost, timeline(a).getAudioClips().get(0).getSourceUri());
        } finally {
            MotionEmu.ins().removeMonitor(picker);
            close(a);
        }
    }

    @Test public void aCancelledPickLeavesNothingWaiting() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST relink cancel");
        Clip picture = clip(new File(app.getCacheDir(), "TEST_gone.png"), 3000);
        picture.setImageClip(true);
        p.getTimeline().addClip(picture);
        p.getTimeline().addClip(clip(film(app, "film", 180), 6000));
        FaditorEditorActivity a = open(app, p);
        Answer picker = new Answer(Activity.RESULT_CANCELED, null);
        MotionEmu.ins().addMonitor(picker);
        try {
            int idle = (Integer) field(a, "relinkPendingIndex");
            onMain(() -> invoke(a, "relinkAllMissing"));
            Thread.sleep(3000);
            assertEquals("the file picker was asked", 1, picker.asked.get());
            assertEquals("no clip waits for the next file", idle, field(a, "relinkPendingIndex"));
        } finally {
            MotionEmu.ins().removeMonitor(picker);
            close(a);
        }
    }

    @Test public void everyPieceOfTheSameLostFilmComesBackTogether() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File lost = new File(app.getCacheDir(), "TEST_lost_holiday.mp4"), found = film(app, "renamed", 180);
        FaditorProject p = new FaditorProject("TEST relink pieces");
        for (int i = 0; i < 3; i++) {
            Clip c = clip(lost, 6000);
            c.setOutPointMs(2000 * (i + 1));
            c.setInPointMs(2000 * i);
            p.getTimeline().addClip(c);
        }
        Clip layer = clip(lost, 6000);
        layer.setLayerId("video-a");
        layer.setOverlayStartMs(500);
        p.getTimeline().addOverlayClip(layer);
        FaditorEditorActivity a = open(app, p);
        try {
            onMain(() -> invoke(a, "applyRelink", new Class<?>[]{int.class, Uri.class, String.class, long.class},
                    1, Uri.fromFile(found), found.getName(), 6000L));
            Thread.sleep(3000);
            shot("2-pieces");
            for (int i = 0; i < 3; i++) {
                Clip c = timeline(a).getClip(i);
                assertEquals("piece " + i + " has the new file", Uri.fromFile(found), c.getSourceUri());
                assertEquals("piece " + i + " starts where it did", 2000L * i, c.getInPointMs());
                assertEquals("piece " + i + " ends where it did", 2000L * (i + 1), c.getOutPointMs());
            }
            assertEquals("the layer's film too", Uri.fromFile(found),
                    timeline(a).getOverlayClips().get(0).getSourceUri());
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(2000);
            for (int i = 0; i < 3; i++) {
                assertEquals("one Undo: piece " + i, Uri.fromFile(lost), timeline(a).getClip(i).getSourceUri());
            }
            assertEquals("one Undo: the layer", Uri.fromFile(lost),
                    timeline(a).getOverlayClips().get(0).getSourceUri());
        } finally {
            close(a);
        }
    }

    /** The same lost film is a main clip too, and the new file is shorter: what lies later moves along with its footage. */
    @Test public void aShorterFileForALayerMovesWhatComesLater() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File lost = new File(app.getCacheDir(), "TEST_lost_long.mp4"), found = film(app, "shorter", 90), other = film(app, "other", 180);
        FaditorProject p = new FaditorProject("TEST relink shorter");
        p.getTimeline().addClip(clip(lost, 6000));
        p.getTimeline().addClip(clip(other, 6000));
        Clip gone = clip(lost, 6000), later = clip(other, 2000);
        gone.setLayerId("video-a");
        later.setLayerId("video-b");
        later.setOverlayStartMs(7000);
        p.getTimeline().addOverlayClip(gone);
        p.getTimeline().addOverlayClip(later);
        FaditorEditorActivity a = open(app, p);
        try {
            onMain(() -> invoke(a, "applyRelink", new Class<?>[]{int.class, Uri.class, String.class, long.class},
                    com.fadcam.ui.faditor.project.RelinkIndex.ofLayerFilm(0), Uri.fromFile(found), found.getName(), 3000L));
            Thread.sleep(3000);
            shot("3-shorter");
            assertEquals("the main clip has the shorter file", 3000, timeline(a).getClip(0).getOutPointMs());
            assertEquals("the later layer moved with its footage", 4000, layer(a, later).getOverlayStartMs());
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(2000);
            assertEquals("one Undo: the main clip", 6000, timeline(a).getClip(0).getOutPointMs());
            assertEquals("one Undo: the later layer", 7000, layer(a, later).getOverlayStartMs());
            assertEquals("one Undo: the relinked layer", Uri.fromFile(lost), layer(a, gone).getSourceUri());
        } finally {
            close(a);
        }
    }

    private static Clip layer(FaditorEditorActivity a, Clip like) {
        for (Clip c : timeline(a).getOverlayClips()) if (c.getId().equals(like.getId())) return c;
        throw new AssertionError("that layer is gone");
    }

    @Test public void playRunsThroughAClipWhoseFileIsGone() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST gap middle");
        File film = film(app, "film", 180);
        p.getTimeline().addClip(clip(film, 2000));
        p.getTimeline().addClip(clip(new File(app.getCacheDir(), "TEST_gone.mp4"), 2000));
        p.getTimeline().addClip(clip(film, 4000));
        playsPast(app, p, 5000, "3-middle");
    }

    @Test public void anEmptyFileAtTheStartDoesNotKeepTheProjectShut() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File empty = new File(app.getCacheDir(), "TEST_empty.mp4");
        new FileOutputStream(empty).close();
        FaditorProject p = new FaditorProject("TEST gap start");
        p.getTimeline().addClip(clip(empty, 2000));
        p.getTimeline().addClip(clip(film(app, "film", 180), 5000));
        playsPast(app, p, 3500, "4-empty");
    }

    private static void playsPast(Context app, FaditorProject p, long ms, String name) throws Exception {
        FaditorEditorActivity a = open(app, p);
        try {
            Thread.sleep(3000);
            shot(name + "-opened");
            assertEquals("the opening cover is gone", false, field(a, "openingOverlayPending"));
            onMain(() -> {
                androidx.fragment.app.Fragment list = a.getSupportFragmentManager().findFragmentByTag("relink_catalog");
                if (list instanceof androidx.fragment.app.DialogFragment) {
                    ((androidx.fragment.app.DialogFragment) list).dismissAllowingStateLoss();
                }
            });
            Thread.sleep(1000);
            onMain(() -> ((android.view.View) field(a, "btnPlayPause")).performClick());
            long head = 0;
            for (int i = 0; i < 120 && head <= ms; i++) {
                Thread.sleep(250);
                if (i == 10) shot(name + "-playing");
                AtomicReference<Long> at = new AtomicReference<>(0L);
                onMain(() -> at.set((Long) invoke(field(a, "editorTimeline"), "getPlayheadPositionMs")));
                head = at.get();
            }
            shot(name + "-after");
            assertTrue("play went on past " + ms + " ms (it reached " + head + ")", head > ms);
        } finally {
            close(a);
        }
    }

    // ── the pieces ───────────────────────────────────────────────────────────────────────────────────────────

    /** Answers the system's file picker instead of showing it. */
    private static final class Answer extends Instrumentation.ActivityMonitor {
        final AtomicInteger asked = new AtomicInteger();
        private final int code;
        private final Uri uri;

        Answer(int code, Uri uri) { this.code = code; this.uri = uri; }

        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
            asked.incrementAndGet();
            return new Instrumentation.ActivityResult(code, uri == null ? null : new Intent().setData(uri));
        }
    }

    private static File film(Context app, String name, int frames) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_relink_" + name + ".mp4");
        MotionFootageTransitionTest.film(f, 640, 360, frames);
        return f;
    }

    private static Clip clip(File f, long ms) {
        Clip c = new Clip(Uri.fromFile(f), Math.max(ms, 6000));
        c.setOutPointMs(ms);
        return c;
    }

    private static void wav(File f, int seconds) throws Exception {
        int rate = 16000, bytes = rate * 2 * seconds;
        ByteBuffer b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1)
                .putShort((short) 1).putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(bytes);
        for (int i = 0; i < rate * seconds; i++) b.putShort((short) (3000 * Math.sin(i * 0.2)));
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(b.array()); }
    }

    /** Started without ActivityScenario: with a dialog up Joybot always animates, and it would wait for idle for good. */
    private static FaditorEditorActivity open(Context app, FaditorProject p) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
        for (int i = 0; i < 60 && found.get() == null; i++) {
            Thread.sleep(250);
            onMain(() -> {
                for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (x instanceof FaditorEditorActivity) found.set((FaditorEditorActivity) x);
                }
            });
        }
        assertTrue("the editor opened", found.get() != null);
        Thread.sleep(5000);
        return found.get();
    }

    private static void close(FaditorEditorActivity a) throws Exception {
        onMain(a::finish);
        Thread.sleep(2000);
    }

    private static boolean click(String text) {
        AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        if (root == null) return false;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
            if (n.getText() == null || !text.contentEquals(n.getText())) continue;
            for (AccessibilityNodeInfo at = n; at != null; at = at.getParent()) {
                if (at.isClickable()) return at.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        return false;
    }

    private static void shot(String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(),
                new File(MotionEmu.dir("relink"), name + ".png"));
    }

    private static Timeline timeline(FaditorEditorActivity a) { return ((FaditorProject) field(a, "project")).getTimeline(); }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static Object field(FaditorEditorActivity a, String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }

    private static Object invoke(Object on, String name) { return invoke(on, name, new Class<?>[0]); }

    private static Object invoke(Object on, String name, Class<?>[] types, Object... args) {
        try {
            Method m = on.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(on, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}

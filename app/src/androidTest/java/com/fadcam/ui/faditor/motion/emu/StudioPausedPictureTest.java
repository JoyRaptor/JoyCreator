package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Paused, a small picture shows the playhead's own moment where there is no film under it: in a project of sounds, and past
 * the film's end. After a jump, a scrub, an Undo, and a pause. Which frame it shows is read off the screen: the block in
 * the test film stands 8 film pixels further each frame, 60 frames a round.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioPausedPictureTest {
    private final List<String> wrong = new ArrayList<>();
    private FaditorProject p;
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private Clip cam;

    @Test public void withNoFilm() throws Exception { run("nofilm", 0); }

    @Test public void pastTheFilmsEnd() throws Exception { run("pastend", 3000); }

    private void run(String name, long filmMs) throws Exception {
        File small = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_paused_small.mp4");
        MotionFootageTransitionTest.film(small, 640, 360, 300);
        p = new FaditorProject("TEST-paused-" + name);
        if (filmMs > 0) {
            File film = new File(small.getParentFile(), "TEST_paused_film.mp4");
            MotionFootageTransitionTest.film(film, 640, 360, (int) (filmMs * 30 / 1000), true);
            p.getTimeline().addClip(new Clip(Uri.fromFile(film), filmMs));
        }
        p.getTimeline().addAudioClip(sound("song", "s", 0, 10_000, true), false);
        cam = new Clip(Uri.fromFile(small), 10_000);
        cam.setLayerId("cam");
        p.getTimeline().addOverlayClip(cam);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            Thread.sleep(6000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> cam = StudioSoundOnlyTest.timeline(a).getOverlayClips().get(0));
            if (filmMs > 0) {
                jump(1500);
                check("1-jump-inside-the-film", 1500);
            }
            jump(4500);
            check("2-jump", 4500);
            jump(7300);
            check("3-jump-again", 7300);
            for (long ms = 7200; ms >= 5700; ms -= 100) {
                scrub(ms);
                Thread.sleep(40);
            }
            check("4-scrub", 5700);
            onMain(() -> ((UndoManager) field(a, "undoManager")).recordAction(
                    new EditActions.LambdaAction("TEST", () -> { }, () -> { })));
            jump(8300);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            check("5-undo", 8300);
            jump(4000);
            onMain(() -> ((View) field(a, "btnPlayPause")).performClick());
            Thread.sleep(3500);
            onMain(() -> ((View) field(a, "btnPlayPause")).performClick());
            Thread.sleep(300);
            long[] at = new long[1];
            onMain(() -> at[0] = t.getPlayheadPositionMs());
            check("6-pause", at[0]);
            if (at[0] < 4500) wrong.add("6 it did not play: " + at[0]);
            if (filmMs > 0) {
                jump(1000);
                check("7-back-in-the-film", 1000);
            }
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    private void jump(long ms) { onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms)); }

    /** What a finger on the timeline does. */
    private void scrub(long ms) {
        onMain(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("updatePlayheadFromX", float.class, long.class);
                m.setAccessible(true);
                m.invoke(t, t.getWidth() / 2f, ms);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
    }

    /**
     * The playhead, the editor's own clock and the picture come to {@code ms} (the picture within a frame) and stay
     * there. The emulator takes up to 3 s to decode its way to one exact frame, so it is given time to arrive.
     */
    private void check(String step, long ms) throws Exception {
        long since = android.os.SystemClock.uptimeMillis();
        String line = null;
        for (int i = 0; i < 6; i++) {
            Thread.sleep(2500);
            line = look(step, ms);
            if (line.contains(" ok")) break;
        }
        MotionEmu.log("PAUSED " + p.getName() + " " + line + " after " + (android.os.SystemClock.uptimeMillis() - since) + " ms");
        if (!line.contains(" ok")) wrong.add(line);
    }

    private String look(String step, long ms) throws Exception {
        long[] at = new long[2];
        RectF box = new RectF();
        onMain(() -> {
            at[0] = t.getPlayheadPositionMs();
            at[1] = (Long) field(a, "lastPlayheadAbsoluteMs");
            OverlayVideoPreviewView v = (OverlayVideoPreviewView) field(a, "overlayVideoLayer");
            RectF r = v.drawnRectFor(cam);
            if (r == null) return;
            int[] on = new int[2];
            v.getLocationOnScreen(on);
            box.set(r);
            box.offset(on[0], on[1]);
        });
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        MotionEmu.save(b, new File(MotionEmu.dir(p.getName()), step + ".png"));
        int frame = shown(b, box), want = (int) Math.round(ms * 30 / 1000.0) % 60;
        int off = Math.min(Math.floorMod(frame - want, 60), Math.floorMod(want - frame, 60));
        boolean ok = frame >= 0 && off <= 1 && Math.abs(at[0] - ms) <= 40 && Math.abs(at[1] - ms) <= 40;
        return step + (ok ? " ok" : " WRONG") + ": wanted " + ms + " ms, frame " + want + "; playhead " + at[0]
                + ", clock " + at[1] + ", picture frame " + frame;
    }

    /** The film's frame (of 60) in the picture, or -1 when there is none. */
    private static int shown(Bitmap b, RectF box) {
        for (int x = Math.max(0, (int) box.left); x < Math.min(b.getWidth(), box.right); x++) {
            int yellow = 0;
            for (int y = Math.max(0, (int) box.top); y < Math.min(b.getHeight(), box.bottom); y++) {
                int c = b.getPixel(x, y);
                if (Color.red(c) > 170 && Color.green(c) > 150 && Color.red(c) - Color.blue(c) > 40) yellow++;
            }
            if (yellow > box.height() / 12) return Math.round(((x - box.left) / box.width() * 640 - 20) / 8f);
        }
        return -1;
    }
}

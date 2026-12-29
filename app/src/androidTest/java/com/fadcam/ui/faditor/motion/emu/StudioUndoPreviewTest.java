package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideCache;
import com.fadcam.ui.faditor.slides.SlideFiles;
import com.fadcam.ui.faditor.slides.SlideRenderer;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-2, in the real editor: Undo and Redo keep the preview right.
 *
 * <ul>
 *   <li>Joybot's title slide, the owner's case (Note 9, 10-14): the chat writes a slide in front of
 *   the film and parks its undo step; the editor opens, the playhead is on the slide, Undo. The slide
 *   must leave the preview (the film shows), and Redo must bring it back.</li>
 *   <li>An ordinary undo (a clip's volume, a text colour) parked inside the SECOND clip must leave the
 *   playhead where it was: the old bug sent it to the head of the clip it was over.</li>
 * </ul>
 *
 * <p>Fail-first (12-10): the slide test fails with refreshPreviewSurfaceAfterUndoRedo's body taken
 * out (the code before 77d27970c: the slide stays on screen after Undo); the volume/colour test
 * fails with the old {@code updateCurrentTimeDisplay(0)} put back. Runs: see the STU-2 card.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioUndoPreviewTest {
    private static final long SLIDE_MS = 2000;

    /** The projects this run made; they go to the app's Trash afterwards, pass or fail. */
    private final List<String> made = new ArrayList<>();

    @After public void removeTheTestProjects() throws Exception {
        if (made.isEmpty()) return;
        Thread.sleep(2000);   // the editor's save on the way out must land first
        ProjectStorage storage = new ProjectStorage(MotionEmu.ins().getTargetContext());
        for (String id : made) storage.delete(id);
        made.clear();
    }

    @Test public void undoOfJoybotsTitleSlideTakesItOffThePreviewAndRedoBringsItBack() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        File film = new File(app.getCacheDir(), "stu2-undo-film.mp4");
        MotionFootageTransitionTest.film(film);

        FaditorProject p = new FaditorProject("TEST stu2-undo-slide");
        made.add(p.getId());
        p.getTimeline().addClip(filmClip(film));
        assertTrue("the project saves", storage.save(p));
        String before = storage.toJson(storage.load(p.getId()));

        // What Joybot's chat does (DirectRunner): write the change to disk, park one step with the
        // project as it was, signal the editor.
        FaditorProject withSlide = storage.load(p.getId());
        Clip slide = slideClip(app, storage.projectDir(p.getId()), film);
        withSlide.getTimeline().addClip(0, slide);
        assertTrue("the slide saves", storage.save(withSlide));
        AIChatState.pushStep(p.getId(), "Cinematic title slide", before);
        AIChatState.signalModified(p.getId(), "Cinematic title slide");

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("stu2-undo-slide");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            onMain(() -> MotionOrderParityTest.seek(a, 500));
            Thread.sleep(2000);
            assertEquals("the editor holds the slide and the film", 2, clipCount(a));
            assertTrue("the undo step Joybot parked is there", undo(a).canUndo());
            assertTrue("before Undo the slide is on the preview", slideShowing(a));
            shot(dir, "1-slide");

            onMain(() -> call(a, "performUndo"));
            Thread.sleep(2000);
            shot(dir, "2-after-undo");
            assertEquals("Undo took the slide out of the project", 1, clipCount(a));
            assertTrue("after Undo the slide has left the preview", !slideShowing(a));
            assertTrue("after Undo the player shows the film", playerShowing(a));
            assertEquals("Undo left the playhead", 500L, playhead(a));

            onMain(() -> call(a, "performRedo"));
            Thread.sleep(2000);
            shot(dir, "3-after-redo");
            assertEquals("Redo put the slide back", 2, clipCount(a));
            assertTrue("after Redo the slide is on the preview again", slideShowing(a));
            assertEquals("Redo left the playhead", 500L, playhead(a));
        } finally {
            AIChatState.clearModified();
            AIChatState.drainSteps(p.getId());
        }
    }

    /**
     * STU-2a, found on the Note 9 (queue 1028, 12-11): Undo of Joybot's slide WHILE PLAYING left the transport
     * stuck: the pause icon stayed, the playhead froze (04.224 for 2.5 s) and the preview sat on the film's first
     * frame. Undo and Redo now stop the transport first, as a tap on pause does, then refresh as when paused.
     */
    @Test public void undoOfTheSlideWhilePlayingStopsThePlayerAndPlayGoesOn() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        File film = new File(app.getCacheDir(), "stu2-undo-film.mp4");
        MotionFootageTransitionTest.film(film);

        FaditorProject p = new FaditorProject("TEST stu2-undo-playing");
        made.add(p.getId());
        p.getTimeline().addClip(filmClip(film));
        assertTrue("the project saves", storage.save(p));
        String before = storage.toJson(storage.load(p.getId()));
        FaditorProject withSlide = storage.load(p.getId());
        withSlide.getTimeline().addClip(0, slideClip(app, storage.projectDir(p.getId()), film));
        assertTrue("the slide saves", storage.save(withSlide));
        AIChatState.pushStep(p.getId(), "Cinematic title slide", before);
        AIChatState.signalModified(p.getId(), "Cinematic title slide");

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("stu2-undo-playing");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            assertEquals("the editor holds the slide and the film", 2, clipCount(a));
            onMain(() -> ((View) field(a, "btnPlayPause")).performClick());
            // Play through the slide into the film.
            long until = System.currentTimeMillis() + 12000;
            while (timelinePlayhead(a) < SLIDE_MS + 200 && System.currentTimeMillis() < until) Thread.sleep(100);
            assertTrue("playback reached the film after the slide (timeline " + timelinePlayhead(a) + ")",
                    timelinePlayhead(a) >= SLIDE_MS + 200);
            assertTrue("the transport rolls before Undo", rolling(a));

            onMain(() -> call(a, "performUndo"));
            Thread.sleep(2000);
            shot(dir, "1-after-undo-while-playing");
            assertEquals("Undo took the slide out", 1, clipCount(a));
            assertTrue("Undo while playing stops the transport, as a tap on pause does", !rolling(a));
            assertTrue("the play button shows play again", "play_arrow".contentEquals(playLabel(a)));
            assertTrue("after Undo the slide has left the preview", !slideShowing(a));
            assertTrue("after Undo the player shows the film", playerShowing(a));
            long parked = timelinePlayhead(a);
            assertEquals("the editor clock and the timeline agree after Undo", parked, playhead(a));

            // Play goes on from there: start again at 0 and the playhead must move (the Note 9 froze).
            onMain(() -> MotionOrderParityTest.seek(a, 0));
            Thread.sleep(1000);
            onMain(() -> ((View) field(a, "btnPlayPause")).performClick());
            Thread.sleep(1500);
            long moved = timelinePlayhead(a);
            shot(dir, "2-playing-after-undo");
            onMain(() -> ((View) field(a, "btnPlayPause")).performClick());
            MotionEmu.log("stu2-undo-playing: parked " + parked + " ms after Undo, Play then reached " + moved + " ms");
            assertTrue("after Undo, Play moves the playhead (reached " + moved + " ms)", moved > 300);
        } finally {
            AIChatState.clearModified();
            AIChatState.drainSteps(p.getId());
        }
    }

    @Test public void undoOfAVolumeOrATextColourLeavesThePlayhead() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        File film = new File(app.getCacheDir(), "stu2-undo-film.mp4");
        MotionFootageTransitionTest.film(film);

        FaditorProject p = new FaditorProject("TEST stu2-undo-volume");
        made.add(p.getId());
        p.getTimeline().addClip(filmClip(film));
        p.getTimeline().addClip(filmClip(film));
        TextOverlayItem words = new TextOverlayItem("hello", Color.WHITE, 0.5f, 0.8f, 0.2f, 0f);
        words.setLayerId("words");
        words.setTimeRange(0, 3800);
        p.getTimeline().addTextOverlay(words);
        assertTrue("the project saves", storage.save(p));

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("stu2-undo-volume");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            final long at = 2500;   // 600 ms into the second clip
            onMain(() -> MotionOrderParityTest.seek(a, at));
            Thread.sleep(2000);
            assertEquals("parked inside the second clip", at, playhead(a));
            shot(dir, "1-parked");

            // A clip's volume, recorded the way the volume slider does (change, then record).
            onMain(() -> {
                Clip second = project(a).getTimeline().getClip(1);
                second.setVolumeLevel(0.3f);
                undo(a).recordAction(new EditActions.VolumeAction(second, 1f, 0.3f));
            });
            check(a, dir, "volume", at,
                    () -> project(a).getTimeline().getClip(1).getVolumeLevel() == 1f);

            // A text colour.
            onMain(() -> {
                TextOverlayItem t = project(a).getTimeline().getTextOverlays().get(0);
                t.setColorInt(Color.RED);
                undo(a).recordAction(new EditActions.LambdaAction("Text colour",
                        () -> t.setColorInt(Color.RED), () -> t.setColorInt(Color.WHITE)));
            });
            check(a, dir, "colour", at,
                    () -> project(a).getTimeline().getTextOverlays().get(0).getColorInt() == Color.WHITE);
        }
    }

    /** Undo, then Redo: each must leave the playhead (editor clock and timeline) where it was. */
    private static void check(FaditorEditorActivity a, File dir, String what, long at,
                              java.util.function.BooleanSupplier undone) throws Exception {
        onMain(() -> call(a, "performUndo"));
        Thread.sleep(1500);
        shot(dir, "2-" + what + "-undo");
        boolean[] ok = new boolean[1];
        onMain(() -> ok[0] = undone.getAsBoolean());
        assertTrue("the " + what + " undo happened", ok[0]);
        assertEquals(what + " undo left the editor's playhead", at, playhead(a));
        assertNear(what + " undo left the timeline's playhead", at, timelinePlayhead(a));
        onMain(() -> call(a, "performRedo"));
        Thread.sleep(1500);
        assertEquals(what + " redo left the editor's playhead", at, playhead(a));
        assertNear(what + " redo left the timeline's playhead", at, timelinePlayhead(a));
    }

    private static void assertNear(String msg, long want, long got) {
        assertTrue(msg + " (want " + want + ", got " + got + ")", Math.abs(want - got) <= 40);
    }

    private static Clip filmClip(File film) {
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        return c;
    }

    /**
     * A generated slide as Joybot leaves one: its page beside the project and its render in the
     * slide cache. The render is a stand-in (the film): the real renderer runs ffmpeg-kit, whose
     * arm64 code dies under the emulator's ARM translation (SIGILL, first run 12-10).
     */
    private static Clip slideClip(Context app, File projectDir, File film) throws Exception {
        File slides = SlideFiles.slidesDir(projectDir);
        slides.mkdirs();
        Clip c = new Clip(Uri.fromFile(film), SLIDE_MS);
        File html = new File(slides, c.getId() + ".html");
        copy(app.getAssets().open("faditor/sample_slide.html"), html);
        GeneratedSource gs = new GeneratedSource(GeneratedSource.MODE_FULLSCREEN,
                Uri.fromFile(html).toString(), "stu2", SLIDE_MS, 1280, 720);
        String state = SlideRenderer.renderStateHash(c, gs);
        File baked = new SlideCache(projectDir).mp4ForState(gs.contentHash, state);
        baked.getParentFile().mkdirs();
        copy(new FileInputStream(film), baked);
        gs.renderStateHash = state;
        gs.renderCacheUri = Uri.fromFile(baked).toString();
        c.setSourceUri(Uri.fromFile(baked));
        c.setGeneratedSource(gs);
        return c;
    }

    private static void copy(InputStream from, File to) throws Exception {
        try (InputStream in = from; OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }

    private static void shot(File dir, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, name + ".png"));
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static int clipCount(FaditorEditorActivity a) {
        int[] n = new int[1];
        onMain(() -> n[0] = project(a).getTimeline().getClipCount());
        return n[0];
    }

    private static boolean slideShowing(FaditorEditorActivity a) {
        boolean[] v = new boolean[1];
        onMain(() -> {
            View s = (View) field(a, "slidePreview");
            v[0] = s != null && s.getVisibility() == View.VISIBLE;
        });
        return v[0];
    }

    private static boolean rolling(FaditorEditorActivity a) {
        boolean[] v = new boolean[1];
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("puppetTransportRolling");
                m.setAccessible(true);
                v[0] = (Boolean) m.invoke(a);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not ask whether the transport rolls", e);
            }
        });
        return v[0];
    }

    private static CharSequence playLabel(FaditorEditorActivity a) {
        CharSequence[] v = new CharSequence[1];
        onMain(() -> v[0] = ((android.widget.TextView) field(a, "btnPlayPause")).getText());
        return v[0];
    }

    private static boolean playerShowing(FaditorEditorActivity a) {
        boolean[] v = new boolean[1];
        onMain(() -> v[0] = ((View) field(a, "playerView")).getVisibility() == View.VISIBLE);
        return v[0];
    }

    private static long playhead(FaditorEditorActivity a) {
        long[] v = new long[1];
        onMain(() -> v[0] = (Long) field(a, "lastPlayheadAbsoluteMs"));
        return v[0];
    }

    private static long timelinePlayhead(FaditorEditorActivity a) {
        long[] v = new long[1];
        onMain(() -> v[0] = ((EditorTimelineView) field(a, "editorTimeline")).getPlayheadPositionMs());
        return v[0];
    }

    private static FaditorProject project(FaditorEditorActivity a) {
        return (FaditorProject) field(a, "project");
    }

    private static UndoManager undo(FaditorEditorActivity a) {
        return (UndoManager) field(a, "undoManager");
    }

    private static Object field(FaditorEditorActivity a, String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }

    private static void call(FaditorEditorActivity a, String name) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}

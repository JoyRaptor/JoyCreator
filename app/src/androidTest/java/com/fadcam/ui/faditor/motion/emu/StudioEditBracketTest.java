package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-8h, the one edit bracket (STU-8 C-3), in the real editor, through the editor's own edit methods and its own
 * Undo and Redo. A project of two 3 s TEST clips with a text over the second clip, a text anchored to it and an
 * adjustment layer over it (ripple, the default). The layers' times are read from the editor's project:
 * <ul>
 *   <li><b>Replace a clip's file with a shorter one</b> (the relink): the layers over the second clip move with it,
 *   Undo puts them back exactly, Redo moves them again. Fails first: before 12-16 the relink changed the clip's
 *   length outside the edit bracket and every layer after it stayed over the wrong footage.</li>
 *   <li><b>Insert a clip, then Undo</b>: the layers move by the clip's length and come back exactly (fixed 12-13 by
 *   d385fa768; kept here as the bracket's round trip).</li>
 *   <li><b>A silence</b>: a tap on a yellow candidate cuts it as a jump (the clip keeps its length, no layer moves,
 *   Undo and Redo take the cut back and forth); removing the detected silences cuts the clip into shorter pieces and
 *   the layers after it move earlier by what was cut, and Undo puts them back.</li>
 * </ul>
 * The slide re-render is not run here: a re-render calls the slide renderer, whose ffmpeg code dies under this
 * emulator's ARM translation (see StudioUndoPreviewTest). It is covered by EditBracketTest on the PC.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioEditBracketTest {

    @Test public void replacingAClipsFileMovesTheLayersAfterItAndUndoPutsThemBack() throws Exception {
        Fixture f = fixture("stu8h-relink");
        File shorter = new File(f.app.getCacheDir(), "TEST_stu8h_short.mp4");
        MotionFootageTransitionTest.film(shorter, 640, 360, 45);          // 1.5 s
        try (ActivityScenario<FaditorEditorActivity> sc = open(f)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            assertTimes(a, "as opened", 4000, 3500, 4500);
            onMain(() -> invoke(a, "applyRelink", new Class<?>[]{int.class, Uri.class, String.class, long.class},
                    0, Uri.fromFile(shorter), "TEST_stu8h_short.mp4", 1500L));
            Thread.sleep(2000);
            shot(f, "1-relinked");
            assertEquals("the first clip now ends at 1.5 s", 1500L, clipStart(a, 1));
            assertTimes(a, "after the relink, the layers moved 1.4 s with the second clip", 2600, 2100, 3100);

            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2000);
            assertEquals("Undo: the first clip is 2.9 s again", 2900L, clipStart(a, 1));
            assertTimes(a, "Undo: the layers are back exactly", 4000, 3500, 4500);

            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(2000);
            assertTimes(a, "Redo: the layers moved again", 2600, 2100, 3100);
            shot(f, "2-redone");
        }
    }

    @Test public void insertThenUndoKeepsTheLayersOverTheirFootage() throws Exception {
        Fixture f = fixture("stu8h-insert");
        File black = new File(f.app.getCacheDir(), "TEST_stu8h_black.png");
        Bitmap b = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.BLACK);
        try (FileOutputStream out = new FileOutputStream(black)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        try (ActivityScenario<FaditorEditorActivity> sc = open(f)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
            Thread.sleep(800);
            onMain(() -> invoke(a, "insertStillClipAfterSelected",
                    new Class<?>[]{Uri.class, String.class, long.class, String.class, String.class},
                    Uri.fromFile(black), "TEST black", 2000L, "insertBlank", "Add black"));
            Thread.sleep(2000);
            shot(f, "1-inserted");
            assertEquals("the black clip went in second", 3, clipCount(a));
            assertTimes(a, "after the insert, the layers over the old second clip moved 2 s", 6000, 5500, 6500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2000);
            assertEquals("Undo: two clips again", 2, clipCount(a));
            assertTimes(a, "Undo: the layers are back exactly", 4000, 3500, 4500);
        }
    }

    @Test public void silenceCutsKeepTheLayersOverTheirFootage() throws Exception {
        Fixture f = fixture("stu8h-silence");
        try (ActivityScenario<FaditorEditorActivity> sc = open(f)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            mark(a);                                // what the silence finder leaves on the clip (not saved)
            // A tap on a yellow candidate: a jump. The clip keeps its length and no layer moves.
            onMain(() -> invoke(a, "convertSilenceCandidate", new Class<?>[]{int.class, long.class, long.class},
                    0, 1000L, 1500L));
            Thread.sleep(1500);
            assertEquals("the tap cut the silence", 1, cuts(a, 0));
            assertEquals("the clip keeps its length on the timeline", 2900L, clipStart(a, 1));
            assertTimes(a, "after the tap, no layer moved", 4000, 3500, 4500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
            assertEquals("Undo: the cut is gone", 0, cuts(a, 0));
            assertTimes(a, "Undo: no layer moved", 4000, 3500, 4500);
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            Thread.sleep(1500);
            assertEquals("Redo: the cut is back", 1, cuts(a, 0));
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);

            // Remove the detected silences: the clip is cut into shorter pieces; the layers after it move earlier.
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
            Thread.sleep(800);
            mark(a);
            onMain(() -> invoke(a, "removeDetectedGaps", new Class<?>[0]));
            Thread.sleep(2000);
            shot(f, "1-silences-removed");
            assertEquals("the first clip became two pieces", 3, clipCount(a));
            assertTimes(a, "after the cut, the layers moved 0.5 s earlier with their clip", 3500, 3000, 4000);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2000);
            assertEquals("Undo: one first clip again", 2, clipCount(a));
            assertTimes(a, "Undo: the layers are back exactly", 4000, 3500, 4500);
        }
    }

    // ── the project ──────────────────────────────────────────────────────────────────────────────────────────

    static final class Fixture {
        Context app;
        FaditorProject p;
        String floatingId, anchoredId, gradeId;
    }

    /** Two 3 s TEST clips (2.9 s used); three layers over the second clip. */
    private static Fixture fixture(String name) throws Exception {
        Fixture f = new Fixture();
        f.app = MotionEmu.ins().getTargetContext();
        File film = new File(f.app.getCacheDir(), "TEST_stu8h_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 90);
        f.p = new FaditorProject(name);
        Timeline tl = f.p.getTimeline();
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(film), 3000);
            c.setOutPointMs(2900);
            c.setAudioMuted(true);
            tl.addClip(c);
        }
        TextOverlayItem floating = new TextOverlayItem("TEST over the second clip", 0xFFFFFFFF, 0.5f, 0.3f, 0.06f, 0f);
        floating.setTimeRange(4000, 5000);
        TextOverlayItem anchored = new TextOverlayItem("TEST anchored", 0xFFFFFF00, 0.5f, 0.6f, 0.06f, 0f);
        anchored.setTimeRange(3500, 4200);
        tl.addTextOverlay(floating);
        tl.addTextOverlay(anchored);
        tl.attachOverlayToHostUnderStart(anchored);
        AdjustmentLayer grade = new AdjustmentLayer();
        grade.setStartMs(4500);
        grade.setDurationMs(1000);
        tl.addAdjustmentLayer(grade);
        f.floatingId = floating.getId();
        f.anchoredId = anchored.getId();
        f.gradeId = grade.getId();
        assertTrue("the project saves", new ProjectStorage(f.app).save(f.p));
        return f;
    }

    private static ActivityScenario<FaditorEditorActivity> open(Fixture f) {
        Intent it = new Intent(f.app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, f.p.getId());
        return ActivityScenario.launch(it);
    }

    private static FaditorEditorActivity activity(ActivityScenario<FaditorEditorActivity> sc) {
        AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
        sc.onActivity(ed::set);
        return ed.get();
    }

    /** The three layers' starts, in the editor's project now: the floating text, the anchored text, the grade. */
    private static void assertTimes(FaditorEditorActivity a, String what, long floating, long anchored, long grade) {
        long[] got = new long[3];
        onMain(() -> {
            Timeline tl = project(a).getTimeline();
            for (TextOverlayItem t : tl.getTextOverlays()) {
                if (t.getText().startsWith("TEST over")) got[0] = t.getStartMs();
                if (t.getText().startsWith("TEST anchored")) got[1] = t.getStartMs();
            }
            for (AdjustmentLayer l : tl.getAdjustmentLayers()) got[2] = l.getStartMs();
        });
        String line = what + ": floating text " + got[0] + " (want " + floating + "), anchored text " + got[1]
                + " (want " + anchored + "), adjustment layer " + got[2] + " (want " + grade + ")";
        android.util.Log.i("MotionEmu", "STU8H " + line);
        assertTrue(line, got[0] == floating && got[1] == anchored && got[2] == grade);
    }

    /** A 0.5 s silence mark at 1.0 s on the editor's first clip. Marks are transient (never saved with the project),
     *  so they go on the open editor's clip, where the silence finder puts them. */
    private static void mark(FaditorEditorActivity a) {
        onMain(() -> {
            List<long[]> marks = new ArrayList<>();
            marks.add(new long[]{1000, 1500});
            project(a).getTimeline().getClip(0).setSilenceCandidates(marks);
        });
    }

    private static long clipStart(FaditorEditorActivity a, int i) {
        long[] v = new long[1];
        onMain(() -> v[0] = project(a).getTimeline().getClipStartMs(i));
        return v[0];
    }

    private static int clipCount(FaditorEditorActivity a) {
        int[] v = new int[1];
        onMain(() -> v[0] = project(a).getTimeline().getClipCount());
        return v[0];
    }

    private static int cuts(FaditorEditorActivity a, int i) {
        int[] v = new int[1];
        onMain(() -> v[0] = project(a).getTimeline().getClip(i).getRemovedSpans().size());
        return v[0];
    }

    private static void shot(Fixture f, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(),
                new File(MotionEmu.dir(f.p.getName()), name + ".png"));
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static FaditorProject project(FaditorEditorActivity a) {
        try {
            Field fl = FaditorEditorActivity.class.getDeclaredField("project");
            fl.setAccessible(true);
            return (FaditorProject) fl.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read the project", e);
        }
    }

    private static void invoke(FaditorEditorActivity a, String name, Class<?>[] types, Object... args) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(a, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}

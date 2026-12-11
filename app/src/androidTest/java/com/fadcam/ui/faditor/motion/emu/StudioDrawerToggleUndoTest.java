package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * HYG5-a, STATE row "Drawer toggles and drawer edits are one undo step each", in the real editor: the sound drawer's
 * header toggles (Mute, Lock) are tapped like a finger would (performClick on the button named for TalkBack). Each tap
 * must add exactly ONE undo step named for the toggle, Undo must put the state back, Redo must flip it again. Every
 * drawer builds its toggles through the same ObjectDrawer.buildIconRow, so this covers Hide, Bypass and the rest.
 *
 * <p>Fail-first (12-11): with the undoSink.record call taken out of ObjectDrawer.buildIconRow the test fails
 * ("one undo step per tap": 0). Runs: see the HYG-5 card.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioDrawerToggleUndoTest {

    @Test public void eachDrawerToggleTapIsOneUndoStepAndUndoRedoFlipIt() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        File film = new File(app.getCacheDir(), "hyg5-toggle-film.mp4");
        MotionFootageTransitionTest.film(film);
        File tone = new File(app.getCacheDir(), "hyg5-toggle-tone.wav");
        wav(tone, 3);

        FaditorProject p = new FaditorProject("TEST hyg5 drawer toggles");
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        p.getTimeline().addClip(c);
        p.getTimeline().addAudioClip(new AudioClip(Uri.fromFile(tone), 3000));
        assertTrue("the project saves", storage.save(p));

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("hyg5-drawer-toggles");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            AudioClip ac = project(a).getTimeline().getAudioClips().get(0);
            onMain(() -> callWith(a, "showAudioDrawer", AudioClip.class, ac));
            Thread.sleep(2500);
            shot(dir, "1-sound-drawer");

            flip(a, dir, "Mute", ac::isMuted);
            flip(a, dir, "Lock", ac::isLocked);
        }
    }

    /** Tap the toggle named {@code name}: one undo step, Undo puts it back, Redo flips it again. */
    private static void flip(FaditorEditorActivity a, File dir, String name, BooleanSupplier state) throws Exception {
        View[] b = new View[1];
        onMain(() -> b[0] = byDescription(a.getWindow().getDecorView(), name));
        assertNotNull("the drawer has a '" + name + "' button", b[0]);
        boolean before = state.getAsBoolean();
        int[] n = new int[1];
        onMain(() -> n[0] = undo(a).getUndoCount());
        onMain(() -> b[0].performClick());
        Thread.sleep(800);
        int[] after = new int[1];
        String[] top = new String[1];
        onMain(() -> { after[0] = undo(a).getUndoCount(); top[0] = undo(a).peekUndoDescription(); });
        assertTrue(name + " flipped", state.getAsBoolean() != before);
        assertEquals(name + ": one undo step per tap", n[0] + 1, after[0]);
        assertEquals(name + ": the step is named for the toggle", name, top[0]);
        shot(dir, "2-" + name.toLowerCase() + "-on");

        onMain(() -> call(a, "performUndo"));
        Thread.sleep(800);
        assertEquals(name + ": Undo puts it back", before, state.getAsBoolean());
        onMain(() -> n[0] = undo(a).getUndoCount());
        assertEquals(name + ": Undo took exactly that step", after[0] - 1, n[0]);

        onMain(() -> call(a, "performRedo"));
        Thread.sleep(800);
        assertTrue(name + ": Redo flips it again", state.getAsBoolean() != before);
        onMain(() -> call(a, "performUndo"));
        Thread.sleep(500);
    }

    private static View byDescription(View v, String name) {
        CharSequence d = v.getContentDescription();
        if (d != null && name.contentEquals(d) && v.isShown() && v.hasOnClickListeners()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = byDescription(g.getChildAt(i), name);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** A plain 16-bit mono 48 kHz tone, so the clip has real sound for the drawer to act on. */
    private static void wav(File f, int seconds) throws Exception {
        int rate = 48000, n = rate * seconds;
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) {
            o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + n * 2)); o.writeBytes("WAVEfmt ");
            o.writeInt(Integer.reverseBytes(16)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 1));
            o.writeInt(Integer.reverseBytes(rate)); o.writeInt(Integer.reverseBytes(rate * 2));
            o.writeShort(Short.reverseBytes((short) 2)); o.writeShort(Short.reverseBytes((short) 16));
            o.writeBytes("data"); o.writeInt(Integer.reverseBytes(n * 2));
            for (int i = 0; i < n; i++) o.writeShort(Short.reverseBytes((short) (8000 * Math.sin(2 * Math.PI * 440 * i / rate))));
        }
    }

    private static void shot(File dir, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, name + ".png"));
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static FaditorProject project(FaditorEditorActivity a) { return (FaditorProject) field(a, "project"); }

    private static UndoManager undo(FaditorEditorActivity a) { return (UndoManager) field(a, "undoManager"); }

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

    private static void callWith(FaditorEditorActivity a, String name, Class<?> type, Object arg) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod(name, type);
            m.setAccessible(true);
            m.invoke(a, arg);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}

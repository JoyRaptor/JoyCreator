package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * HYG5-a, STATE row "Drawer edits are one undo step each", the video overlay half, in the real editor. Mask, Chroma and Blend
 * edits are recorded when the drawer closes: each open-edit-close must add exactly ONE step, on every open and not only the
 * first, and closing without a change must add none. The key is switched with the Chroma tab's own tick box; the blend mode is
 * set on the clip while its drawer is open (its picker is a popover). Mask edits go through the same snapshot as the key.
 *
 * <p>Fail-first: the fault branch leaves ObjectDrawer's close hook in place after it ran (the bug fixed 10-16): "first edit: one step expected 1 but was 0" (12-22).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioCompDrawerUndoTest {

    @Test public void eachOverlayDrawerSessionIsOneUndoStep() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "hyg5-comp-film.mp4");
        MotionFootageTransitionTest.film(film);
        FaditorProject p = new FaditorProject("TEST hyg5 overlay drawer");
        Clip spine = new Clip(Uri.fromFile(film), 2000);
        spine.setOutPointMs(1900);
        p.getTimeline().addClip(spine);
        Clip pip = new Clip(Uri.fromFile(film), 2000);
        pip.setOutPointMs(1900);
        pip.setAudioMuted(true);
        pip.setLayerId("pip");
        pip.setOverlayStartMs(0);
        p.getTimeline().addOverlayClip(pip);
        assertTrue("the project saves", new ProjectStorage(app).save(p));

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("hyg5-comp-drawer");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            Clip c = ((FaditorProject) field(a, "project")).getTimeline().getOverlayClips().get(0);

            int n = count(a);
            open(a, c);
            close(a);
            assertEquals("opened and closed, nothing changed: no step", n, count(a));

            open(a, c);
            tapKey(a);
            shot(dir, "1-key-on");
            close(a);
            assertTrue("the key is on", keyOn(c));
            assertEquals("first edit: one step", n + 1, count(a));
            assertEquals("named for the mask and key", a.getString(R.string.faditor_mask_title), top(a));

            open(a, c);
            tapKey(a);
            shot(dir, "2-key-off");
            close(a);
            assertTrue("the key is off again", !keyOn(c));
            assertEquals("the next open's edit: one step more", n + 2, count(a));
            performUndo(a);
            assertTrue("Undo puts the key back on", keyOn(c));
            assertEquals("and took one step", n + 1, count(a));

            String before = c.getOverlayBlendMode();
            open(a, c);
            onMain(() -> c.setOverlayBlendMode("MULTIPLY"));
            close(a);
            assertEquals("a blend mode change: one step", n + 2, count(a));
            assertEquals("named for the blend mode", a.getString(R.string.faditor_blend_title), top(a));
            performUndo(a);
            assertEquals("Undo puts the blend mode back", before, c.getOverlayBlendMode());
        }
    }

    private static void open(FaditorEditorActivity a, Clip c) throws Exception {
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("showPipDrawer", Clip.class, List.class);
                m.setAccessible(true);
                m.invoke(a, c, new ArrayList<>());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not open the overlay's drawer", e);
            }
        });
        Thread.sleep(1500);
    }

    /** The step is recorded when the slide out ends. */
    private static void close(FaditorEditorActivity a) throws Exception {
        onMain(() -> drawer(a).hide());
        Thread.sleep(1500);
    }

    /** The Chroma tab's own on/off tick box. */
    private static void tapKey(FaditorEditorActivity a) throws Exception {
        onMain(() -> drawer(a).showTabTitled(a.getString(R.string.faditor_key_section)));
        Thread.sleep(800);
        View[] box = new View[1];
        onMain(() -> box[0] = tick(drawer(a), a.getString(R.string.faditor_key_enable)));
        assertNotNull("the Chroma tab shows its tick box", box[0]);
        onMain(() -> box[0].performClick());
        Thread.sleep(500);
    }

    private static View tick(View v, String label) {
        if (v instanceof CheckBox && v.isShown() && label.contentEquals(((CheckBox) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = tick(g.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean keyOn(Clip c) {
        return c.getCompositing() != null && c.getCompositing().keyEnabled;
    }

    private static int count(FaditorEditorActivity a) {
        int[] n = new int[1];
        onMain(() -> n[0] = ((UndoManager) field(a, "undoManager")).getUndoCount());
        return n[0];
    }

    private static String top(FaditorEditorActivity a) {
        String[] t = new String[1];
        onMain(() -> t[0] = ((UndoManager) field(a, "undoManager")).peekUndoDescription());
        return t[0];
    }

    private static void performUndo(FaditorEditorActivity a) throws Exception {
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("performUndo");
                m.setAccessible(true);
                m.invoke(a);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not undo", e);
            }
        });
        Thread.sleep(800);
    }

    private static ObjectDrawer drawer(FaditorEditorActivity a) { return (ObjectDrawer) field(a, "objectDrawer"); }

    private static void shot(File dir, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, name + ".png"));
    }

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
}

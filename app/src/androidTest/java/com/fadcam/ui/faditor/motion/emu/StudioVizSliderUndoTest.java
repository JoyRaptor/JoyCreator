package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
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
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.tools.FineSeekBar;
import com.fadcam.ui.faditor.undo.UndoManager;
import com.fadcam.ui.faditor.waveform.WaveformStyleIO;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * HYG5-a, STATE row "Drawer edits are one undo step each", the visualiser half, in the real editor: a TEST project with a
 * visualiser, its style drawer opened, and one of the drawer's sliders dragged by a finger (DOWN, many MOVEs, UP dispatched to
 * the slider itself). The whole drag must be ONE undo step named for the visualiser's style, and Undo must put the style back
 * exactly as it was. Before 10-16 every value the drag passed through was its own step.
 *
 * <p>Fail-first (12-22): with the drag gesture left out of {@code vizGridSlider} (fault branch) the drag is not one step.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioVizSliderUndoTest {

    @Test public void aWholeVisualiserSliderDragIsOneUndoStep() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        File film = new File(app.getCacheDir(), "hyg5-vizslider-film.mp4");
        MotionFootageTransitionTest.film(film);

        FaditorProject p = new FaditorProject("TEST hyg5 viz slider");
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        p.getTimeline().addClip(c);
        WaveformOverlayInstance wf = new WaveformOverlayInstance("hyg5-viz", "joy_retro_grid");
        wf.setAudioSourceRef(c.getId());
        wf.setTimeRange(0, 1900);
        wf.setCenter(0.5f, 0.5f);
        wf.setSize(0.9f, 0.6f);
        p.getTimeline().addWaveformOverlay(wf);
        assertTrue("the project saves", storage.save(p));

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("hyg5-viz-slider");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            Thread.sleep(5000);
            WaveformOverlayInstance live = project(a).getTimeline().getWaveformOverlays().get(0);
            onMain(() -> callWith(a, "showVisualizerStylePicker", WaveformOverlayInstance.class, live));
            Thread.sleep(2500);
            shot(dir, "1-viz-drawer");

            // the lane's sliders (Opacity, Softness, Gain...) are the ones built with the one-step drag; they sit under MORE
            final String gain = a.getString(R.string.studio_viz_gain);
            FineSeekBar[] bar = new FineSeekBar[1];
            onMain(() -> bar[0] = barLabelled(a.getWindow().getDecorView(), gain));
            if (bar[0] == null) {
                onMain(() -> { View more = byText(a.getWindow().getDecorView(), "MORE"); if (more != null) clickUp(more); });
                Thread.sleep(1500);
                onMain(() -> bar[0] = barLabelled(a.getWindow().getDecorView(), gain));
            }
            shot(dir, "1b-lane-sliders");
            assertNotNull("the visualiser drawer shows the lane's '" + gain + "' slider", bar[0]);
            onMain(() -> bar[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, bar[0].getWidth(), bar[0].getHeight()), true));
            Thread.sleep(800);

            String[] before = new String[1];
            int[] n = new int[1];
            onMain(() -> { before[0] = style(a); n[0] = undo(a).getUndoCount(); });
            assertNotNull("the drawer has a working style", before[0]);

            drag(bar[0]);
            Thread.sleep(800);
            shot(dir, "2-after-drag");
            String[] after = new String[1];
            int[] m = new int[1];
            String[] top = new String[1];
            onMain(() -> { after[0] = style(a); m[0] = undo(a).getUndoCount(); top[0] = undo(a).peekUndoDescription(); });
            assertNotEquals("the drag changed the style", before[0], after[0]);
            assertEquals("the whole drag is one undo step", n[0] + 1, m[0]);
            assertEquals("the step is the visualiser's style", a.getString(R.string.studio_undo_viz_style), top[0]);

            onMain(() -> call(a, "performUndo"));
            Thread.sleep(800);
            String[] undone = new String[1];
            onMain(() -> undone[0] = style(a));
            assertEquals("Undo puts the style back exactly", before[0], undone[0]);
            shot(dir, "3-after-undo");
        }
    }

    /** A finger on the slider: down at a quarter, twelve moves, up at three quarters, all on the main thread. */
    private static void drag(FineSeekBar bar) throws Exception {
        long t0 = SystemClock.uptimeMillis();
        float y = bar.getHeight() / 2f;
        float x0 = bar.getWidth() * 0.25f, x1 = bar.getWidth() * 0.75f;
        onMain(() -> bar.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x0, y, 0)));
        for (int i = 1; i <= 12; i++) {
            final float x = x0 + (x1 - x0) * i / 12f;
            final long t = t0 + i * 30L;
            Thread.sleep(30);
            onMain(() -> bar.dispatchTouchEvent(MotionEvent.obtain(t0, t, MotionEvent.ACTION_MOVE, x, y, 0)));
        }
        final long te = t0 + 13 * 30L;
        onMain(() -> bar.dispatchTouchEvent(MotionEvent.obtain(t0, te, MotionEvent.ACTION_UP, x1, y, 0)));
    }

    /** The slider in the same cell as a label reading {@code label} (VizDrawerGrid.slider: label, bar, readout). */
    private static FineSeekBar barLabelled(View v, String label) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            boolean labelled = false;
            FineSeekBar bar = null;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView) c).getText())) labelled = true;
                if (c instanceof FineSeekBar && c.isShown() && c.getWidth() > 0) bar = (FineSeekBar) c;
            }
            if (labelled && bar != null) return bar;
            for (int i = 0; i < g.getChildCount(); i++) {
                FineSeekBar hit = barLabelled(g.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** A shown view whose text starts with {@code words} (case ignored). */
    private static View byText(View v, String words) {
        if (v instanceof android.widget.TextView && v.isShown()) {
            CharSequence t = ((android.widget.TextView) v).getText();
            if (t != null && t.toString().trim().toUpperCase().startsWith(words)) return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = byText(g.getChildAt(i), words);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Click the view or the nearest parent that takes clicks. */
    private static void clickUp(View v) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x.hasOnClickListeners()) { x.performClick(); return; }
        }
    }

    private static String style(FaditorEditorActivity a) {
        Object s = field(a, "visualizerWorkingStyle");
        return s == null ? null : WaveformStyleIO.toJson((com.fadcam.ui.faditor.model.WaveformStyle) s);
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

package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.undo.UndoManager;
import com.google.android.material.slider.Slider;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Speed and Flip in the real editor: whatever a visit to the sheet did, one Undo puts back, and one Redo does again. Until
 * 12-25 every tick of the Speed slider was a step of its own, and "reset" in Flip was two.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSheetUndoTest {
    private FaditorEditorActivity a;

    @Test public void aVisitToASheetIsOneStep() throws Exception {
        FaditorProject p = new FaditorProject("TEST sheet undo");
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST-sheet-undo.mp4");
        MotionFootageTransitionTest.film(film);
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        List<Clip.OpacityKeyframe> keys = new ArrayList<>();
        keys.add(new Clip.OpacityKeyframe(1000, 0.5f));
        c.setOpacityKeyframes(keys);
        p.getTimeline().addClip(c);
        File shots = MotionEmu.dir("sheet-undo");
        try (ActivityScenario<FaditorEditorActivity> sc = StudioSoundOnlyTest.open(p)) {
            sc.onActivity(x -> a = x);
            Thread.sleep(5000);
            int before = steps();

            // speed: a long slow drag, then the pitch box, then away
            call("showSpeedSlider");
            Thread.sleep(1500);
            slide(find(top(), Slider.class));
            float fast = get(() -> clip().getSpeedMultiplier());
            assertTrue("the drag changed the speed: " + fast, Math.abs(fast - 1f) > 0.2f);
            long key = get(() -> clip().getOpacityKeyframes().get(0).timeMs);
            View pitch = get(() -> find(top(), a.getString(R.string.studio_speed_maintain_pitch)));
            assertNotNull("the pitch box", pitch);
            boolean kept = get(() -> clip().isPitchCompensationEnabled());
            onMain(pitch::performClick);
            Thread.sleep(400);
            assertEquals(!kept, get(() -> clip().isPitchCompensationEnabled()));
            MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(shots, "1-speed.png"));
            onMain(() -> sheet().dismiss());
            Thread.sleep(1500);
            assertEquals("the whole visit is one step", before + 1, steps());

            call("performUndo");
            Thread.sleep(800);
            assertEquals("back to the speed it had", 1f, get(() -> clip().getSpeedMultiplier()), 0f);
            assertEquals("and the pitch", kept, get(() -> clip().isPitchCompensationEnabled()));
            assertEquals("and the key", 1000L, (long) get(() -> clip().getOpacityKeyframes().get(0).timeMs));
            call("performRedo");
            Thread.sleep(800);
            assertEquals(fast, get(() -> clip().getSpeedMultiplier()), 0f);
            assertEquals(!kept, get(() -> clip().isPitchCompensationEnabled()));
            assertEquals(key, (long) get(() -> clip().getOpacityKeyframes().get(0).timeMs));

            // a look at the sheet that changes nothing is no step
            call("showSpeedSlider");
            Thread.sleep(1200);
            onMain(() -> sheet().dismiss());
            Thread.sleep(1000);
            assertEquals("looking is no step", before + 1, steps());

            // flip: both at once, by Reset
            onMain(() -> {
                clip().setFlipHorizontal(true);
                clip().setFlipVertical(true);
            });
            call("showFlipPicker");
            Thread.sleep(1200);
            View reset = get(() -> find(top(), a.getString(R.string.studio_sheet_reset)));
            assertNotNull("Reset", reset);
            onMain(() -> click(reset));
            Thread.sleep(1200);
            assertFalse(get(() -> clip().isFlipHorizontal() || clip().isFlipVertical()));
            assertEquals("resetting both is one step", before + 2, steps());
            call("performUndo");
            Thread.sleep(800);
            assertTrue("both are back", get(() -> clip().isFlipHorizontal() && clip().isFlipVertical()));
        }
    }

    /** From the middle to three quarters, in twenty small moves. */
    private void slide(Slider s) throws Exception {
        assertNotNull("the slider", s);
        long t = SystemClock.uptimeMillis();
        float y = s.getHeight() / 2f, x0 = s.getWidth() * 0.4f, x1 = s.getWidth() * 0.75f;
        for (int i = 0; i <= 21; i++) {
            int act = i == 0 ? MotionEvent.ACTION_DOWN : i == 21 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            float x = x0 + (x1 - x0) * Math.min(i, 20) / 20f;
            onMain(() -> {
                MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, x, y, 0);
                s.dispatchTouchEvent(e);
                e.recycle();
            });
            Thread.sleep(40);
        }
        Thread.sleep(500);
    }

    private Clip clip() { return ((FaditorProject) field("project")).getTimeline().getClip(0); }

    private int steps() { return get(() -> ((UndoManager) field("undoManager")).getUndoCount()); }

    private DialogFragment sheet() {
        for (androidx.fragment.app.Fragment f : a.getSupportFragmentManager().getFragments()) {
            if (f instanceof DialogFragment && ((DialogFragment) f).getDialog() != null) return (DialogFragment) f;
        }
        throw new AssertionError("no sheet is open");
    }

    private View top() { return sheet().getDialog().getWindow().getDecorView(); }

    private static void click(View v) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x.hasOnClickListeners()) { x.performClick(); return; }
        }
        throw new AssertionError("nothing takes the tap");
    }

    private static <T extends View> T find(View in, Class<T> kind) {
        if (kind.isInstance(in)) return kind.cast(in);
        for (int i = 0; in instanceof ViewGroup && i < ((ViewGroup) in).getChildCount(); i++) {
            T t = find(((ViewGroup) in).getChildAt(i), kind);
            if (t != null) return t;
        }
        return null;
    }

    private static View find(View in, String text) {
        if (in instanceof TextView && in.isShown() && text.contentEquals(((TextView) in).getText())) return in;
        for (int i = 0; in instanceof ViewGroup && i < ((ViewGroup) in).getChildCount(); i++) {
            View t = find(((ViewGroup) in).getChildAt(i), text);
            if (t != null) return t;
        }
        return null;
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static <T> T get(Supplier<T> s) {
        Object[] out = new Object[1];
        onMain(() -> out[0] = s.get());
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }

    private Object field(String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    private void call(String name) {
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
                m.setAccessible(true);
                m.invoke(a);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(name, e);
            }
        });
    }
}

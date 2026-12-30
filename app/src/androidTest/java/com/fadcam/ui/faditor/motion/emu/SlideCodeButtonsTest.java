package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The three buttons under the Slide code sheet's box, Copy all, Paste &amp; replace and Apply: each whole on the screen
 * without sliding anything, on a small phone, with the largest letters, upright and sideways, and Apply answers a finger.
 * With the usual letters they stand in one line at the right, as they always did. No film is made: FFmpeg crashes this emulator.
 */
@RunWith(AndroidJUnit4.class)
public final class SlideCodeButtonsTest {

    private Context app;
    private String wasLetters, wasTurning, wasTurned;

    @Before public void before() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        wasLetters = shell("settings get system font_scale").trim();
        wasTurning = shell("settings get system accelerometer_rotation").trim();
        wasTurned = shell("settings get system user_rotation").trim();
    }

    @After public void usual() throws Exception {
        try {
            MotionEmu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
            Thread.sleep(1000);
            MotionEmu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_UNFREEZE);
            if (wasTurned.matches("\\d+")) shell("settings put system user_rotation " + wasTurned);
            if (wasTurning.matches("\\d+")) shell("settings put system accelerometer_rotation " + wasTurning);
        } finally {
            try {
                shell(wasLetters.isEmpty() || wasLetters.equals("null") ? "settings delete system font_scale"
                        : "settings put system font_scale " + wasLetters);
            } finally {
                try { shell("wm size reset"); } finally { shell("wm density reset"); }
            }
        }
        Thread.sleep(2500);
    }

    @Test public void withTheUsualLettersTheyStandInOneLineAtTheRight() throws Exception {
        FaditorEditorActivity a = open(project("TEST slide buttons usual"));
        try {
            fullScreenCard(a);
            sheet(a);
            shot("60-usual-letters");
            Rect copy = whole(a, R.string.studio_slidecode_copy_all), paste = whole(a, R.string.studio_slidecode_paste_replace),
                    apply = whole(a, R.string.studio_slidecode_apply), box = on(a, box(a));
            assertTrue("one line: " + copy + paste + apply, copy.top == paste.top && paste.top == apply.top);
            assertTrue("in their order: " + copy + paste + apply, copy.right <= paste.left && paste.right <= apply.left);
            assertEquals("Apply ends where the box ends", box.right, apply.right);
            float dp = app.getResources().getDisplayMetrics().density;
            assertEquals("the box is as tall as it was", Math.round(340 * dp), box.height(), 1);
            assertTrue("the buttons under the box: " + box + apply, apply.top >= box.bottom + Math.round(12 * dp) - 1);
            MotionEmu.log("slide code usual: box " + box + ", copy " + copy + ", paste " + paste + ", apply " + apply + " on " + screen());
            applies(a);
        } finally {
            close(a);
        }
    }

    @Test public void onASmallPhoneWithTheLargestLettersApplyIsOnTheScreen() throws Exception {
        small();
        FaditorEditorActivity a = open(project("TEST slide buttons large"));
        try {
            fullScreenCard(a);
            sheet(a);
            shot("61-small-phone-largest-letters");
            assertEquals("the letters", 2f, a.getResources().getConfiguration().fontScale, 0.01f);
            threeWhole(a, "upright");
            applies(a);
        } finally {
            close(a);
        }
    }

    @Test public void sidewaysOnASmallPhoneWithTheLargestLettersApplyIsOnTheScreen() throws Exception {
        small();
        FaditorEditorActivity a = open(project("TEST slide buttons sideways"));
        liesDown();
        a = editor(40);
        try {
            fullScreenCard(a);
            sheet(a);
            shot("62-small-phone-largest-letters-sideways");
            Point p = screen();
            assertTrue("the screen lies: " + p, p.x > p.y);
            threeWhole(a, "sideways");
            assertTrue("something of the box is still seen: " + on(a, box(a)), on(a, box(a)).height() >= 24 * app.getResources().getDisplayMetrics().density);
            applies(a);
        } finally {
            close(a);
        }
    }

    // ── the steps ──

    /** 360 x 640 dp, and letters twice their size. */
    private void small() throws Exception {
        shell("wm size 720x1280");
        shell("wm density 320");
        shell("settings put system font_scale 2.0");
        Thread.sleep(4000);
    }

    /** Asked with the editor in front, and asked again until the screen lies and stays lying: one ask can be lost. */
    private void liesDown() throws Exception {
        long end = SystemClock.uptimeMillis() + 60_000, next = 0, since = 0;
        while (true) {
            long now = SystemClock.uptimeMillis();
            Point p = screen();
            if (p.x > p.y) {
                if (since == 0) since = now;
                if (now - since >= 3000) break;
            } else {
                since = 0;
                if (now >= next) {
                    assertTrue("the screen lies down within a minute", now < end);
                    MotionEmu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_90);
                    next = now + 4000;
                }
            }
            Thread.sleep(200);
        }
        Thread.sleep(3000);
    }

    private Point screen() {
        Point p = new Point();
        app.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(p);
        return p;
    }

    private void threeWhole(FaditorEditorActivity a, String where) {
        for (int words : new int[]{R.string.studio_slidecode_copy_all, R.string.studio_slidecode_paste_replace, R.string.studio_slidecode_apply}) {
            Rect r = whole(a, words);
            MotionEmu.log("slide code " + where + ": " + app.getString(words) + " at " + r + " on " + screen());
        }
    }

    /** Where the button with these words is on the screen; fails unless all of it is seen, over the phone's own bar, its words not cut. */
    private Rect whole(FaditorEditorActivity a, int words) {
        String say = app.getString(words);
        AtomicReference<Rect> at = new AtomicReference<>();
        AtomicReference<String> wrong = new AtomicReference<>();
        DialogFragment sheet = sheetOf(a);
        onMain(() -> {
            TextView v = button(sheet.getView(), say);
            if (v == null) { wrong.set("is not in the sheet"); return; }
            Rect seen = new Rect();
            boolean any = v.isShown() && v.getGlobalVisibleRect(seen);
            int[] xy = new int[2];
            v.getLocationOnScreen(xy);
            Rect all = new Rect(xy[0], xy[1], xy[0] + v.getWidth(), xy[1] + v.getHeight());
            at.set(all);
            Point p = screen();
            Dialog d = sheet.getDialog();
            WindowInsets in = d == null || d.getWindow() == null ? null : d.getWindow().getDecorView().getRootWindowInsets();
            int bar = in == null ? 0 : in.getSystemWindowInsetBottom();
            android.text.Layout l = v.getLayout();
            float dp = app.getResources().getDisplayMetrics().density;
            if (!any || seen.width() < v.getWidth() || seen.height() < v.getHeight()) wrong.set("is not whole in its sheet: " + all + ", seen " + (any ? seen : "nothing"));
            else if (all.left < 0 || all.top < 0 || all.right > p.x || all.bottom > p.y - bar) wrong.set("is off the screen: " + all + " on " + p + ", the phone's bar " + bar);
            else if (all.width() < 48 * dp || all.height() < 36 * dp) wrong.set("is too small for a finger: " + all);
            else if (l == null || l.getLineCount() != 1 || l.getEllipsisCount(0) > 0
                    || l.getLineMax(0) > v.getWidth() - v.getCompoundPaddingLeft() - v.getCompoundPaddingRight() + 1) wrong.set("has its words cut: " + all);
        });
        if (wrong.get() != null) {
            try { shot("never-whole"); } catch (Exception ignored) { }
            throw new AssertionError("\"" + say + "\" " + wrong.get());
        }
        return at.get();
    }

    /** A finger on the middle of Apply: what was typed goes into the film and the sheet closes. */
    private void applies(FaditorEditorActivity a) throws Exception {
        String plain = written(a);
        EditText box = box(a);
        AtomicReference<String> typed = new AtomicReference<>();
        onMain(() -> {
            box.getText().insert(0, "<!-- mine -->");
            typed.set(box.getText().toString());
        });
        Rect r = whole(a, R.string.studio_slidecode_apply);
        tap(r.centerX(), r.centerY());
        for (int i = 0; i < 40 && !typed.get().equals(written(a)); i++) Thread.sleep(250);
        assertTrue("the film had not changed before", !plain.equals(typed.get()));
        assertEquals("a finger on Apply puts it in the film", typed.get(), written(a));
        for (int i = 0; i < 20 && a.getSupportFragmentManager().findFragmentByTag("slideCode") != null; i++) Thread.sleep(250);
        assertTrue("and the sheet is closed", a.getSupportFragmentManager().findFragmentByTag("slideCode") == null);
    }

    private static void tap(float x, float y) {
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            assertTrue("the phone took the finger", MotionEmu.ins().getUiAutomation().injectInputEvent(e, true));
            e.recycle();
            SystemClock.sleep(60);
        }
    }

    // ── the pieces ──

    private static DialogFragment sheetOf(FaditorEditorActivity a) {
        Fragment f = a.getSupportFragmentManager().findFragmentByTag("slideCode");
        assertTrue("the sheet is open", f instanceof DialogFragment && f.getView() != null);
        return (DialogFragment) f;
    }

    private static TextView button(View v, String words) {
        if (v instanceof TextView && !(v instanceof EditText) && words.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            TextView t = button(((ViewGroup) v).getChildAt(i), words);
            if (t != null) return t;
        }
        return null;
    }

    private static EditText box(FaditorEditorActivity a) {
        AtomicReference<EditText> got = new AtomicReference<>();
        edit(sheetOf(a).getView(), got);
        assertNotNull("the box is there", got.get());
        return got.get();
    }

    private static void edit(View v, AtomicReference<EditText> into) {
        if (v instanceof EditText) into.set((EditText) v);
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) edit(((ViewGroup) v).getChildAt(i), into);
    }

    /** What is seen of it, on the screen. */
    private static Rect on(FaditorEditorActivity a, View v) {
        AtomicReference<Rect> r = new AtomicReference<>(new Rect());
        onMain(() -> {
            Rect seen = new Rect();
            if (v.isShown() && v.getGlobalVisibleRect(seen)) r.set(seen);
        });
        return r.get();
    }

    private static void sheet(FaditorEditorActivity a) throws Exception {
        onMain(() -> invoke(a, "showSlideCodeSheet", new Class<?>[]{Clip.class}, fullCard(a)));
        for (int i = 0; i < 60; i++) {
            Fragment f = a.getSupportFragmentManager().findFragmentByTag("slideCode");
            if (f != null && f.getView() != null && f.getView().isShown()) break;
            Thread.sleep(250);
        }
        sheetOf(a);
        Thread.sleep(2500);
    }

    private static String card(String words) {
        return "<!doctype html>\n<html><head><meta charset=\"utf-8\"><style>html,body{margin:0;color:#fff}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden;background:#222}#label{font-size:150px}</style></head><body><div id=\"stage\">"
                + "<div id=\"label\">" + words + "</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    private FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject(name);
        File media = new File(new ProjectStorage(app).projectDir(p.getId()), "media");
        assertTrue(media.isDirectory() || media.mkdirs());
        File f = new File(media, "TEST_slide_buttons.mp4");
        MotionFootageTransitionTest.film(f, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(f), 3000);
        c.setOutPointMs(3000);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        return p;
    }

    /** A full-screen card, and no film made of it: FFmpeg's ARM code crashes this kind of emulator. */
    private static void fullScreenCard(FaditorEditorActivity a) throws Exception {
        java.util.concurrent.ExecutorService none = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS, new LinkedBlockingQueue<>()) {
            @Override public void execute(Runnable r) { }
        };
        onMain(() -> {
            set(a, "slideRenderExecutor", none);
            invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, card("Hello there"), "test", false);
        });
        Thread.sleep(2000);
    }

    private static Clip fullCard(FaditorEditorActivity a) {
        for (int i = 0; i < now(a).getTimeline().getClipCount(); i++) {
            if (now(a).getTimeline().getClip(i).isGeneratedSlide()) return now(a).getTimeline().getClip(i);
        }
        throw new AssertionError("no full-screen card in the film");
    }

    private static String written(FaditorEditorActivity a) throws Exception {
        return new String(Files.readAllBytes(new File(Uri.parse(fullCard(a).getGeneratedSource().htmlUri).getPath()).toPath()), StandardCharsets.UTF_8);
    }

    private static FaditorProject now(FaditorEditorActivity a) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            return (FaditorProject) f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void set(FaditorEditorActivity a, String name, Object to) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(a, to);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private FaditorEditorActivity open(FaditorProject p) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return editor(80);
    }

    /** The editor that stands in front now: a screen that turns makes it anew. */
    private static FaditorEditorActivity editor(int quarters) throws Exception {
        AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
        for (int i = 0; i < quarters && found.get() == null; i++) {
            Thread.sleep(250);
            onMain(() -> {
                for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (x instanceof FaditorEditorActivity) found.set((FaditorEditorActivity) x);
                }
            });
        }
        assertTrue("the editor is in front", found.get() != null);
        Thread.sleep(5000);
        return found.get();
    }

    private static void close(FaditorEditorActivity a) throws Exception {
        onMain(a::finish);
        Thread.sleep(2000);
    }

    private static void shot(String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(MotionEmu.dir("slide-buttons"), name + ".png"));
    }

    /** Through the one gate for a screen's size: on a real phone a change skips the test and a "reset" does nothing. */
    private static String shell(String command) throws Exception {
        String run = cc.joycreator.ScreenSize.filter(command, cc.joycreator.ScreenSize.emulator(), SlideCodeButtonsTest::raw);
        return run == null ? "" : raw(run);
    }

    private static String raw(String command) {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(MotionEmu.ins().getUiAutomation().executeShellCommand(command))) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) {
            throw new AssertionError(command, e);
        }
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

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

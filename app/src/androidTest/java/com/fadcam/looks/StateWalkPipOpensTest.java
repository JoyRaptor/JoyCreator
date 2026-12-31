package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk (STU-pipfilter): a project opens, paused, on a small picture: without a look, with one, with an effect card, bent. Nothing is
 * touched. It comes, it does not go again while the composite takes it over, and it stands as it does once the playhead has been moved;
 * the same after leaving the app and coming back.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipOpensTest {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;
    /** From here on the picture stands still. */
    private static final int LONG = 12_000;

    private interface Does { void run() throws Exception; }

    /** The screen, as often as the device gives it, from before {@code does} until {@code LONG} after it began. */
    private static List<Bitmap> during(StateWalkMaskHand h, Does does) throws Exception {
        List<Bitmap> shots = new ArrayList<>();
        boolean[] end = {false};
        Thread eye = new Thread(() -> {
            while (!end[0]) {
                Bitmap s = null;
                try { s = Look.ins().getUiAutomation().takeScreenshot(); } catch (RuntimeException ignored) { }
                if (s != null) {
                    Bitmap soft = s.copy(Bitmap.Config.ARGB_8888, false);
                    synchronized (shots) { shots.add(Bitmap.createScaledBitmap(soft, soft.getWidth() / 4, soft.getHeight() / 4, true)); }
                }
                Look.sleep(20);
            }
        });
        long from = System.currentTimeMillis();
        eye.start();
        try {
            does.run();
            while (System.currentTimeMillis() - from < LONG) Look.sleep(200);
        } finally {
            end[0] = true;
            eye.join(10_000);
        }
        return shots;
    }

    /** Once there, the small picture stays; {@code shots} begin with the film alone. */
    private static void stays(StateWalkMaskHand h, String name, List<Bitmap> shots) throws Exception {
        android.graphics.Rect c = h.canvas();
        StringBuilder line = new StringBuilder();
        boolean seen = false;
        int gone = -1;
        for (int i = 0; i < shots.size(); i++) {
            Bitmap s = shots.get(i);
            int at = s.getPixel((c.left + (int) (c.width() * 0.4)) / 4, (c.top + c.height() / 2) / 4);
            boolean there = StateWalkPipLookTest.far(at, StateWalkMaskHand.BLUE) > 40 && StateWalkPipLookTest.far(at, 0xFF000000) > 40;
            line.append(there ? '#' : '.');
            if (seen && !there && gone < 0) gone = i;
            seen |= there;
        }
        h.look.info(name + ": the small picture on " + shots.size() + " screens one after another: " + line);
        if (gone >= 0) for (int i = Math.max(0, gone - 1); i <= Math.min(shots.size() - 1, gone + 1); i++) h.save(shots.get(i), name + "-gone-" + i);
        if (!seen) throw new AssertionError(name + ": the small picture never came");
        if (gone >= 0) throw new AssertionError(name + ": the small picture was gone again on screen " + gone + " of " + shots.size());
    }

    private static FaditorProject project(String as, boolean look) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("opens on " + as + look, 1000);
        StateWalkPipLookTest.small(p, as, 0, look);
        return p;
    }

    @Test public void aSmallPictureIsThereUntouched() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-opens")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            Bitmap[] plain = {null};
            for (String as : new String[]{"plain-still", "looked-still", "cards-still", "bent-still"}) {
                h.open(StateWalkMaskHand.film("nothing small", 1000));   // so that every screen before it shows the film alone
                boolean look = as.startsWith("looked");
                List<Bitmap> opening = during(h, () -> h.open(project(as, look)));
                Bitmap untouched = h.glance();
                h.save(untouched, as + "-untouched");
                h.look.step(as + "-stays-while-it-opens", () -> stays(h, as, opening));
                List<Bitmap> back = during(h, () -> {
                    Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                    Look.sleep(3000);
                    for (ActivityManager.AppTask t : ((ActivityManager) Look.app().getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks()) {
                        if (t.getTaskInfo().id == h.a.getTaskId()) t.moveToFront();
                    }
                    Look.sleep(6000);
                });
                Bitmap returned = h.glance();
                h.save(returned, as + "-returned");
                h.look.info(as + ": " + back.size() + " screens while leaving and coming back");
                Bitmap touched = e.see(400, as + "-touched");
                if (as.equals("plain-still")) plain[0] = touched;
                h.look.step(as + "-untouched-as-touched", () -> h.same(as + ", untouched", untouched, touched));
                h.look.step(as + "-back-as-before", () -> h.same(as + ", back in the app", returned, touched));
                if (look) h.look.step(as + "-has-its-look", () -> new StateWalkPipLookTest().shows(h, as + ", untouched", as, plain[0], untouched, StateWalkMaskHand.BLUE));
                if (as.startsWith("cards")) h.look.step(as + "-is-grey", () -> StateWalkPipLookTest.grey(h, as + ", untouched", untouched, plain[0]));
                if (as.startsWith("bent")) h.look.step(as + "-is-bent", () -> {
                    if (StateWalkMaskHand.off(untouched, plain[0]) < 0.01) throw new AssertionError("the picture is not bent");
                });
            }
            h.end();
        }
    }
}
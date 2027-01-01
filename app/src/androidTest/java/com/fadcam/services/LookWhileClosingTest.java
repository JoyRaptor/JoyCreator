package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.TextureView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.media.FileLine;

import cc.joycreator.fleet.PhoneCamera;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * CAP-filmfield: the camera's picture is asked for, or left, while the film of the last take is still being closed on a slow storage.
 * Capture waits for that by itself (CAP-oldstill); the page of several phones does not, and it is what counts here (the
 * classic camera page does not either, but it goes). The old recorder.
 */
@RunWith(AndroidJUnit4.class)
public class LookWhileClosingTest {
    private static final String TAG = "FilmField";
    private TakeTrouble t;
    private HandlerThread looks;
    private ImageReader page;
    private final AtomicInteger drawn = new AtomicInteger();

    @Before public void ready() {
        t = new TakeTrouble();
        t.rig.recorder.want(true);
        looks = new HandlerThread("page");
        looks.start();
        page = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 3);
        page.setOnImageAvailableListener(r -> {
            Image seen = r.acquireLatestImage();
            if (seen != null) seen.close();
            drawn.incrementAndGet();
        }, new Handler(looks.getLooper()));
    }

    @After public void back() {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, RecordingService.class));
        SystemClock.sleep(2000);
        page.close();
        looks.quitSafely();
        t.back();
    }

    /** Asked for once while the film closes: it is there when the film is closed, and it moves. */
    @Test public void askedFor() throws Exception {
        Object work = stoppedSlow();
        look(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        closed(work);
        moves("asked for while the film closed");
        whole(1);
    }

    /** Asked for, left and asked for again; then a take, which needs the camera that the picture has. */
    @Test public void leftAndAskedForAgain() throws Exception {
        Object work = stoppedSlow();
        look(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        SystemClock.sleep(1500);
        look(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
        SystemClock.sleep(1500);
        look(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        closed(work);
        moves("left and asked for again");
        begin();
        SystemClock.sleep(6000);
        t.go(true, false);
        SystemClock.sleep(8000);
        whole(2);
    }

    /** Asked for and left: when the film is closed nobody looks, and the service goes. */
    @Test public void left() throws Exception {
        Object work = stoppedSlow();
        look(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        SystemClock.sleep(1500);
        look(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
        closed(work);
        boolean gone = t.until(10, () -> {
            try {
                TakeTrouble.service(RecordingService.class);
                return false;
            } catch (AssertionError none) {
                return true;
            }
        });
        whole(1);
        assertTrue("the service stays though nobody looks", gone);
    }

    /**
     * The page of several phones, by its own way of asking (PhoneCamera): it is open when the take ends, asks for the picture by itself
     * a moment later, and believes the recorder when that says the picture is on.
     */
    @Test public void theSeveralPhonesPage() throws Exception {
        PhoneCamera[] phones = {null};
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            phones[0] = new PhoneCamera(t.rig.app, new TextureView(t.rig.app), new PhoneCamera.Listener() {
                @Override public void onCameraChanged() { }
                @Override public void onTakeWritten() { }
            });
            phones[0].open();
            // No window here: the place to draw in is this test's own, so that it can count what comes.
            set(phones[0], "surface", page.getSurface());
            set(phones[0], "w", 720);
            set(phones[0], "h", 1280);
        });
        try {
            Object work = stoppedSlow();
            closed(work);
            Log.i(TAG, "PHONES | the page believes that its picture is on: " + phones[0].previewOn());
            moves("the page of several phones");
            whole(1);
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(phones[0]::close);
        }
    }

    // ----

    private static void set(Object of, String name, Object to) {
        try {
            Field f = of.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(of, to);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private Object stoppedSlow() throws Exception {
        begin();
        SystemClock.sleep(6000);
        Object work = TakeTrouble.camera();
        FileLine line = line(TakeTrouble.film(true), 4);
        assertNotNull("the film's own file line", line);
        line.then(() -> SystemClock.sleep(15_000));
        t.go(true, false);
        assertTrue("the take goes on", t.until(10, () -> !t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(2000);
        assertTrue("the film is closed already, so this shows nothing", closes(work));
        return work;
    }

    private void closed(Object work) throws Exception {
        assertTrue("the film was closed too soon for this", closes(work));
        assertTrue("the film is never closed", t.until(40, () -> !closes(work)));
        SystemClock.sleep(2500);
        Log.i(TAG, "CLOSED | pictures on the page so far " + drawn.get());
    }

    private static boolean closes(Object work) throws Exception { return (boolean) TakeTrouble.field(work, "puttingAway"); }

    private void moves(String how) throws Exception {
        int then = drawn.get();
        boolean yes = t.until(12, () -> drawn.get() > then + 20);
        Log.i(TAG, "PICTURE | " + how + " | drawn since the film is closed " + (drawn.get() - then));
        assertTrue("the picture stands or is away: " + how, yes);
    }

    private void whole(int takes) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "FILMS | " + all);
        assertEquals("the takes: " + all, takes, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + p, p.pictureTo > 4 && p.soundTo > 4);
    }

    private void look(String what) {
        Intent i = new Intent(t.rig.app, RecordingService.class).setAction(what);
        if (Constants.INTENT_ACTION_START_PREVIEW_ONLY.equals(what)) {
            i.putExtra("SURFACE", page.getSurface()).putExtra("SURFACE_WIDTH", 720).putExtra("SURFACE_HEIGHT", 1280);
        }
        t.rig.app.startService(i);
    }

    private void begin() throws Exception {
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress()
                && t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0) > 0));
    }

    private static FileLine line(Object in, int deep) throws Exception {
        if (in instanceof FileLine) return (FileLine) in;
        if (in == null || deep == 0 || !in.getClass().getName().startsWith("com.fadcam")) return null;
        for (Field f : in.getClass().getDeclaredFields()) {
            if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            FileLine found = line(f.get(in), deep - 1);
            if (found != null) return found;
        }
        return null;
    }
}

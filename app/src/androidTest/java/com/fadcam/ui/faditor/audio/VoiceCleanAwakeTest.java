package com.fadcam.ui.faditor.audio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * VOX-1g: a voice clean-up keeps the phone awake. With the screen off a phone goes to sleep, whatever service is running, unless a wake
 * lock is held. Held while a clean-up waits or runs; let go at its end, by Cancel, when it fails, and when it has not moved for long.
 * When Android says that the service's time is up, the work is kept and the person is told; it is held again once the app is in front.
 *
 * <p>Asked for through the same call as the button. The clean-ups here never reach FFmpeg, which this emulator cannot run: the one worker
 * is kept busy, so each waits its turn until it is stopped.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class VoiceCleanAwakeTest {
    private static final String LOCK = "JoyCreator:voiceClean";

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File project = new File(app.getCacheDir(), "TEST-voice-awake");
    private final CountDownLatch turn = new CountDownLatch(1);

    @Before public void theWorkerIsBusy() throws Exception {
        assertTrue(project.isDirectory() || project.mkdirs());
        assertFalse("nothing else is being cleaned", VoiceCleanService.isRunning());
        Field f = VoiceCleanBake.class.getDeclaredField("WORKER");
        f.setAccessible(true);
        ((ExecutorService) f.get(null)).execute(() -> {
            try { turn.await(3, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
        });
    }

    @After public void back() {
        VoiceCleanBake.cancelAll();
        turn.countDown();
        until(20_000, () -> !VoiceCleanService.isRunning());
        drop(project);
    }

    private static void drop(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) drop(x);
        f.delete();
    }

    private interface Ask { boolean yes() throws Exception; }

    private static boolean until(long ms, Ask a) {
        long end = SystemClock.uptimeMillis() + ms;
        while (true) {
            try { if (a.yes()) return true; } catch (Exception e) { throw new AssertionError(e); }
            if (SystemClock.uptimeMillis() > end) return false;
            SystemClock.sleep(200);
        }
    }

    /** What the phone itself says is keeping it awake. */
    private static boolean awake() throws Exception {
        boolean held = false;
        try (ParcelFileDescriptor p = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("dumpsys power");
             BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(p.getFileDescriptor())))) {
            for (String line; (line = r.readLine()) != null; ) if (line.contains("PARTIAL_WAKE_LOCK") && line.contains(LOCK)) held = true;
        }
        return held;
    }

    private static void set(String field, Object value) throws Exception {
        Field f = VoiceCleanService.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    /** Remove background noise, as its button asks for it. What the person is told at the end comes into the answer. */
    private AtomicReference<String> cleanUp(String name) throws Exception {
        AtomicReference<String> said = new AtomicReference<>();
        File sound = new File(project, name + ".wav");
        Files.write(sound.toPath(), new byte[4096]);
        new BakedAudioCache(app).bakeAsync(project, new BakedAudioCache.Request(Uri.fromFile(sound), 0, 60_000, VoiceCleanChains.NOISE), null,
                (result, error) -> said.set(String.valueOf(error)));
        return said;
    }

    @Test public void heldUntilTheLastOneEnds() throws Exception {
        assertFalse("held before anything runs", awake());
        AtomicReference<String> one = cleanUp("one");
        assertTrue("the phone may go to sleep in the middle of a clean-up", until(5000, VoiceCleanAwakeTest::awake));
        AtomicReference<String> two = cleanUp("two");
        VoiceCleanBake.cancelAll();                                // (both end without a result, as those of a broken file do)
        turn.countDown();
        assertTrue("both end", until(30_000, () -> one.get() != null && two.get() != null));
        assertTrue("still held with nothing running", until(5000, () -> !awake()));
    }

    @Test public void letGoByCancel() throws Exception {
        AtomicReference<String> said = cleanUp("cancelled");
        assertTrue("the phone may go to sleep in the middle of a clean-up", until(5000, VoiceCleanAwakeTest::awake));
        app.startForegroundService(new Intent(app, VoiceCleanService.class).setAction(VoiceCleanService.ACTION_CANCEL));   // the notice's Cancel
        SystemClock.sleep(2000);
        turn.countDown();
        assertTrue("Cancel ends it", until(20_000, () -> said.get() != null));
        assertTrue("it says so: " + said, said.get().contains("was cancelled"));
        assertTrue("still held after Cancel", until(5000, () -> !awake()));
    }

    @Test public void oneThatStandsStillLetsGoAndHoldsAgainWhenItMoves() throws Exception {
        cleanUp("first");
        assertTrue("the phone may go to sleep in the middle of a clean-up", until(5000, VoiceCleanAwakeTest::awake));
        set("awakeMs", 4000L);
        try {
            for (int i = 1; i <= 10; i++) { SystemClock.sleep(700); VoiceCleanService.progress(app, 0.001f * i); }
            assertTrue("let go though it moves on", awake());
            assertTrue("held for ever by one that stands still", until(8000, () -> !awake()));
            VoiceCleanService.progress(app, 0.5f);
            assertTrue("not held when it moves again", until(3000, VoiceCleanAwakeTest::awake));
        } finally {
            set("awakeMs", 15 * 60_000L);
        }
    }

    /** Android 15 and later: six hours in a day. This emulator is older and never says so, so what the service then does is asked for here. */
    @Test public void theTimeIsUpAndTheWorkIsKept() throws Exception {
        assertNotNull(VoiceCleanService.class.getDeclaredMethod("onTimeout", int.class, int.class));
        AtomicReference<String> said = cleanUp("long");
        assertTrue("held", until(5000, VoiceCleanAwakeTest::awake));
        set("frontForTests", false);
        try {
            Method m = VoiceCleanService.class.getDeclaredMethod("timeIsUp", Context.class);
            m.setAccessible(true);
            m.invoke(null, app);
            assertTrue("held after the time is up", until(3000, () -> !awake()));
            String words = app.getString(app.getResources().getIdentifier("voice_clean_time_up", "string", app.getPackageName()));
            assertTrue("nobody is told", until(5000, () -> notices().contains(words)));
            VoiceCleanService.progress(app, 0.4f);
            SystemClock.sleep(1500);
            assertFalse("held again behind Android's back", awake());
            assertNull("the work is thrown away: " + said, said.get());
            assertTrue("the work is thrown away", VoiceCleanService.isRunning());

            set("frontForTests", true);
            VoiceCleanService.progress(app, 0.5f);
            assertTrue("with the app in front it is not held again", until(3000, VoiceCleanAwakeTest::awake));
            assertTrue("the notice stays though it goes on", until(3000, () -> !notices().contains(words)));
        } finally {
            set("frontForTests", null);
        }
    }

    private String notices() {
        StringBuilder s = new StringBuilder();
        for (StatusBarNotification n : ((NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications()) {
            s.append(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)).append('\n');
        }
        return s.toString();
    }
}

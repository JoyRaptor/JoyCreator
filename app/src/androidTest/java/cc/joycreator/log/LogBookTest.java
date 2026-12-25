package cc.joycreator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;
import android.os.Looper;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.Log;
import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** The debug log's file: begun with the app, kept short, cleaned when old, and never in the app's way when it cannot be written. */
@RunWith(AndroidJUnit4.class)
public class LogBookTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();

    @Before public void off() {
        setting(false);
        LogBook.on(false);
        LogBook.app = app;
        LogBook.delete(app, LogBook.all(app).keySet());
    }

    /** One of the lines the app really has (FragmentNav): of any other no word is kept. */
    private static final String LINE = "prewarmFragmentIfMissing: Failed for position ";

    @After public void offAgain() { off(); }

    @Test public void theAppStartsItAndItGoesOnAfterARestart() {
        assertTrue("FadCamApplication started it", LogBook.started);
        setting(true);
        restart(app);
        Log.w("FragmentNav", LINE + 11);
        holds(LINE + 11);
        restart(app);                                        // the app is opened again another day
        Log.w("FragmentNav", LINE + 12);
        holds(LINE + 12);
        assertTrue("what was there stays", LogBook.read(app).contains(LINE + 11));
        setting(false);
        restart(app);
        Log.w("FragmentNav", LINE + 13);
        SystemClock.sleep(1500);
        assertFalse("off stays off", LogBook.read(app).contains("position 13"));
    }

    /** A full phone, a card that is gone, a provider that throws: the start takes no time and the app goes on. */
    @Test public void aPlaceThatCannotBeWrittenStopsNothing() {
        Context broken = new ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }

            @Override public ContentResolver getContentResolver() { throw new IllegalStateException("no space left on device"); }

            @Override public File getExternalFilesDir(String type) { return null; }
        };
        setting(true);
        long[] took = new long[2];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            long t = SystemClock.elapsedRealtimeNanos();
            restart(broken);
            took[0] = SystemClock.elapsedRealtimeNanos() - t;
            t = SystemClock.elapsedRealtimeNanos();
            for (int i = 0; i < 1000; i++) Log.w("FragmentNav", LINE + i);
            took[1] = SystemClock.elapsedRealtimeNanos() - t;
        });
        android.util.Log.i("AvatarEmu", "log start took " + took[0] / 1000 + " us on the main thread, 1000 lines " + took[1] / 1000 + " us");
        assertTrue("the start took " + took[0] / 1e6 + " ms", took[0] < 50_000_000);
        assertTrue("1000 lines took " + took[1] / 1e6 + " ms", took[1] < 500_000_000);
        SystemClock.sleep(2000);
        assertEquals("", LogBook.read(broken));
        assertNull(LogBook.find(broken));
        assertTrue(LogBook.all(broken).isEmpty());
        assertFalse(LogBook.delete(broken, LogBook.all(broken).keySet()));
        Log.w("FragmentNav", LINE + 11);               // and the app goes on
        assertTrue(Looper.getMainLooper().getThread().isAlive());

        LogBook.app = app;                                    // room again, and the person turns the switch
        LogBook.on(false);
        LogBook.on(true);
        Log.w("FragmentNav", LINE + 12);
        holds(LINE + 12);
    }

    @Test public void itStaysShort() throws Exception {
        LogBook.on(true);
        for (int part = 0; part < 4; part++) {
            for (int i = 0; i < 1800; i++) Log.w("FragmentNav", LINE + (part * 1800 + i) + " ms");
            holds(part * 1800 + 1799 + " ms");
        }
        String all = LogBook.read(app);
        int n = LogLine.count(all);
        assertTrue(n + " lines", n >= 5000 && n <= 6000);
        assertTrue("it is still marked as clean", all.startsWith(LogLine.CLEAN));
        assertFalse("the oldest are gone", all.contains(LINE + "5 ms"));
    }

    @Test public void anOldLogIsCleaned() throws Exception {
        Uri old = LogFile.make(app);
        LogFile.write(app, old, "<font color=\"34495e\">2026-01-02 03:04:05 INFO: [GeotagHelper]gps location update: 52.4, 4.9</font><br>"
                + "<font color=\"e74c3c\">2026-01-02 03:04:06 ERROR: [Net]failed for https://x.example/?token=abc</font><br>", false);
        String now = LogBook.read(app);
        assertTrue(now, now.contains("2026-01-02 03:04:05"));
        for (String s : new String[]{"52.4", "4.9", "example", "abc"}) assertFalse(s + " in " + now, now.contains(s));
        assertEquals("and so is the file itself", now, LogFile.read(app, LogFile.find(app)));
    }

    /** After an update the app is opened once, with the log off, and nobody looks at its page. */
    @Test public void theFirstStartCleansAnOldLog() throws Exception {
        Uri old = LogFile.make(app);
        String dirty = "<font color=\"34495e\">2026-01-02 03:04:05 INFO: [RecordingService]Using location for SAF recording: 52.370216, 4.895168</font><br>"
                + "<font color=\"34495e\">2026-01-02 03:04:06 INFO: [DocEdit]could not read /storage/emulated/0/Rosa/our trip.mp4</font><br>"
                + "<font color=\"f1c40f\">2026-01-02 03:04:07 WARNING: [FragmentNav]" + LINE + "11</font><br>";
        LogFile.write(app, old, dirty, false);
        LogBook.app = new ContextWrapper(app) {               // as long as it cannot be cleaned ...
            @Override public Context getApplicationContext() { return this; }

            @Override public File getNoBackupFilesDir() { return new File(app.getNoBackupFilesDir(), "none/there"); }
        };
        assertNull("... Share does not offer it", Log.getSharableLogUri(app));
        assertTrue("and the page is told", Log.oldLogLeft(app));
        assertEquals("and it is as it was", dirty, LogFile.read(app, old));

        setting(false);
        restart(app);
        long until = SystemClock.elapsedRealtime() + 20_000;
        while (!LogFile.read(app, old).endsWith(LINE + "11</font><br>\n") && SystemClock.elapsedRealtime() < until) SystemClock.sleep(100);
        String now = LogFile.read(app, old);
        assertTrue(now, now.startsWith(LogLine.CLEAN) && now.contains("2026-01-02 03:04:05") && now.contains(LINE + 11));
        for (String s : new String[]{"52.37", "4.89", "Rosa", "trip", "storage"}) assertFalse(s + " in " + now, now.contains(s));
        assertFalse("nothing is left to tell", Log.oldLogLeft(app));
        assertEquals("the same file, and now it can be shared", now, LogFile.read(app, Log.getSharableLogUri(app)));
        String[] left = app.getNoBackupFilesDir().list((dir, name) -> name.startsWith("log-clean-"));
        assertTrue("no second copy inside the app", left == null || left.length == 0);
    }

    /** Someone clears Downloads while the log is on. */
    @Test public void aFileTakenAwayIsMadeAgain() throws Exception {
        LogBook.on(true);
        Log.w("FragmentNav", LINE + 11);
        holds(LINE + 11);
        assertTrue(LogFile.delete(app, LogFile.find(app)));
        Log.w("FragmentNav", LINE + 12);
        holds(LINE + 12);
    }

    private void holds(String words) {
        long until = SystemClock.elapsedRealtime() + 15_000;
        while (!LogBook.read(app).contains(words)) {
            assertTrue("\"" + words + "\" is written", SystemClock.elapsedRealtime() < until);
            SystemClock.sleep(200);
        }
    }

    private static void restart(Context c) {
        LogBook.on(false);
        LogBook.started = false;
        LogBook.start(c);
    }

    private void setting(boolean on) {
        SharedPreferencesManager.getInstance(app).sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, on).commit();
    }
}

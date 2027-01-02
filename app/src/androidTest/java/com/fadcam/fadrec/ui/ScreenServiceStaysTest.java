package com.fadcam.fadrec.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.FileLine;
import com.fadcam.media.OldRecorder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * CAP-screenslowclose, a measurement for Android 14 and newer: may the screen recorder's service stay once the sharing of the screen has
 * ended, with the app away, and may its notification get other words? The film's own file line waits, so the recorder still waits for
 * it after Stop; then the sharing is ended and nothing else. Without walks through the app: it runs on every Android.
 */
@RunWith(AndroidJUnit4.class)
public final class ScreenServiceStaysTest {
    private static final String TAG = "CaptureWalk";
    private Context app;
    private SharedPreferencesManager prefs;
    private Set<File> before;
    private boolean was;

    @Before public void ready() {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = SharedPreferencesManager.getInstance(app);
        shell("pm grant " + app.getPackageName() + " android.permission.RECORD_AUDIO");
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        shell("appops set " + app.getPackageName() + " PROJECT_MEDIA allow");
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        before = films();
        was = OldRecorder.on(app);
    }

    @After public void over() {
        if (app == null) return;
        prefs.sharedPreferences.edit().putBoolean(OldRecorder.KEY, was).commit();
        new MediaProjectionHelper(app).stopScreenRecording();
        SystemClock.sleep(3000);
        for (File f : films()) if (!before.contains(f)) f.delete();
    }

    @Test public void oldRecorder() throws Exception { stays(true); }

    @Test public void ourRecorder() throws Exception { stays(false); }

    private void stays(boolean old) throws Exception {
        prefs.sharedPreferences.edit().putBoolean(OldRecorder.KEY, old).putString(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, Constants.AUDIO_SOURCE_MIC)
                .putBoolean(Constants.PREF_SCREEN_RECORDING_MUTED, false).commit();
        String who = "STAYS | Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ") | " + (old ? "old" : "ours") + " | ";
        app.startActivity(new Intent(app, TransparentPermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(TransparentPermissionActivity.EXTRA_START_HERE, true));
        long end = SystemClock.elapsedRealtime() + 40_000;
        while (!prefs.isScreenRecordingInProgress() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(100);
        assertTrue("it films", prefs.isScreenRecordingInProgress());
        SystemClock.sleep(6000);
        Service s = service();
        assertNotNull("the screen's service", s);
        FileLine line = find(FileLine.class, field(s, "work"), 6);
        MediaProjection sharing = find(MediaProjection.class, field(s, "work"), 6);
        assertNotNull("the film's own file line", line);
        assertNotNull("the sharing", sharing);
        Log.i(TAG, who + "while it films | " + state());
        line.then(() -> SystemClock.sleep(27_000));
        new MediaProjectionHelper(app).stopScreenRecording();
        long stopped = SystemClock.elapsedRealtime();
        SystemClock.sleep(1000);
        shell("input keyevent 3");
        SystemClock.sleep(1500);
        Log.i(TAG, who + "stopped, the app left | " + state());
        InstrumentationRegistry.getInstrumentation().runOnMainSync(sharing::stop);
        SystemClock.sleep(1000);
        Log.i(TAG, who + "1 s after the sharing ended | " + state());
        for (boolean again : new boolean[]{false, true}) {
            Log.i(TAG, who + "other words by " + (again ? "asking for the foreground again" : "a plain notification") + ": " + words(s, again) + " | " + state());
        }
        String gone = null;
        while (SystemClock.elapsedRealtime() - stopped < 22_000) {
            if (gone == null && !foreground()) gone = (SystemClock.elapsedRealtime() - stopped) + " ms after Stop";
            SystemClock.sleep(250);
        }
        assertTrue("the film was written too soon for this", !FileLine.allWritten());
        Log.i(TAG, who + "22 s after Stop | " + state() + " | no longer in the foreground: " + gone);
        end = SystemClock.elapsedRealtime() + 60_000;
        while (!FileLine.allWritten() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200);
        SystemClock.sleep(3000);
        Log.i(TAG, who + "in the end | " + state());
        assertEquals("the service left the foreground", null, gone);
    }

    /** The app's own look at its service and its notifications, and Android's at the sharing. */
    private String state() {
        StringBuilder words = new StringBuilder();
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            words.append(" [").append(n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE)).append((n.getNotification().flags & Notification.FLAG_FOREGROUND_SERVICE) != 0 ? ", the service's]" : "]");
        }
        String android = shell("dumpsys activity services " + app.getPackageName() + "/com.fadcam.fadrec.services.ScreenRecordingService").replaceAll("(?s)^.*?(isForeground=.*?)\n.*$", "$1").trim();
        return "service in the foreground " + foreground() + " | Android: " + android.substring(0, Math.min(160, android.length()))
                + " | sharing: " + shell("dumpsys media_projection").replaceAll("\\s+", " ").trim() + " | notifications" + words;
    }

    private boolean foreground() {
        for (android.app.ActivityManager.RunningServiceInfo i : app.getSystemService(android.app.ActivityManager.class).getRunningServices(100)) {
            if (i.service.getClassName().equals(ScreenRecordingService.class.getName())) return i.foreground;
        }
        return false;
    }

    private String words(Service s, boolean again) {
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if ((n.getNotification().flags & Notification.FLAG_FOREGROUND_SERVICE) == 0) continue;
            Notification other = Notification.Builder.recoverBuilder(app, n.getNotification().clone()).setContentTitle(again ? "WORDS 2" : "WORDS 1").build();
            String[] how = {"taken"};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                try {
                    if (!again) app.getSystemService(NotificationManager.class).notify(n.getId(), other);
                    else if (Build.VERSION.SDK_INT >= 29) s.startForeground(n.getId(), other, s.getForegroundServiceType());
                    else s.startForeground(n.getId(), other);
                } catch (RuntimeException e) {
                    how[0] = "REFUSED " + e;
                }
            });
            SystemClock.sleep(1000);
            return how[0];
        }
        return "no notification of a service there";
    }

    private static String shell(String cmd) {
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(cmd))) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static Service service() throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (s instanceof ScreenRecordingService) return (Service) s;
        return null;
    }

    private static Object field(Object of, String name) throws Exception {
        Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** Each recorder keeps it somewhere else. */
    private static <T> T find(Class<T> what, Object in, int deep) throws Exception {
        if (what.isInstance(in)) return what.cast(in);
        if (in == null || deep == 0) return null;
        for (Class<?> c = in.getClass(); c != null && (c.getName().startsWith("com.fadcam") || c.getName().startsWith("cc.joycreator")); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                T found = find(what, f.get(in), deep - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private Set<File> films() {
        Set<File> out = new HashSet<>();
        walk(app.getExternalFilesDir(null), out);
        walk(app.getFilesDir(), out);
        return out;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}

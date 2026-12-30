package cc.joycreator.rooms;

import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inspector.WindowInspector;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.SplashActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/** The app as a person comes into it from the phone's home screen, and which of its screens they saw. */
final class RoomRig implements Application.ActivityLifecycleCallbacks {
    static final long LONG = 40_000;

    final Context app = ins().getTargetContext();
    /** Every screen that was made, in order. */
    final List<Activity> made = new CopyOnWriteArrayList<>();
    final List<Activity> alive = new CopyOnWriteArrayList<>();
    @Nullable volatile Activity front;
    private static boolean watched;
    private final SharedPreferences prefs = SharedPreferencesManager.getInstance(app).sharedPreferences;

    interface Is { boolean so() throws Exception; }

    /** It clears what a person has open and answers the first steps for them: never on somebody's own phone. */
    void start() {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) ui().grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        clear();
        ((Application) app.getApplicationContext()).registerActivityLifecycleCallbacks(this);
        if (!watched) watchForStalls();
        watched = true;
        introDone(true);
        folderStep(false);
    }

    void end() {
        clear();                // while it still hears of the screens closing
        ((Application) app.getApplicationContext()).unregisterActivityLifecycleCallbacks(this);
        introDone(true);
        folderStep(true);
    }

    /** Says in the log what the app's main thread was doing each time it did not answer for two seconds. */
    private void watchForStalls() {
        Handler h = new Handler(Looper.getMainLooper());
        Thread t = new Thread(() -> {
            while (true) {
                long asked = SystemClock.uptimeMillis();
                AtomicReference<Long> answered = new AtomicReference<>();
                h.post(() -> answered.set(SystemClock.uptimeMillis()));
                for (long say = 2000; answered.get() == null; SystemClock.sleep(50)) {
                    if (SystemClock.uptimeMillis() - asked < say) continue;
                    StringBuilder s = new StringBuilder("no answer for " + say + " ms");
                    for (StackTraceElement e : Looper.getMainLooper().getThread().getStackTrace()) s.append("\n  at ").append(e);
                    android.util.Log.w("RoomStall", s.toString());
                    say += 1500;
                }
                SystemClock.sleep(200);
            }
        }, "room-stalls");
        t.setDaemon(true);
        t.start();
    }

    void introDone(boolean done) {
        prefs.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, done).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, done).commit();
    }

    /** The folder step is due while the phone has a folder picker and none was chosen; without a picker it is over. */
    void folderStep(boolean due) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            shell("pm " + (due ? "enable" : "disable-user") + " --user 0 " + p);
        }
        SystemClock.sleep(1000);
    }

    /** Nothing of the app is open. */
    void clear() {
        for (ActivityManager.AppTask t : app.getSystemService(ActivityManager.class).getAppTasks()) t.finishAndRemoveTask();
        home();
        until("the app is put away", 15_000, () -> alive.isEmpty());
        made.clear();
    }

    /** As a tap on the app's own icon. */
    void appIcon() {
        app.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(app, SplashActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }

    void home() {
        settle();
        ui().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        until("the home screen", 15_000, () -> front == null);
        SystemClock.sleep(1200);
    }

    void back() {
        settle();
        ui().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        SystemClock.sleep(500);
        settle();
        SystemClock.sleep(1000);
    }

    /** The app answers again: this emulator draws in software, and a key it cannot take in five seconds ends the run. */
    void settle() {
        until("the screen in front has its window: " + front, 90_000, this::drawn);
        for (int quick = 0, i = 0; quick < 3 && i < 60; i++) {
            long t = SystemClock.uptimeMillis();
            main(() -> null);
            quick = SystemClock.uptimeMillis() - t < 300 ? quick + 1 : 0;
            SystemClock.sleep(200);
        }
    }

    /** The screen in front has its window, or a dialog of its own has: before that a key belongs to nobody. */
    private boolean drawn() {
        Activity a = front;
        if (a == null || a.hasWindowFocus()) return true;
        return main(() -> {
            List<View> screens = new ArrayList<>();
            for (Activity other : alive) screens.add(other.getWindow().getDecorView());
            for (View v : WindowInspector.getGlobalWindowViews()) if (v.hasWindowFocus() && !screens.contains(v)) return true;
            return front == null;
        });
    }

    /** Back until the app is left; a room may first close something of its own. */
    int backUntilGone(int most) {
        for (int i = 1; i <= most; i++) {
            back();
            if (front == null) return i;
        }
        throw new AssertionError("still in the app after " + most + " times Back: " + front);
    }

    /** As a tap on the room's own icon. */
    void tap(HomeRoom r) {
        app.startActivity(r.door(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** In by its icon and out by Back, and the lobby never made. */
    void inAndOut(HomeRoom r) {
        tap(r);
        Activity room = waitFor(r.screen);
        org.junit.Assert.assertEquals(r + ": the app's main screen was never made", 0, times(MainActivity.class));
        org.junit.Assert.assertEquals(r + ": one of it", 1, times(r.screen));
        SystemClock.sleep(2500);
        shot("room_" + r.id);
        int presses = backUntilGone(5);
        android.util.Log.i("RoomIcons", r + " left after Back x" + presses);
        SystemClock.sleep(1500);
        org.junit.Assert.assertEquals(r + ": Back leads home, not through the app: " + made, 0, times(MainActivity.class));
        until(r + " is closed", 10_000, room::isDestroyed);
    }

    int times(@NonNull Class<?> screen) {
        int n = 0;
        for (Activity a : made) if (a.getClass() == screen) n++;
        return n;
    }

    @Nullable <T extends Activity> T infront(@NonNull Class<T> screen) {
        Activity a = front;
        return screen.isInstance(a) ? screen.cast(a) : null;
    }

    <T extends Activity> T waitFor(@NonNull Class<T> screen) {
        until(screen.getSimpleName() + " is in front, not " + front, LONG, () -> infront(screen) != null);
        SystemClock.sleep(1500);
        settle();
        until(screen.getSimpleName() + " stays in front", LONG, () -> infront(screen) != null);
        return infront(screen);
    }

    static void until(String what, long ms, Is is) {
        long end = SystemClock.uptimeMillis() + ms;
        while (true) {
            try {
                if (is.so()) return;
            } catch (Exception e) {
                throw new AssertionError(what, e);
            }
            if (SystemClock.uptimeMillis() > end) throw new AssertionError("not so after " + ms + " ms: " + what);
            SystemClock.sleep(100);
        }
    }

    static <T> T main(Callable<T> c) {
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<Throwable> bad = new AtomicReference<>();
        ins().runOnMainSync(() -> {
            try {
                out.set(c.call());
            } catch (Throwable t) {
                bad.set(t);
            }
        });
        if (bad.get() != null) throw new AssertionError(bad.get());
        return out.get();
    }

    /** Something on the screen with these words, whichever app it belongs to. */
    @Nullable static AccessibilityNodeInfo words(String... any) {
        AccessibilityNodeInfo root = ui().getRootInActiveWindow();
        if (root == null) return null;
        for (String w : any) {
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(w)) if (n.isVisibleToUser()) return n;
        }
        return null;
    }

    static boolean press(@Nullable AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo at = n; at != null; at = at.getParent()) {
            if (at.isClickable()) return at.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        return false;
    }

    void shot(String name) {
        SystemClock.sleep(700);
        keep(name, ui().takeScreenshot());
    }

    void keep(String name, Bitmap b) {
        File d = new File(app.getFilesDir(), "avatar-emu/rooms");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Exception e) {
            throw new AssertionError(name, e);
        }
    }

    static Instrumentation ins() { return InstrumentationRegistry.getInstrumentation(); }

    static UiAutomation ui() { return ins().getUiAutomation(); }

    static String shell(String cmd) {
        try (ParcelFileDescriptor p = ui().executeShellCommand(cmd); InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) {
            throw new AssertionError(cmd, e);
        }
    }

    @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {
        made.add(a);
        alive.add(a);
    }

    @Override public void onActivityResumed(@NonNull Activity a) { front = a; }

    @Override public void onActivityPaused(@NonNull Activity a) { if (front == a) front = null; }

    @Override public void onActivityDestroyed(@NonNull Activity a) { alive.remove(a); }

    @Override public void onActivityStarted(@NonNull Activity a) { }
    @Override public void onActivityStopped(@NonNull Activity a) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle out) { }
}

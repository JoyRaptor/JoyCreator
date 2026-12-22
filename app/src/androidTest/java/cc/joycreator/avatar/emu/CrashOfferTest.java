package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.crash.CrashCatcher;
import cc.joycreator.crash.CrashOffer;

import static org.junit.Assert.assertEquals;

/**
 * CRASH-1, the opt-in crash report, with a planted crash: a real uncaught exception on a real thread goes through the
 * app's own handler (only the last step, Android closing the app, is held back so the test lives on). Then a screen
 * opens as on the next launch: it asks "Send this crash report?"; See what's in it shows the exact text; Send hands
 * Android's share sheet the plain text (caught here, never opened) and the report is gone; a second planted crash
 * answered Not now is gone with nothing sent; with nothing waiting, nothing is asked.
 */
@RunWith(AndroidJUnit4.class)
public class CrashOfferTest {

    /** The planted crash's message carries everything the report must never let out. */
    private static final String PLANTED = "planted crash: could not open /storage/emulated/0/JoyCreator/Projects/Secret Song.mp3"
            + " from content://com.android.externalstorage.documents/tree/primary%3AJoyCreator for someone.name@example.com"
            + " on R58M12ABCDE ('Grandma birthday', holiday.png)";

    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void plantedCrashIsOfferedOnTheNextLaunch() throws Exception {
        out = Emu.dir("crash-offer");
        Context app = Emu.ins().getTargetContext();
        CrashCatcher.clear(app);
        CrashOffer.allowUnderTest = true;
        CrashOffer.resetForTest();
        Activity room = null;
        Chooser chooser = new Chooser();
        Emu.ins().addMonitor(chooser);
        try {
            try {
                AvatarSendToStudioTest.chooseFolder(app, out, log);
            } catch (Throwable t) {
                log.append("(no Joy folder: ").append(t).append(")\n");
            }

            // 1. the planted crash
            boolean handedOn = plant();
            check(handedOn, "the crash is handed on to Android's own handler (the app still closes as before)");
            String report = CrashCatcher.pending(app);
            check(report != null, "the crash is kept as a report in the app's own files");
            if (report == null) return;
            Log.i(Emu.TAG, "report:\n" + report);
            check(report.startsWith("Joy Creator crash report"), "the report says what it is");
            check(report.contains("What happened: The app crashed"), "...that the app crashed");
            check(report.contains("java.lang.IllegalStateException: planted crash"), "...the error");
            check(report.contains("at cc.joycreator.avatar.emu.CrashOfferTest"), "...the stack, down to where it was thrown, package names whole");
            check(report.contains("Thread: planted-crash"), "...the thread");
            check(report.contains("App: " + com.fadcam.BuildConfig.VERSION_NAME + " (" + com.fadcam.BuildConfig.VERSION_CODE + ")"), "...the app version");
            check(report.contains("Phone: " + Build.MANUFACTURER + " " + Build.MODEL), "...the phone model");
            check(report.contains("Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"), "...the Android version");
            check(!report.contains("Secret") && !report.contains("/storage") && !report.contains("primary%3A")
                    && !report.contains("example.com") && !report.contains("R58M12ABCDE") && !report.contains("Grandma")
                    && !report.contains("holiday"), "...and none of the planted path, address, email, serial, words or file name");
            String serial = serialOrNull();
            check(serial == null || !report.contains(serial), "...nor this phone's serial");

            // 2. the next launch asks
            room = open(app);
            String title = app.getString(com.fadcam.R.string.crash_offer_title);
            View t = find(title, 10_000);
            check(t != null, "the next launch asks \"" + title + "\"");
            Emu.sleep(600);
            Emu.save(Emu.screen(), new File(out, "1-offer.png"));
            check(find(app.getString(com.fadcam.R.string.crash_offer_send), 1000, false) != null
                    && find(app.getString(com.fadcam.R.string.crash_offer_not_now), 1000, false) != null
                    && find(app.getString(com.fadcam.R.string.crash_offer_see), 1000, false) != null, "...with Send, Not now and See what's in it");

            tap(app.getString(com.fadcam.R.string.crash_offer_see));
            View text = find("Joy Creator crash report", 5000);
            check(text != null, "See what's in it shows the report");
            if (text != null) {
                String shown = onMain(() -> ((TextView) text).getText().toString());
                check(report.equals(shown), "...exactly the text that would be sent");
            }
            Emu.sleep(600);
            Emu.save(Emu.screen(), new File(out, "2-whats-in-it.png"));

            tap(app.getString(com.fadcam.R.string.crash_offer_send));
            long end = System.currentTimeMillis() + 5000;
            while (chooser.got == null && System.currentTimeMillis() < end) Emu.sleep(100);
            check(chooser.got != null, "Send opens Android's share sheet (the user picks where it goes)");
            if (chooser.got != null) {
                Intent send = chooser.got.getParcelableExtra(Intent.EXTRA_INTENT);
                check(send != null && Intent.ACTION_SEND.equals(send.getAction()) && "text/plain".equals(send.getType()),
                        "...with a plain-text message");
                check(send != null && report.equals(send.getStringExtra(Intent.EXTRA_TEXT)), "...holding the report");
                check(send != null && String.valueOf(send.getStringExtra(Intent.EXTRA_SUBJECT)).contains(com.fadcam.BuildConfig.VERSION_NAME),
                        "...its subject names the version");
                check(send != null && send.getData() == null && !send.hasExtra(Intent.EXTRA_STREAM) && !send.hasExtra(Intent.EXTRA_EMAIL),
                        "...no file attached, no address filled in");
            }
            check(CrashCatcher.pending(app) == null, "once sent, the report is gone from the phone");

            // 3. a second crash, answered Not now
            chooser.got = null;
            plant();
            check(CrashCatcher.pending(app) != null, "a second crash is kept");
            room = reopen(app, room);
            check(find(title, 10_000) != null, "...and asked about again on the next launch (every time)");
            tap(app.getString(com.fadcam.R.string.crash_offer_not_now));
            Emu.sleep(800);
            check(CrashCatcher.pending(app) == null, "Not now deletes it");
            check(chooser.got == null, "...and nothing is sent");

            // 3b. APP-theme (12-22): the screen behind the pop-up may have a plain Android theme; building it there must not crash
            room = reopen(app, room);
            final Activity host = room;
            final Throwable[] threw = {null};
            final android.app.Dialog[] shown = {null};
            Emu.ins().runOnMainSync(() -> {
                try {
                    shown[0] = com.fadcam.ui.faditor.StudioDialog.builder(plain(host))
                            .setTitle(com.fadcam.R.string.crash_offer_title)
                            .setMessage(com.fadcam.R.string.crash_offer_crashed)
                            .setPositiveButton(com.fadcam.R.string.crash_offer_send, null)
                            .setNegativeButton(com.fadcam.R.string.crash_offer_not_now, null)
                            .show();
                } catch (Throwable t) { threw[0] = t; }
            });
            check(threw[0] == null, "a pop-up built on a plain-themed context does not throw (" + threw[0] + ")");
            if (shown[0] != null) {
                check(find(title, 10_000) != null, "...and it is on screen");
                Emu.sleep(1500);   // the card arrives with an animation
                Emu.save(Emu.screen(), new File(out, "2b-plain-theme.png"));
                Emu.ins().runOnMainSync(shown[0]::dismiss);
                Emu.sleep(600);
            }

            // 4. nothing waiting, nothing asked
            room = reopen(app, room);
            Emu.sleep(2500);
            check(find(title, 1500) == null, "with no crash waiting, nothing is asked");
            Emu.save(Emu.screen(), new File(out, "3-nothing-asked.png"));
        } finally {
            Emu.ins().removeMonitor(chooser);
            CrashOffer.allowUnderTest = false;
            CrashCatcher.clear(app);
            Log.i(Emu.TAG, "crash offer:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "crash-offer.txt"))) {
                w.write(log.toString());
            }
            final Activity r = room;
            if (r != null) Emu.ins().runOnMainSync(r::finish);
        }
        assertEquals("crash offer checks failed:\n" + log, 0, fails);
    }

    /** A context whose theme is plain Android's alone (nothing of the screen's own Material theme), still tied to the screen's window. */
    private static Context plain(Activity a) {
        final android.content.res.Resources.Theme t = a.getResources().newTheme();
        t.applyStyle(android.R.style.Theme_Black_NoTitleBar, true);
        return new android.content.ContextWrapper(a) {
            @Override public android.content.res.Resources.Theme getTheme() { return t; }
        };
    }

    /** A real uncaught exception on a real thread, through the app's handler; Android's close is held back. */
    private boolean plant() throws InterruptedException {
        Thread.UncaughtExceptionHandler h = Thread.getDefaultUncaughtExceptionHandler();
        check(h instanceof CrashCatcher, "the app's crash catcher is installed when the app starts");
        if (!(h instanceof CrashCatcher)) return false;
        CrashCatcher c = (CrashCatcher) h;
        boolean[] handedOn = {false};
        Thread.UncaughtExceptionHandler android = c.swapNext((th, e) -> handedOn[0] = true);
        try {
            Thread t = new Thread(() -> { throw new IllegalStateException(PLANTED); }, "planted-crash");
            t.start();
            t.join(10_000);
        } finally {
            c.swapNext(android);
        }
        return handedOn[0];
    }

    private Activity open(Context app) {
        CrashOffer.resetForTest();
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(3000);
        return Emu.resumed(AvatarRoomActivity.class, 60_000);
    }

    private Activity reopen(Context app, Activity was) {
        if (was != null) {
            Emu.ins().runOnMainSync(was::finish);
            Emu.sleep(1500);
        }
        return open(app);
    }

    private static String serialOrNull() {
        try {
            String s = Emu.shell("getprop ro.serialno").trim();
            return s.length() >= 6 ? s : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Catches the share sheet instead of opening it. */
    private static final class Chooser extends Instrumentation.ActivityMonitor {
        volatile Intent got;

        @Override
        public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            if (Intent.ACTION_CHOOSER.equals(intent.getAction())) {
                got = intent;
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
            return null;
        }
    }

    private interface Get<T> { T get(); }

    private static <T> T onMain(Get<T> g) {
        Object[] r = new Object[1];
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }

    /** A shown view whose words are (or start with) {@code label}, in any of the app's windows, newest first. */
    private static View find(String label, long timeoutMs) { return find(label, timeoutMs, true); }

    private static View find(String label, long timeoutMs, boolean prefix) {
        View[] hit = {null};
        long end = System.currentTimeMillis() + timeoutMs;
        do {
            Emu.ins().runOnMainSync(() -> {
                try {
                    Class<?> g = Class.forName("android.view.WindowManagerGlobal");
                    Object inst = g.getMethod("getInstance").invoke(null);
                    Field f = g.getDeclaredField("mViews");
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked") List<View> v = (List<View>) f.get(inst);
                    for (int i = v.size() - 1; i >= 0 && hit[0] == null; i--)
                        if (v.get(i).isAttachedToWindow() && v.get(i).isShown()) hit[0] = labelled(v.get(i), label, prefix);
                } catch (Exception e) {
                    throw new AssertionError("cannot list the windows", e);
                }
            });
            if (hit[0] == null) Emu.sleep(150);
        } while (hit[0] == null && System.currentTimeMillis() < end);
        return hit[0];
    }

    private static View labelled(View v, String label, boolean prefix) {
        if (v.isShown() && v instanceof TextView) {
            String s = ((TextView) v).getText().toString();
            if (s.equalsIgnoreCase(label) || (prefix && s.startsWith(label))) return v;
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = labelled(((ViewGroup) v).getChildAt(i), label, prefix);
                if (f != null) return f;
            }
        return null;
    }

    /** A real touch on the shown view labelled {@code label}. */
    private static void tap(String label) {
        View v = find(label, 5000, false);
        if (v == null) throw new AssertionError("no \"" + label + "\" on the screen");
        float[] at = new float[2];
        Emu.ins().runOnMainSync(() -> {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            at[0] = loc[0] + v.getWidth() / 2f;
            at[1] = loc[1] + v.getHeight() / 2f;
        });
        long t = android.os.SystemClock.uptimeMillis();
        Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1]);
        Emu.touch(t, t + 60, android.view.MotionEvent.ACTION_UP, at[0], at[1]);
        Log.i(Emu.TAG, "tapped \"" + label + "\" at " + (int) at[0] + "," + (int) at[1]);
    }
}

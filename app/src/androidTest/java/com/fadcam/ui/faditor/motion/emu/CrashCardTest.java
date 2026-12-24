package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.crash.CrashOffer;

/**
 * The "Send this crash report?" card, by real touches (12-23: on the Note 9 it stood in front of everything and Not now
 * did not answer; the phone's own status bar was taking every tap). Every button in the lobby, over the Studio and over a
 * full-screen room, touched the moment it can be read; Joybot's corner takes no button's touch; Back and a tap beside the
 * card mean Not now; one crash is asked about once; it goes to the screen in front; never while something records or exports.
 * No report leaves the phone: the share sheet is caught.
 */
@RunWith(AndroidJUnit4.class)
public final class CrashCardTest {
    private static final String REPORT = "Joy Creator crash report\nWhat happened: The app crashed\nWhen: 2026-12-23 20:00 UTC\n\nplanted by CrashCardTest\n";

    private final Context app = MotionEmu.ins().getTargetContext();
    private final StringBuilder said = new StringBuilder();
    private final Chooser chooser = new Chooser();
    private int fails;
    private String project;
    private boolean kept;

    @Before public void ready() throws Exception {
        CrashOffer.allowUnderTest = true;
        // Past the welcome of a fresh phone, or the lobby never opens (a phone in use is past it already).
        android.content.SharedPreferences prefs = com.fadcam.SharedPreferencesManager.getInstance(app).sharedPreferences;
        if (!prefs.getBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, false))
            prefs.edit().putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        kept = pending().renameTo(aside());   // a real one waiting is not this test's to answer
        FaditorProject p = new FaditorProject("TEST crash card");
        new ProjectStorage(app).save(p);
        project = p.getId();
        MotionEmu.ins().addMonitor(chooser);
    }

    @After public void tidy() {
        CrashOffer.allowUnderTest = false;
        MotionEmu.ins().removeMonitor(chooser);
        leaveAll();
        pending().delete();
        if (kept) aside().renameTo(pending());
        new ProjectStorage(app).delete(project);
    }

    private void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        said.append(line).append('\n');
        MotionEmu.log(line);
        if (!ok) fails++;
    }

    private void done() { assertEquals(said.toString(), 0, fails); }

    // ── every button, everywhere ─────────────────────────────────────────────────────────────────────────────

    @Test public void everyButtonAnswersInTheLobby() throws Exception {
        everyButton("lobby", new Intent(app, MainActivity.class), MainActivity.class);
    }

    @Test public void everyButtonAnswersOverTheStudio() throws Exception {
        everyButton("studio", studio(), FaditorEditorActivity.class);
    }

    @Test public void everyButtonAnswersOverAFullScreenRoom() throws Exception {
        everyButton("full-screen room", room(), AvatarRoomActivity.class);
    }

    private void everyButton(String where, Intent at, Class<? extends Activity> cls) throws Exception {
        String send = app.getString(R.string.crash_offer_send), no = no(), see = app.getString(R.string.crash_offer_see);
        crashThenStart(at, cls);
        View b = wait(no, 20000);
        check(b != null, where + ": it asks");
        if (b == null) { shot(where + "-nothing"); done(); return; }
        atRest(b);
        touch(b, 0.5f);   // the moment it has slid in
        answered(where + ": Not now", false);
        again(where + ": Not now", at, cls);

        press(at, cls, no, 0.08f, where + "-asks");
        answered(where + ": Not now, on the end beside Joybot", false);

        press(at, cls, send, 0.08f, null);
        answered(where + ": Send", true);
        again(where + ": Send", at, cls);

        press(at, cls, see, 0.5f, null);
        check(wait("Joy Creator crash report", 5000) != null, where + ": See what's in it shows the report");
        SystemClock.sleep(1500);
        shot(where + "-report");
        b = wait(no, 5000);
        if (b != null) touch(b, 0.5f);
        answered(where + ": See what's in it, then Not now", false);
        done();
    }

    // ── Back, a tap beside it, once ──────────────────────────────────────────────────────────────────────────

    @Test public void backAndATapBesideItMeanNotNow() throws Exception {
        crashThenStart(room(), AvatarRoomActivity.class);
        check(wait(title(), 20000) != null, "it asks");
        SystemClock.sleep(1500);
        back();
        answered("Back", false);
        check(resumed(AvatarRoomActivity.class) != null, "Back closed the card, not the room");
        again("Back", room(), AvatarRoomActivity.class);

        crashThenStart(room(), AvatarRoomActivity.class);
        check(wait(title(), 20000) != null, "it asks");
        SystemClock.sleep(1500);
        android.util.DisplayMetrics m = app.getResources().getDisplayMetrics();
        touch(m.widthPixels / 2f, m.heightPixels * 0.12f);
        answered("a tap beside it", false);

        press(room(), AvatarRoomActivity.class, app.getString(R.string.crash_offer_see), 0.5f, null);
        SystemClock.sleep(1500);
        back();
        answered("Back from the report", false);
        done();
    }

    @Test public void oneCrashIsAskedAboutOnce() throws Exception {
        crashThenStart(room(), AvatarRoomActivity.class);
        check(wait(title(), 20000) != null, "it asks");
        start(room(), AvatarRoomActivity.class);   // closed without an answer, and started again
        check(wait(title(), 5000) == null, "left unanswered, the next start does not ask again");
        done();
    }

    @Test public void aTurnedPhoneKeepsTheQuestion() throws Exception {
        crashThenStart(room(), AvatarRoomActivity.class);
        check(wait(title(), 20000) != null, "it asks");
        SystemClock.sleep(1000);
        Activity a = resumed(AvatarRoomActivity.class);
        if (a != null) MotionEmu.ins().runOnMainSync(a::recreate);   // what turning the phone does
        SystemClock.sleep(3000);
        View b = wait(no(), 10000);
        check(b != null, "after the screen was made again it is still asked");
        SystemClock.sleep(1500);
        if (b != null) touch(b, 0.5f);
        answered("Not now after that", false);
        done();
    }

    /** One screen opens another at once (a door, a share card): the question belongs to the one in front. */
    @Test public void itGoesToTheScreenInFront() throws Exception {
        plant();
        leaveAll();
        CrashOffer.resetForTest();
        app.startActivity(room().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Activity first = waitFor(AvatarRoomActivity.class);
        MotionEmu.ins().runOnMainSync(() -> first.startActivity(studio()));
        waitFor(FaditorEditorActivity.class);
        View b = wait(no(), 20000);
        check(b != null, "it asks");
        SystemClock.sleep(1500);
        shot("in-front");
        AtomicReference<Boolean> focus = new AtomicReference<>(false);
        if (b != null) MotionEmu.ins().runOnMainSync(() -> focus.set(b.getRootView().hasWindowFocus()));
        check(focus.get(), "the card is in front, over the screen that opened last");
        if (b != null) touch(b, 0.5f);
        answered("Not now there", false);
        done();
    }

    // ── not while something records or exports ───────────────────────────────────────────────────────────────

    @Test public void notWhileTheMicrophoneRecords() throws Exception {
        MotionEmu.ins().getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        plant();
        leaveAll();
        AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 32000);
        r.startRecording();
        try {
            SystemClock.sleep(1500);
            start(room(), AvatarRoomActivity.class);
            check(wait(title(), 6000) == null, "nothing is asked while a recording runs");
            check(pending().isFile(), "and the report still waits");
        } finally {
            r.stop();
            r.release();
        }
        View b = wait(no(), 20000);
        check(b != null, "it is asked once the recording is over");
        SystemClock.sleep(1500);
        if (b != null) touch(b, 0.5f);
        answered("Not now then", false);
        done();
    }

    @Test public void notWhileAnExportRuns() throws Exception {
        plant();
        leaveAll();
        if (android.os.Build.VERSION.SDK_INT >= 33)
            MotionEmu.ins().getUiAutomation().grantRuntimePermission(app.getPackageName(), "android.permission.POST_NOTIFICATIONS");
        android.app.NotificationManager nm = (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        java.lang.reflect.Field f = Class.forName("com.fadcam.ui.faditor.export.ExportService").getDeclaredField("NOTIFICATION_ID");
        f.setAccessible(true);
        int id = f.getInt(null);   // a running export's notice, which every process can see (ExportService#isRunning)
        nm.createNotificationChannel(new android.app.NotificationChannel("test_export", "TEST export", android.app.NotificationManager.IMPORTANCE_LOW));
        nm.notify(id, new android.app.Notification.Builder(app, "test_export").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("TEST export").build());
        try {
            SystemClock.sleep(1000);
            start(room(), AvatarRoomActivity.class);
            check(wait(title(), 6000) == null, "nothing is asked while an export runs");
        } finally {
            nm.cancel(id);
            nm.deleteNotificationChannel("test_export");
        }
        check(wait(title(), 20000) != null, "it is asked once the export is over");
        done();
    }

    // ── the pieces ───────────────────────────────────────────────────────────────────────────────────────────

    private Intent room() { return new Intent(app, AvatarRoomActivity.class); }

    private Intent studio() {
        return new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project);
    }

    private String title() { return app.getString(R.string.crash_offer_title); }

    private String no() { return app.getString(R.string.crash_offer_not_now); }

    private File pending() { return new File(app.getFilesDir(), "crash/pending.txt"); }

    private File aside() { return new File(app.getFilesDir(), "crash/kept-by-test.txt"); }

    private void plant() throws Exception {
        pending().getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(pending())) { o.write(REPORT.getBytes("UTF-8")); }
    }

    private void crashThenStart(Intent at, Class<? extends Activity> cls) throws Exception {
        plant();
        start(at, cls);
    }

    /** A crash, the next start, and one button touched once the card has settled. */
    private void press(Intent at, Class<? extends Activity> cls, String words, float along, String picture) throws Exception {
        crashThenStart(at, cls);
        View b = wait(words, 20000);
        SystemClock.sleep(1500);
        if (picture != null) shot(picture);
        if (b != null) touch(b, along);
    }

    /** As after a start of the app: nothing of it on the screen, nothing remembered. */
    private void start(Intent at, Class<? extends Activity> cls) {
        leaveAll();
        chooser.got = null;
        CrashOffer.resetForTest();
        app.startActivity(new Intent(at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        waitFor(cls);
    }

    /** The card is gone, the report too, and only Send handed it on. */
    private void answered(String what, boolean sent) {
        boolean gone = false;
        for (int i = 0; i < 40 && !gone; i++) {
            SystemClock.sleep(100);
            gone = find(title()) == null && find(no()) == null;
        }
        check(gone, what + " closes the card");
        check(!pending().isFile(), what + " ends it: the report is gone");
        check((chooser.got != null) == sent, what + (sent ? " opens the share sheet" : " sends nothing"));
    }

    private void again(String what, Intent at, Class<? extends Activity> cls) {
        start(at, cls);
        check(wait(title(), 4000) == null, what + ": the next start asks nothing");
    }

    private static void leaveAll() {
        for (int r = 0; r < 6; r++) {
            AtomicReference<Integer> n = new AtomicReference<>(0);
            MotionEmu.ins().runOnMainSync(() -> {
                for (Stage s : new Stage[]{Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.STARTED, Stage.CREATED})
                    for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s)) {
                        n.set(n.get() + 1);
                        a.finish();
                    }
            });
            if (n.get() == 0) return;
            SystemClock.sleep(700);
        }
    }

    private static Activity resumed(Class<? extends Activity> cls) {
        AtomicReference<Activity> out = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
                if (cls.isInstance(a)) out.set(a);
        });
        return out.get();
    }

    private static Activity waitFor(Class<? extends Activity> cls) {
        for (int i = 0; i < 300; i++) {
            Activity a = resumed(cls);
            if (a != null) return a;
            SystemClock.sleep(100);
        }
        throw new AssertionError(cls.getSimpleName() + " did not open");
    }

    private static View wait(String words, long ms) {
        for (long end = SystemClock.uptimeMillis() + ms; ; SystemClock.sleep(60)) {
            View v = find(words);
            if (v != null || SystemClock.uptimeMillis() > end) return v;
        }
    }

    /** A shown view that says (or starts with) these words, in any of the app's windows, newest window first. */
    private static View find(String words) {
        AtomicReference<View> hit = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            try {
                Class<?> g = Class.forName("android.view.WindowManagerGlobal");
                java.lang.reflect.Field f = g.getDeclaredField("mViews");
                f.setAccessible(true);
                @SuppressWarnings("unchecked") List<View> all = (List<View>) f.get(g.getMethod("getInstance").invoke(null));
                for (int i = all.size() - 1; i >= 0 && hit.get() == null; i--)
                    if (all.get(i).isAttachedToWindow() && all.get(i).isShown()) hit.set(says(all.get(i), words));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        return hit.get();
    }

    private static View says(View v, String words) {
        if (!v.isShown()) return null;
        if (v instanceof TextView) {
            String s = ((TextView) v).getText().toString();
            if (s.equalsIgnoreCase(words) || words.length() > 12 && s.startsWith(words)) return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = says(((ViewGroup) v).getChildAt(i), words);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static void back() {
        long t = SystemClock.uptimeMillis();   // a key without its time is dropped as stale
        for (int action = KeyEvent.ACTION_DOWN; action <= KeyEvent.ACTION_UP; action++)
            if (!MotionEmu.ins().getUiAutomation().injectInputEvent(new KeyEvent(t, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK, 0), true))
                MotionEmu.log("INFO  Back was not taken");
    }

    /** A real touch this far along the button, wherever it is at that moment. */
    private static void touch(View v, float along) {
        RectF at = new RectF();
        MotionEmu.ins().runOnMainSync(() -> {
            int[] l = new int[2];
            v.getLocationOnScreen(l);
            at.set(l[0], l[1], l[0] + v.getWidth(), l[1] + v.getHeight());
        });
        touch(at.left + at.width() * along, at.centerY());
    }

    /** Waits until it stands still: a tap aimed at where a sliding button was lands beside it. */
    private static void atRest(View v) {
        int[] l = new int[2], was = {-1, -1};
        for (int i = 0; i < 40; i++) {
            MotionEmu.ins().runOnMainSync(() -> v.getLocationOnScreen(l));
            if (l[0] == was[0] && l[1] == was[1]) return;
            was[0] = l[0];
            was[1] = l[1];
            SystemClock.sleep(80);
        }
    }

    private static void touch(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), i == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  a touch was not taken");
            e.recycle();
            if (i == 0) SystemClock.sleep(60);
        }
        MotionEmu.log("touched " + (int) x + "," + (int) y);
    }

    private static void shot(String name) {
        try {
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("crash-card"), name.replace(' ', '-') + ".png"));
        } catch (Exception e) {
            MotionEmu.log("INFO  no picture: " + e);
        }
    }

    private static final class Chooser extends Instrumentation.ActivityMonitor {
        volatile Intent got;

        @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
            if (!Intent.ACTION_CHOOSER.equals(i.getAction())) return null;
            got = i;
            return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
        }
    }
}

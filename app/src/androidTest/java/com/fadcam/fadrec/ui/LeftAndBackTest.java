package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.RecorderSays;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceUtils;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CAP-leaveclose: Capture is left while a film is still being closed, and come back to. Runs on the app without the mend too: the
 * lines "PRESS" are then what it is measured against. The storage is made slow on the take's own file line.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class LeftAndBackTest extends StateWalkTakeCase {
    private static final int[] AFTER = {300, 1000, 3000};

    /** Left at once and back, Record again so long after Stop; the film closes as it always does. */
    @Test public void a_recordAgainAfterAnOrdinaryClose() throws Exception {
        for (int ms : AFTER) again("ordinary", ms, 0);
    }

    @Test public void b_recordAgainWhileItClosesSlowly() throws Exception {
        for (int ms : AFTER) again("slow", ms, 12_000);
    }

    /** The same by the phone's Home button and the app's icon. */
    @Test public void c_homeBackAndRecordWhileItCloses() throws Exception {
        begin();
        int clock = end(15_000);
        long stopped = SystemClock.elapsedRealtime();
        File first = only();
        homeAndBack(1000);
        press("home, slow", stopped);
        both("home, slow", first, clock);
    }

    /** Asked for out of sight, as Remote does, twice: it films once the film is closed, one take; not long after the press. */
    @Test public void h_askedForOutOfSight() throws Exception { outside(false, 0, 7000, 25_000); }

    /** The app's own button on the home screen: it has a screen of its own for a moment. */
    @Test public void i_theButtonOnTheHomeScreen() throws Exception { outside(true, 0, 15_000); }

    private void outside(boolean button, int... late) throws Exception {
        for (int slow : late) {
            begin();
            int clock = end(slow);
            long stopped = SystemClock.elapsedRealtime();
            File first = only();
            before.add(first);
            mine.add(first);
            shell("input keyevent 3");
            while (SystemClock.elapsedRealtime() - stopped < 2000) sleep(10);
            RecorderSays.saidForTest.clear();
            int turnedAway = turnedAway();
            ask(button);
            sleep(1000);
            if (!button) ask(false);
            long asked = SystemClock.elapsedRealtime() - 1000;
            boolean waitingSeen = false;
            while (SystemClock.elapsedRealtime() - asked < 14_000 && fresh().isEmpty()) {
                if (slow > 10_000 && !button) {
                    notFilming("while the press waits or is dropped");
                    if (!waitingSeen && SystemClock.elapsedRealtime() - asked > 3000) {
                        waitingSeen = true;
                        shade("press_waits");
                    }
                }
                sleep(50);
            }
            long after = SystemClock.elapsedRealtime() - asked;
            boolean films = !fresh().isEmpty();
            Log.i(TAG, "OUTSIDE | " + (button ? "home screen button" : "out of sight") + " | film closes " + slow + " ms late | asked " + (asked - stopped) + " ms after Stop | " + (films ? "films " + after + " ms after that"
                    : "does not film"));
            sleep(Math.max(0, 32_000 - (SystemClock.elapsedRealtime() - stopped)));
            boolean said = RecorderSays.saidForTest.contains(R.string.camera_resources_cooldown) || turnedAway() > turnedAway;
            Log.i(TAG, "OUTSIDE | said: dropped " + RecorderSays.saidForTest.contains(R.string.camera_resources_cooldown) + ", turned away " + (turnedAway() - turnedAway));
            assertTrue("more than one take: " + fresh(), fresh().size() <= 1);
            assertEquals("a take begins long after the press", films, !fresh().isEmpty());
            assertTrue("nothing films and nothing is said", films || said);
            if (RecorderSays.saidForTest.contains(R.string.camera_resources_cooldown)) {
                notFilming("after the press was dropped");
                assertTrue("the word stands in no notification", toldInANotification());
                shade("press_dropped");
            }
            whole((button ? "home screen button, " : "out of sight, ") + slow + ", first", first, clock);
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            sleep(3000);
            if (!films) continue;
            int second = end(0);
            sleep(15_000);
            File next = only();
            whole((button ? "home screen button, " : "out of sight, ") + slow + ", second", next, second);
            before.add(next);
            mine.add(next);
        }
    }

    /** While a press from outside waits, the notification has a Stop: it takes the press back, and the film before it is whole. */
    @Test public void j_stopOnTheNotificationWhileAPressWaits() throws Exception {
        waits("Stop on the notification", false, null, () -> { }, () -> {
            shade("press_waits_stop");
            Notification.Action stop = stopButton();
            if (stop == null) return "the notification has no Stop while a press waits";
            try {
                stop.actionIntent.send();
            } catch (android.app.PendingIntent.CanceledException e) {
                return "Stop did nothing: " + e;
            }
            sleep(700);
            return stopButton() != null ? "the notification still has a Stop after it" : !notice().equals(saving()) ? "the film before it is no longer called being saved: " + notice() : null;
        });
    }

    /** The phone was open at the press and is locked when the film is closed: nobody is filmed by surprise, and it is told. */
    @Test public void k_lockedWhileAPressWaits() throws Exception {
        waits("locked while it waits", false, "record_next_locked", () -> { }, () -> {
            shell("input keyevent 223");
            return null;
        });
    }

    /** A phone that lies there dark when Remote asks for a take films all the same. */
    @Test public void l_darkBeforeThePress() throws Exception {
        waits("dark before the press", true, null, () -> shell("input keyevent 223"), () -> null);
    }

    /** Locked and opened again before the film is closed: the press counts. */
    @Test public void m_lockedAndBackWhileAPressWaits() throws Exception {
        waits("locked and back", true, null, () -> { }, () -> {
            shell("input keyevent 223");
            sleep(1000);
            awake();
            return null;
        });
    }

    private interface Meanwhile { String does(); }

    /** A press out of sight 2.5 s after Stop, with the film closed at 10 s. {@code meanwhile} says what went wrong, or null. */
    private void waits(String how, boolean films, String word, Runnable beforeThePress, Meanwhile meanwhile) throws Exception {
        begin();
        int clock = end(10_000);
        long stopped = SystemClock.elapsedRealtime();
        File first = only();
        before.add(first);
        mine.add(first);
        boolean began = false;
        String wrong;
        try {
            shell("input keyevent 3");
            sleep(700);
            beforeThePress.run();
            while (SystemClock.elapsedRealtime() - stopped < 2500) sleep(10);
            RecorderSays.saidForTest.clear();
            ask(false);
            sleep(800);
            wrong = meanwhile.does();
            while (SystemClock.elapsedRealtime() - stopped < 24_000 && !began) {
                began = !fresh().isEmpty();
                sleep(50);
            }
        } finally {
            awake();
        }
        int id = word == null ? 0 : rig.app.getResources().getIdentifier(word, "string", rig.app.getPackageName());
        boolean told = RecorderSays.saidForTest.contains(id);
        Log.i(TAG, "WAITS | " + how + " | " + (began ? "films " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop" : "does not film") + " | said " + RecorderSays.saidForTest.size() + " | wrong: " + wrong);
        if (!films && !began) notFilming(how);
        if (word != null && told) shade("press_dropped_locked");
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(3000);
        if (began) {
            end(0);
            sleep(15_000);
            mine.addAll(fresh());
        }
        assertEquals(how + ": nothing went wrong on the way", null, wrong);
        assertEquals(how + ": a take begins", films, began);
        if (word != null) assertTrue(how + ": nothing is said", told);
        whole(how + ", first", first, clock);
    }

    private static void awake() {
        shell("input keyevent 224");
        sleep(500);
        shell("wm dismiss-keyguard");
        sleep(500);
    }

    private Notification.Action stopButton() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() != 1 || n.getNotification().actions == null) continue;
            for (Notification.Action a : n.getNotification().actions) if (rig.app.getString(R.string.button_stop).contentEquals(String.valueOf(a.title))) return a;
        }
        return null;
    }

    /** What Remote's page, the other phone and every screen of the app go by. */
    private void notFilming(String when) {
        assertFalse("the app says it is recording " + when, prefs.isRecordingInProgress());
        assertFalse("Remote's page says it is recording " + when, com.fadcam.streaming.RemoteStreamManager.getInstance().isRecording());
    }

    private boolean toldInANotification() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (rig.app.getString(R.string.camera_resources_cooldown).contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)))) return true;
        }
        return false;
    }

    /** The phone's notifications, pulled down over the home screen, as a picture. */
    private void shade(String name) {
        shell("cmd statusbar expand-notifications");
        sleep(1500);
        rig.shot(shot(name));
        shell("cmd statusbar collapse");
        sleep(500);
    }

    /** How often the recorder turned a take away with its toast: the line it writes right beside it. */
    private int turnedAway() {
        return shell("logcat -d -s RecordingService:W").split("START_RECORDING rejected - camera resources", -1).length;
    }

    private void ask(boolean button) {
        if (button) {
            rig.app.startActivity(new android.content.Intent(rig.app, com.fadcam.RecordingStartActivity.class)
                    .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE, com.fadcam.RecordingStartActivity.CAMERA_MODE_BACK)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        androidx.core.content.ContextCompat.startForegroundService(rig.app, new android.content.Intent(rig.app, RecordingService.class)
                .setAction(com.fadcam.Constants.INTENT_ACTION_START_RECORDING));
    }

    /** Closed at once: the words of the notification do not change before it goes. */
    @Test public void d_theNoticeOfAnOrdinaryClose() throws Exception {
        begin();
        end(0);
        List<String> seen = notices(6000);
        Log.i(TAG, "NOTICE ordinary: " + seen);
        assertEquals("the notification is gone", "none", seen.get(seen.size() - 1));
    }

    /** Away while it closes: one notification, with the words, until the film is closed; and the service with it. */
    @Test public void e_theNoticeWhileItClosesSlowly() throws Exception {
        begin();
        int clock = end(15_000);
        File film = only();
        shell("input keyevent 3");
        sleep(2000);
        for (int i = 0; i < 8; i++) {
            assertEquals("NOTICE slow, " + (i + 2) + " s after Stop", saving(), notice());
            assertTrue("the service is there", ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
            sleep(1000);
        }
        until("the film is closed: the notification goes", 15_000, () -> notice().equals("none"));
        until("and the service", 3000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
        whole("slow, left", film, clock);
    }

    /** What closes the film falls over: the notification goes all the same. */
    @Test public void f_theNoticeWhenClosingFails() throws Exception {
        begin();
        Object work = work();
        Field f = work.getClass().getDeclaredField("emptyTake");
        f.setAccessible(true);
        f.set(work, null);
        end(0);
        shell("input keyevent 3");
        until("the notification goes", 20_000, () -> notice().equals("none"));
        sleep(3000);
        assertEquals("and does not come back", "none", notice());
        until("and the service", 3000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
    }

    /** It never comes to an end: after two minutes the notification goes, and the service. */
    @Test public void g_theNoticeAtTheLimit() throws Exception {
        begin();
        Object lock = field(field(field(work(), "glRecordingPipeline"), "mediaMuxer"), "muxerLock");
        Thread holds = new Thread(() -> {
            synchronized (lock) { SystemClock.sleep(150_000); }
        });
        holds.start();
        end(0);
        long stopped = SystemClock.elapsedRealtime();
        shell("input keyevent 3");
        sleep(105_000);
        assertEquals("NOTICE at 1 minute 45", saving(), notice());
        until("the notification goes at two minutes", 25_000, () -> notice().equals("none"));
        Log.i(TAG, "NOTICE gone " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop");
        holds.join();
        until("what closes the film has come to its end: the service goes", 15_000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
        sleep(8000);
        assertEquals("and does not come back", "none", notice());
    }

    // ----

    private void again(String how, int ms, int slow) throws Exception {
        begin();
        int clock = end(slow);
        long stopped = SystemClock.elapsedRealtime();
        File first = only();
        tap(byId(R.id.capture_back));
        until("the lobby", 10_000, () -> shown(byId(R.id.lobby_new_row)));
        while (SystemClock.elapsedRealtime() - stopped < ms) sleep(10);
        main(() -> {
            activity().switchFragment(0, false);
            return null;
        });
        press(how + ", back at " + ms, stopped);
        both(how + ", back at " + ms, first, clock);
    }

    /** Record as a person would: again every 1.5 s when nothing begins. */
    private void press(String how, long stopped) {
        until("Capture's Record button", 10_000, () -> shown(byId(R.id.capture_record)));
        long first = SystemClock.elapsedRealtime();
        int n = 0;
        while (clock() < 1) {
            assertTrue(how + ": nothing films after " + n + " presses", SystemClock.elapsedRealtime() - first < 60_000);
            if (!prefs.isRecordingInProgress()) {
                tap(byId(R.id.capture_record));
                n++;
            }
            long end = SystemClock.elapsedRealtime() + 1500;
            while (SystemClock.elapsedRealtime() < end && clock() < 1) sleep(50);
        }
        Log.i(TAG, String.format(Locale.US, "PRESS | %s | first press %d ms after Stop | films (1 s on the clock) %d ms after that | presses %d",
                how, first - stopped, SystemClock.elapsedRealtime() - first, n));
    }

    private void both(String how, File first, int clock) throws Exception {
        until("the second films", 30_000, () -> clock() >= 5);
        int second = end(0);
        sleep(20_000);
        before.add(first);
        whole(how + ", first", first, clock);
        File next = only();
        whole(how + ", second", next, second);
        before.add(next);           // the next round looks for its own
        mine.add(first);
        mine.add(next);
    }

    private final List<File> mine = new ArrayList<>();
    /** Just before the last Stop. */
    private long pressed;

    @org.junit.After public void away() {
        for (File f : mine) f.delete();
    }

    private void begin() {
        if (byId(R.id.capture_record) == null || !shown(byId(R.id.capture_record))) {
            walkIn();
            mode(R.string.capture_ui_mode_camera_hint);
        }
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
    }

    /** Stop; the storage stands still for so long from that moment on. What the clock said. */
    private int end(int slow) throws Exception {
        if (slow > 0) {
            FileLine line = (FileLine) field(field(field(work(), "glRecordingPipeline"), "mediaMuxer"), "line");
            line.then(() -> SystemClock.sleep(slow));
        }
        int at = clock();
        pressed = SystemClock.elapsedRealtime();
        tap(byId(R.id.capture_record));
        until("the take is over", 10_000, () -> !prefs.isRecordingInProgress());
        return at;
    }

    /** Pictures and sound, and not much shorter than the clock said. An emulator's first picture may come two seconds late. */
    private void whole(String how, File film, int clock) throws Exception {
        long[] v = {0, 0}, a = {0, 0};
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(film.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                long[] t = String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video") ? v : a;
                x.selectTrack(i);
                while (x.getSampleTime() >= 0) {
                    t[0]++;
                    t[1] = Math.max(t[1], x.getSampleTime() / 1000);
                    if (!x.advance()) break;
                }
                x.unselectTrack(i);
                x.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
        } finally {
            x.release();
        }
        Log.i(TAG, "FILM | " + how + " | clock " + clock + " s | pictures " + v[0] + " to " + v[1] + " ms | sound " + a[0] + " to " + a[1] + " ms");
        assertTrue(how + ": the film is not whole: " + v[0] + " pictures to " + v[1] + " ms, the clock said " + clock + " s",
                v[0] > 0 && v[1] > clock * 1000L - 3000);
    }

    /** What the camera take's notification says and how many of the app's there are, each time it changes. */
    private List<String> notices(long ms) {
        List<String> seen = new ArrayList<>();
        long end = SystemClock.elapsedRealtime() + ms;
        while (SystemClock.elapsedRealtime() < end) {
            String now = notice();
            if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(now)) seen.add(now);
            if (now.equals(saving())) assertTrue("the words change less than half a second after Stop", SystemClock.elapsedRealtime() - pressed >= 500);
            sleep(20);
        }
        return seen;
    }

    private String notice() {
        String out = null;
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            String title = String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE));
            if (n.getId() != 1 && !title.equals(saving())) continue;
            assertTrue("two notifications of one take: " + out + " and " + title, out == null);
            out = title;
        }
        return out == null ? "none" : out;
    }

    /** By name: the app without the mend has no such words. */
    private String saving() {
        int id = rig.app.getResources().getIdentifier("record_saving", "string", rig.app.getPackageName());
        return id == 0 ? "(this app has no words for it)" : rig.app.getString(id);
    }

    private static Object work() throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (s instanceof RecordingService) return field(s, "work");
        throw new AssertionError("the camera's service is not there");
    }

    private static Object field(Object of, String name) throws Exception {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(of);
            } catch (NoSuchFieldException e) { /* further up */ }
        }
        throw new NoSuchFieldException(name);
    }
}

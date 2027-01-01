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

import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.RecorderSays;
import com.fadcam.services.RecordingService;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** CAP-leaveclose: takes whose film closes slowly, left and asked for again. What {@link LeftAndBackTest} and {@link PressWaitsTest} share. */
abstract class LeftAndBackCase extends StateWalkTakeCase {
    void outside(boolean button, int... late) throws Exception {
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
            boolean said = RecorderSays.saidForTest.contains(R.string.record_refused_still_saving) || turnedAway() > turnedAway;
            Log.i(TAG, "OUTSIDE | said: dropped " + RecorderSays.saidForTest.contains(R.string.record_refused_still_saving) + ", turned away " + (turnedAway() - turnedAway));
            assertTrue("more than one take: " + fresh(), fresh().size() <= 1);
            assertEquals("a take begins long after the press", films, !fresh().isEmpty());
            assertTrue("nothing films and nothing is said", films || said);
            if (RecorderSays.saidForTest.contains(R.string.record_refused_still_saving)) {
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

    static String record(java.lang.reflect.Method m, Object remote, String want) {
        try {
            return String.valueOf(m.invoke(remote, want));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** How the take is asked for out of sight. */
    Runnable press = () -> ask(false);

    interface Meanwhile { String does(); }

    /** A press out of sight 2.5 s after Stop, with the film closed at 10 s. {@code meanwhile} says what went wrong, or null. */
    void waits(String how, boolean films, String word, Runnable beforeThePress, Meanwhile meanwhile) throws Exception {
        waits(how, films, word, 2500, 10_000, beforeThePress, meanwhile);
    }

    void waits(String how, boolean films, String word, int pressAt, int slow, Runnable beforeThePress, Meanwhile meanwhile) throws Exception {
        begin();
        int clock = end(slow);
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
            while (SystemClock.elapsedRealtime() - stopped < pressAt) sleep(10);
            RecorderSays.saidForTest.clear();
            press.run();
            sleep(800);
            wrong = meanwhile.does();
            while (SystemClock.elapsedRealtime() - stopped < slow + 14_000 && !began) {
                began = !fresh().isEmpty();
                sleep(50);
            }
        } finally {
            wakeUp();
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

    static void wakeUp() {
        shell("input keyevent 224");
        sleep(500);
        shell("wm dismiss-keyguard");
        sleep(500);
    }

    Notification.Action stopButton() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() != 1 || n.getNotification().actions == null) continue;
            for (Notification.Action a : n.getNotification().actions) if (rig.app.getString(R.string.button_stop).contentEquals(String.valueOf(a.title))) return a;
        }
        return null;
    }

    /** What Remote's page, the other phone and every screen of the app go by. */
    void notFilming(String when) {
        assertFalse("the app says it is recording " + when, prefs.isRecordingInProgress());
        assertFalse("Remote's page says it is recording " + when, com.fadcam.streaming.RemoteStreamManager.getInstance().isRecording());
    }

    boolean toldInANotification() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (rig.app.getString(R.string.record_refused_still_saving).contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)))) return true;
        }
        return false;
    }

    /** The phone's notifications, pulled down over the home screen, as a picture. */
    void shade(String name) {
        shell("cmd statusbar expand-notifications");
        sleep(1500);
        rig.shot(shot(name));
        shell("cmd statusbar collapse");
        sleep(500);
    }

    /** How often the recorder turned a take away with its toast: the line it writes right beside it. */
    int turnedAway() {
        return shell("logcat -d -s RecordingService:W").split("START_RECORDING rejected - camera resources", -1).length;
    }

    void ask(boolean button) {
        if (button) {
            rig.app.startActivity(new android.content.Intent(rig.app, com.fadcam.RecordingStartActivity.class)
                    .putExtra(com.fadcam.RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE, com.fadcam.RecordingStartActivity.CAMERA_MODE_BACK)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        androidx.core.content.ContextCompat.startForegroundService(rig.app, new android.content.Intent(rig.app, RecordingService.class)
                .setAction(com.fadcam.Constants.INTENT_ACTION_START_RECORDING));
    }

    void again(String how, int ms, int slow) throws Exception {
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
    void press(String how, long stopped) {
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

    void both(String how, File first, int clock) throws Exception {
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

    final List<File> mine = new ArrayList<>();

    /** Just before the last Stop. */
    long pressed;

    @org.junit.After public void away() {
        for (File f : mine) f.delete();
    }

    void begin() {
        if (byId(R.id.capture_record) == null || !shown(byId(R.id.capture_record))) {
            walkIn();
            mode(R.string.capture_ui_mode_camera_hint);
        }
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
    }

    /** Stop; the storage stands still for so long from that moment on. What the clock said. */
    int end(int slow) throws Exception {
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
    void whole(String how, File film, int clock) throws Exception { whole(how, film, null, clock); }

    void whole(String how, File film, java.io.FileDescriptor fd, int clock) throws Exception {
        long[] v = {0, 0}, a = {0, 0};
        MediaExtractor x = new MediaExtractor();
        try {
            if (fd == null) x.setDataSource(film.getAbsolutePath());
            else x.setDataSource(fd);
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
    List<String> notices(long ms) {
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

    String notice() {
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
    String saving() {
        int id = rig.app.getResources().getIdentifier("record_saving", "string", rig.app.getPackageName());
        return id == 0 ? "(this app has no words for it)" : rig.app.getString(id);
    }

    static Object work() throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (s instanceof RecordingService) return field(s, "work");
        throw new AssertionError("the camera's service is not there");
    }

    static Object field(Object of, String name) throws Exception {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(of);
            } catch (NoSuchFieldException e) { /* further up */ }
        }
        throw new NoSuchFieldException(name);
    }

    /** Away for a moment and back, so that Capture asks for its picture again. */
    void covered() {
        shell("input keyevent 3");
        sleep(1200);
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
    }

    static boolean closes(Object work) { return main(() -> (Boolean) field(work, "puttingAway")); }

    interface Look { String wrong(); }

    /** Looks again and again until the film is closed; what went wrong first, or null. */
    String whileItCloses(Object work, long stopped, Look look) {
        String wrong = null;
        int looks = 0;
        while (closes(work)) {
            assertTrue("the film is never closed", SystemClock.elapsedRealtime() - stopped < 50_000);
            String now = look.wrong();
            if (wrong == null && now != null && closes(work)) wrong = now + ", " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop, and the film was not closed yet";
            looks++;
            sleep(200);
        }
        android.util.Log.i(TAG, "COVERED | closed " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop | looked " + looks + " times | wrong: " + wrong);
        assertTrue("the film was closed too soon for this case: " + looks, looks > 10);
        return wrong;
    }

    void byFinger(boolean shortTake) throws Exception {
        String how = shortTake ? "by finger, short" : "by finger";
        begin();
        Object work = work();
        int clock = end(25_000);
        long stopped = SystemClock.elapsedRealtime();
        java.io.File first = only();
        before.add(first);
        mine.add(first);
        covered();
        sleep(1000);
        tap(byId(com.fadcam.R.id.capture_record));
        long pressed = SystemClock.elapsedRealtime();
        until("the second films", 40_000, () -> prefs.isRecordingInProgress() && !fresh().isEmpty());
        android.util.Log.i(TAG, "BY FINGER | pressed " + (pressed - stopped) + " ms after Stop | films " + (SystemClock.elapsedRealtime() - pressed) + " ms after that | the first still closes " + closes(work));
        sleep(4000);
        int second = -1;
        if (shortTake) {
            second = end(0);
            shell("input keyevent 3");
        }
        String wrong = whileItCloses(work, stopped, () -> !com.fadcam.utils.ServiceUtils.isServiceRunning(rig.app, com.fadcam.services.RecordingService.class) ? "no service"
                : notice().equals("none") ? "no notification" : null);
        if (shortTake) {
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        } else second = end(0);
        sleep(15_000);
        mine.addAll(fresh());
        assertEquals("takes made by the finger", 1, fresh().size());
        whole(how + ", first", first, clock);
        whole(how + ", second", fresh().iterator().next(), second);
        assertEquals("nothing went wrong on the way", null, wrong);
    }
}

package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceUtils;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** CAP-twoclosing: a take by finger while the film before it still closes, stopped and left before that film is closed. The app is looked after till the last one is. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class TwoFilmsCloseTest extends LeftAndBackCase {
    /** The same, with the second take stopped and the app left before the first film is closed. */
    @Test public void y_shortTakeByFingerWhileItCloses() throws Exception { byFinger(true); }

    /** The older film is closed while the newer one is still closing. */
    @Test public void za_theOlderIsClosedFirst() throws Exception {
        Object one = take(22_000, 4000);
        Object two = take(25_000, 4000);
        shell("input keyevent 3");
        String wrong = whileItCloses(two, stopped(1), this::alone);
        assertFalse("the older film was not closed first", closes(one));
        over("the older first", wrong);
    }

    /** Three takes in a row: two older films close at once. */
    @Test public void zb_threeQuickTakes() throws Exception {
        Object one = take(28_000, 4000);
        take(25_000, 2500);
        Object three = take(0, 2500);
        Log.i(TAG, "TOGETHER | older films at the third Stop: " + most);
        assertEquals("two older films did not close at once", 2, most);
        shell("input keyevent 3");
        String wrong = null;
        for (long end = SystemClock.elapsedRealtime() + 50_000; olderFilms() > 0 || closes(three); sleep(200)) {
            assertTrue("the films are never closed", SystemClock.elapsedRealtime() < end);
            String now = alone();
            if (wrong == null && now != null && olderFilms() > 0) wrong = now + ", with " + olderFilms() + " older films not closed";
        }
        assertFalse("the first film", closes(one));
        over("three", wrong);
    }

    /** Stop while both close, and again while only the older one does: it is answered once at most, and nothing is let go. */
    @Test public void zc_stopWhileBothClose() throws Exception {
        Object one = take(28_000, 4000);
        Object two = take(6000, 2500);
        AtomicInteger told = new AtomicInteger();
        BroadcastReceiver hears = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { told.incrementAndGet(); }
        };
        sleep(1000);        // the take's own Stop has been told by now
        ContextCompat.registerReceiver(rig.app, hears, new IntentFilter(Constants.BROADCAST_ON_RECORDING_STOPPED), ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            boolean both = closes(one) && closes(two);
            stop();
            sleep(1500);
            int first = told.getAndSet(0);
            until("the newer film is closed", 20_000, () -> !closes(two));
            sleep(500);
            boolean only = closes(one);
            told.set(0);
            stop();
            sleep(1500);
            int second = told.get();
            Log.i(TAG, "TOGETHER | Stop while both close (" + both + "): told " + first + " times | while only the older does (" + only + "): " + second);
            assertTrue("the films did not close together", both && only);
            assertTrue("a Stop is answered " + first + " and " + second + " times", first <= 1 && second <= 1);
        } finally {
            rig.app.unregisterReceiver(hears);
        }
        shell("input keyevent 3");
        String wrong = null;
        for (long end = SystemClock.elapsedRealtime() + 50_000; closes(one); sleep(200)) {
            assertTrue("the film is never closed", SystemClock.elapsedRealtime() < end);
            String now = alone();
            if (wrong == null && now != null && closes(one)) wrong = now;
        }
        over("Stop while both close", wrong);
    }

    /** A take runs while the two minutes of an older film run out that is never closed: notification and wake lock of the take stay. */
    @Test public void zd_theTimeOfAnOlderFilmRunsOutInATake() throws Exception {
        begin();
        String says = notice();
        PowerManager.WakeLock own = (PowerManager.WakeLock) field(work(), "recordingWakeLock");
        neverClosed();
        long from = SystemClock.elapsedRealtime();
        String wrong = null;
        while (SystemClock.elapsedRealtime() - from < 124_000) {
            String now = notice();
            if (wrong == null && (now.equals("none") || now.equals(saving()))) wrong = "the notification says " + now + " and not " + says;
            if (wrong == null && !own.isHeld()) wrong = "the take's wake lock is let go";
            if (wrong == null && SystemClock.elapsedRealtime() - from < 115_000 && (olderFilms() != 1 || !keptAwake())) wrong = "the older film was given up after " + (SystemClock.elapsedRealtime() - from) + " ms";
            sleep(500);
        }
        assertEquals("nothing went wrong on the way", null, wrong);
        assertEquals("the older film is still waited for", 0, olderFilms());
        assertFalse("its wake lock is still held", keptAwake());
        assertTrue("the take is over", prefs.isRecordingInProgress());
        films.add(only());
        clocks.add(end(0));
        mine.addAll(films);
        over("past the two minutes", null);
    }

    /** The same with the take stopped and the app left: the service goes when the two minutes are over, not before and not never. */
    @Test public void ze_anOlderFilmIsNeverClosed() throws Exception {
        begin();
        neverClosed();
        long from = SystemClock.elapsedRealtime();
        films.add(only());
        Object work = work();
        clocks.add(end(0));
        mine.addAll(films);
        shell("input keyevent 3");
        until("its own film is closed", 30_000, () -> !closes(work));
        String wrong = null;
        while (SystemClock.elapsedRealtime() - from < 115_000) {
            String now = alone();
            if (wrong == null && now != null) wrong = now + ", " + (SystemClock.elapsedRealtime() - from) + " ms after the older film was handed over";
            sleep(500);
        }
        until("it is given up", 15_000, () -> olderFilms() == 0);
        over("never closed", wrong);
    }

    // ----

    private final List<File> films = new ArrayList<>();
    private final List<Integer> clocks = new ArrayList<>();
    private final List<Long> stops = new ArrayList<>();
    private int most;

    private long stopped(int take) { return stops.get(take); }

    /** One more take by finger, {@code ms} long at least, whose film closes {@code slow} late. Its work. */
    private Object take(int slow, int ms) throws Exception {
        if (films.isEmpty()) begin();
        else {
            covered();
            sleep(700);
            tap(byId(R.id.capture_record));
            until("the next take films", 40_000, () -> prefs.isRecordingInProgress() && !fresh().isEmpty());
            sleep(ms);
        }
        Object work = work();
        clocks.add(end(slow));
        stops.add(SystemClock.elapsedRealtime());
        File film = only();
        films.add(film);
        before.add(film);
        mine.add(film);
        most = Math.max(most, olderFilms());
        Log.i(TAG, "TOGETHER | take " + films.size() + " stopped " + (stops.get(stops.size() - 1) - stops.get(0)) + " ms after the first | older films closing " + olderFilms());
        return work;
    }

    /** What the last film needs while the app is away; null when it is all there. */
    private String alone() {
        if (!ServiceUtils.isServiceRunning(rig.app, RecordingService.class)) return "no service";
        if (!notice().equals(saving())) return "the notification says " + notice();
        return olderFilms() > 0 && !keptAwake() ? "no wake lock" : null;
    }

    /** All is closed: nothing stays behind, and every film is whole. */
    private void over(String how, String wrong) throws Exception {
        if (!prefs.isRecordingInProgress()) shell("input keyevent 3");
        sleep(4000);
        String left = (ServiceUtils.isServiceRunning(rig.app, RecordingService.class) ? "the service " : "") + (notice().equals("none") ? "" : "a notification ") + (keptAwake() ? "a wake lock " : "") + (olderFilms() > 0 ? "a film " : "");
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(8000);
        for (int i = 0; i < films.size(); i++) whole(how + ", film " + (i + 1), films.get(i), clocks.get(i));
        assertEquals("nothing went wrong on the way", null, wrong);
        assertEquals("this stays behind when all is closed", "", left);
    }

    private void stop() { rig.app.startService(new Intent(rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING)); }

    private static Object still(String name) throws Exception {
        Field f = RecordingService.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static int olderFilms() { return main(() -> ((Map<?, ?>) still("older")).size()); }

    private static boolean keptAwake() {
        return main(() -> {
            PowerManager.WakeLock l = (PowerManager.WakeLock) still("awake");
            return l != null && l.isHeld();
        });
    }

    /** A service that ended over its film and is gone, and the film never reports that it is closed. */
    private void neverClosed() throws Exception {
        Notification n = new Notification.Builder(rig.app, "never").setSmallIcon(R.drawable.stop_rounded).setContentTitle(saving()).build();
        main(() -> {
            RecordingService gone = new RecordingService();
            Method attach = android.content.ContextWrapper.class.getDeclaredMethod("attachBaseContext", Context.class);
            attach.setAccessible(true);
            attach.invoke(gone, rig.app);
            Field work = RecordingService.class.getDeclaredField("work");
            work.setAccessible(true);
            work.set(gone, java.lang.reflect.Proxy.newProxyInstance(TwoFilmsCloseTest.class.getClassLoader(), new Class<?>[]{cc.joycreator.record.CameraWork.class},
                    (p, m, a) -> m.getReturnType() == int.class ? 0 : null));
            Method closing = RecordingService.class.getDeclaredMethod("closing", Notification.class), afresh = RecordingService.class.getDeclaredMethod("afresh", Intent.class, boolean.class);
            closing.setAccessible(true);
            afresh.setAccessible(true);
            closing.invoke(gone, n);
            afresh.invoke(gone, null, false);
            gone.onDestroy();
            return null;
        });
        assertEquals("the older film was not handed over", 1, olderFilms());
        assertTrue("no wake lock for it", keptAwake());
    }
}

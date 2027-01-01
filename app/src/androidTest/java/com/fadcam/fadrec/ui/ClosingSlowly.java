package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A take of the screen whose film is closed only when the test lets go of it, and everything that is said and shown meanwhile.
 * The film is the recorder's own: only the return of its stopRecording is held back, as a full card or a slow encoder does.
 *
 * <p>What is wrong is collected and told at the end, so that one fault does not hide the next.</p>
 */
final class ClosingSlowly {
    static final String TAG = "StartRefused";
    private static final String START = "handleStartRecording: Starting screen recording", NOT = "Not recording.";

    private final Context app;
    private final SharedPreferencesManager prefs;
    private final boolean old, had, was;
    private final String sound;
    private final long since = System.currentTimeMillis();
    private final Set<File> before;
    private final StringBuilder wrong = new StringBuilder();
    private final CountDownLatch closing = new CountDownLatch(1), go = new CountDownLatch(1);
    /** Every state and word sent to the screens of the app, in order. */
    final List<String> told = new CopyOnWriteArrayList<>();
    private volatile ScreenFilm held;
    private Thread.UncaughtExceptionHandler usual;

    private final BroadcastReceiver ears = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String s = i.getStringExtra("recordingState");
            told.add(s != null ? s : String.valueOf(i.getAction()).replaceAll(".*[._]", ""));
        }
    };

    ClosingSlowly(Context app, boolean old) {
        this.app = app;
        this.old = old;
        prefs = SharedPreferencesManager.getInstance(app);
        had = OldRecorder.saved(app);
        was = OldRecorder.on(app);
        sound = prefs.getScreenRecordingAudioSource();
        before = films();
        OldRecorder.set(app, old);
        OldRecorder.wokeForTest = null;
        RecorderSays.saidForTest.clear();
        ScreenRecordingService.brokeForTest.clear();
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            HoverRig.ui().grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        shell("appops set " + app.getPackageName() + " PROJECT_MEDIA allow");
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        MediaProjectionHelper.setStayReady(app, false);
        MediaProjectionHelper.clearGrant();
        IntentFilter f = new IntentFilter(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED);
        LocalBroadcastManager.getInstance(app).registerReceiver(ears, f);
    }

    /** Lets go of everything; the phone's own choice of recorder comes back. */
    void back() {
        go.countDown();
        if (usual != null) Thread.setDefaultUncaughtExceptionHandler(usual);
        LocalBroadcastManager.getInstance(app).unregisterReceiver(ears);
        MediaProjectionHelper.setStayReady(app, false);
        app.stopService(new Intent(app, ScreenRecordingService.class));
        sleep(3000);
        MediaProjectionHelper.clearGrant();
        prefs.setScreenRecordingInProgress(false);
        prefs.setScreenRecordingState("NONE");
        prefs.setScreenRecordingAudioSource(sound);
        for (File f : fresh()) f.delete();      // only what this test filmed
        String woke = OldRecorder.wokeForTest;
        if (had) OldRecorder.set(app, was);
        else OldRecorder.forget(app);
        Log.i(TAG, (old ? "old" : "ours") + " meant, woke " + woke + "; told " + told);
        assertEquals("the recorder that filmed", old ? "old" : "ours", woke);
    }

    void wrong(String what) {
        Log.w(TAG, (old ? "old: " : "ours: ") + what);
        wrong.append("\nFAIL ").append(what);
    }

    void nothingWrong() {
        for (Throwable t : ScreenRecordingService.brokeForTest) wrong("stopping broke: " + t);
        assertTrue(wrong.toString(), wrong.length() == 0);
    }

    /** What the test itself broke is known to the recorder, and what was filmed until then is kept. */
    void brokeAndKept() throws Exception {
        List<Throwable> broke = ScreenRecordingService.brokeForTest;
        if (broke.size() != 1 || !String.valueOf(broke.get(0).getMessage()).startsWith("made by the test")) wrong("what broke is not known: " + broke);
        broke.clear();
        Set<File> all = fresh();
        if (all.size() != 1) wrong("there are " + all.size() + " films, not 1");
        for (File f : all) if (pictures(f) < 2) wrong(f.getName() + " has " + pictures(f) + " pictures");
    }

    // ---- what a person does

    /** Record, as Capture, JoyBrush and the widget ask for it. */
    void ask() {
        app.startActivity(new Intent(app, TransparentPermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(TransparentPermissionActivity.EXTRA_START_HERE, true));
    }

    void stop() {
        main(() -> {
            new MediaProjectionHelper(app).stopScreenRecording();
            return null;
        });
    }

    /** Stop in the recording's own notification. */
    void noticeStop() throws Exception {
        Notification n = notice();
        assertNotNull("the recording has no notification", n);
        n.actions[0].actionIntent.send();
    }

    /** How many Starts the recorder has got so far. */
    int starts() {
        int n = 0;
        String from = String.format(java.util.Locale.ROOT, "%d.%03d", since / 1000, since % 1000);
        // the service says it once for either recorder; the old one says it a second time when it takes it
        for (String l : shell("logcat -d -T " + from + " -s ScreenRecordingService").split("\n")) if (l.contains(START)) n++;
        return n;
    }

    /** The Start that was just pressed: has it come to the recorder, and is it kept there? */
    boolean arrived(int had) {
        for (long end = SystemClock.uptimeMillis() + 6000; SystemClock.uptimeMillis() < end; sleep(150)) {
            if (starts() > had) {
                sleep(300);
                boolean kept = kept();
                Log.i(TAG, "the Start came to the recorder, kept: " + kept);
                if (!kept) wrong("the Start came to the recorder and is not kept");
                return true;
            }
        }
        wrong("the Start never came to the recorder");
        return false;
    }

    // ---- the recorder

    private static Object field(Object of, String name) throws Exception {
        Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    private static ScreenRecordingService service() throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        Field all = thread.getClass().getDeclaredField("mServices");
        all.setAccessible(true);
        for (Object s : ((Map<?, ?>) all.get(thread)).values()) if (s instanceof ScreenRecordingService) return (ScreenRecordingService) s;
        return null;
    }

    private static Object work() throws Exception {
        ScreenRecordingService s = service();
        return s == null ? null : field(s, "work");
    }

    private String filmField() { return old ? "recordingPipeline" : "film"; }

    /** What films right now, or null. */
    ScreenFilm film() {
        return main(() -> {
            Object w = work();
            return w == null ? null : (ScreenFilm) field(w, filmField());
        });
    }

    /** A Start waits in the service until the last take is closed. */
    private boolean kept() {
        return main(() -> {
            ScreenRecordingService s = service();
            return s != null && field(s, "next") != null;
        });
    }

    /** Another take than the one that is held back, with pictures in it. */
    private boolean filmsNow() {
        ScreenFilm f = film();
        return f != null && f != held && f.picturesWritten() > 2;
    }

    void filming() {
        until("a take of the screen begins", 40_000, () -> prefs.isScreenRecordingInProgress() && filmsNow());
        sleep(2000);
    }

    /**
     * From here on this take's film is closed only when {@link #letGo} is called.
     *
     * @param breaks instead of that, something throws in the middle of stopping: handing over the screen, asked for with "stay ready"
     */
    void slow(boolean breaks) {
        main(() -> {
            Object w = work();
            Field f = w.getClass().getDeclaredField(filmField());
            f.setAccessible(true);
            ScreenFilm real = (ScreenFilm) f.get(w);
            held = (ScreenFilm) Proxy.newProxyInstance(ScreenFilm.class.getClassLoader(), new Class<?>[]{ScreenFilm.class}, (p, m, a) -> {
                switch (m.getName()) {
                    case "equals": return p == a[0];
                    case "hashCode": return System.identityHashCode(p);
                    case "toString": return "a film that closes slowly";
                    case "giveUpDisplay":
                        if (breaks) {
                            closing.countDown();
                            throw new IllegalStateException("made by the test: stopping breaks");
                        }
                        break;
                    default: break;
                }
                try {
                    return m.invoke(real, a);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                } finally {
                    if (m.getName().equals("stopRecording") && !breaks) {
                        closing.countDown();
                        Log.i(TAG, "the film is whole, and held back");
                        go.await(60, TimeUnit.SECONDS);
                        Log.i(TAG, "let go");
                    }
                }
            });
            f.set(w, held);
            return null;
        });
        if (!breaks) return;
        // A thread of the recorder that dies would take the app, and this test, with it: here it is noted and the rest is looked at.
        usual = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            if (t.getName().equals("main")) usual.uncaughtException(t, e);
            else wrong("the app would close: " + t.getName() + ": " + e);
        });
    }

    void closing() throws Exception {
        assertTrue("LOST: Stop did not reach the film", closing.await(20, TimeUnit.SECONDS));
        sleep(1200);
    }

    void letGo() { go.countDown(); }

    // ---- what is seen of it

    private Notification notice() {
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == 2) return n.getNotification();
        }
        return null;
    }

    /** What the recording's notification says while the film is closed, or after it. */
    void noticeIsQuiet(String when) {
        Notification n = notice();
        if (n == null) {
            Log.i(TAG, when + ": no notification");
            return;
        }
        int buttons = n.actions == null ? 0 : n.actions.length;
        boolean runs = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER);
        String said = n.extras.getCharSequence(Notification.EXTRA_TITLE) + " / " + n.extras.getCharSequence(Notification.EXTRA_TEXT);
        Log.i(TAG, when + ": the notification says " + said + ", clock runs: " + runs + ", buttons: " + buttons);
        if (runs || buttons > 0) wrong(when + " the notification still looks like recording: " + said + ", clock runs: " + runs + ", buttons: " + buttons);
    }

    /** The person is told that it does not record, when a Start that was kept is dropped. */
    boolean toldNotRecording() {
        for (int w : RecorderSays.saidForTest) {
            String s = app.getString(w);
            Log.i(TAG, "said: " + s);
            if (s.startsWith(NOT)) return true;
        }
        return false;
    }

    // ---- what comes of it

    /** The Start pressed while the last take was closing films now: two whole films, each with its own yes from Android. */
    void filmsAfterwards() throws Exception {
        boolean begun = false;
        for (long end = SystemClock.uptimeMillis() + 30_000; !begun && SystemClock.uptimeMillis() < end; sleep(300)) begun = filmsNow();
        if (!begun) {
            wrong("a Start pressed while the last take was closing does not film");
            return;
        }
        sleep(3000);
        stop();
        until("the second take is closed", 30_000, () -> !prefs.isScreenRecordingInProgress() && !filmsNow());
        sleep(2500);
        Set<File> all = fresh();
        for (File f : all) {
            int n = pictures(f);
            Log.i(TAG, f.getName() + ": " + n + " pictures, " + f.length() / 1024 + " kB");
            if (n < 2) wrong(f.getName() + " has " + n + " pictures");
        }
        if (all.size() != 2) wrong("there are " + all.size() + " films, not 2");
    }

    /** Nobody is filmed by surprise. */
    void nobodyFilms(int seconds, String why) {
        for (long end = SystemClock.uptimeMillis() + seconds * 1000L; SystemClock.uptimeMillis() < end; sleep(200)) {
            if (filmsNow()) {
                wrong("filmed by surprise: " + why);
                return;
            }
        }
        if (prefs.isScreenRecordingInProgress() || !"NONE".equals(prefs.getScreenRecordingState())) {
            wrong("nothing films, and the app holds it for recording: " + prefs.getScreenRecordingState());
        }
        noticeIsQuiet("afterwards");
    }

    /** A locked phone is not filmed, also when it is opened again in time. */
    void whileLocked(long ms) {
        for (long end = SystemClock.uptimeMillis() + ms; SystemClock.uptimeMillis() < end; sleep(150)) {
            if (filmsNow()) {
                wrong("it films while the phone is locked");
                return;
            }
        }
    }

    private static int pictures(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video")) continue;
                x.selectTrack(i);
                int n = 0;
                while (x.getSampleTime() >= 0) {
                    n++;
                    if (!x.advance()) break;
                }
                return n;
            }
            return 0;
        } catch (java.io.IOException e) {
            return -1;      // it does not open
        } finally {
            x.release();
        }
    }

    private Set<File> fresh() {
        Set<File> now = films();
        now.removeAll(before);
        return now;
    }

    private Set<File> films() {
        Set<File> out = new HashSet<>();
        CameraRoomCase.walk(app.getExternalFilesDir(null), out);
        CameraRoomCase.walk(app.getFilesDir(), out);
        return out;
    }
}

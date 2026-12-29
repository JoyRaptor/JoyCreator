package cc.joycreator.filming;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.services.RecordingService;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import cc.joycreator.filming.FilmRule.Says;

/**
 * Asks before anything of ours opens a camera or lights the lamp: is one of our recorders using it? It listens to the
 * recorders ({@link FilmRule} weighs what they say) and changes nothing of theirs.
 */
public final class Filming {

    private static final String TAG = "Filming";
    /** A toggle does not wait longer than this for the recorder's answer. */
    private static final long ANSWER_MS = 1000;

    private static Filming one;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FilmRule rule;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private final Runnable enough = this::answered;
    /** Held here: the settings keep only a weak hold on who listens. */
    private final SharedPreferences.OnSharedPreferenceChangeListener saved;

    @NonNull
    public static synchronized Filming of(@NonNull Context c) {
        if (one == null) one = new Filming(c.getApplicationContext());
        return one;
    }

    private Filming(Context app) {
        this.app = app;
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
        rule = new FilmRule(prefs.isRecordingInProgress());
        // The recorder saves this before it opens the camera, and we hear of it in the same moment.
        saved = (p, key) -> {
            if (key != null && !Constants.PREF_IS_RECORDING_IN_PROGRESS.equals(key)) return;
            rule.saved(prefs.isRecordingInProgress(), SystemClock.uptimeMillis());
            tell();
        };
        prefs.sharedPreferences.registerOnSharedPreferenceChangeListener(saved);
        IntentFilter f = new IntentFilter(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK);
        for (String s : new String[]{Constants.BROADCAST_ON_RECORDING_STARTED, Constants.BROADCAST_ON_RECORDING_RESUMED,
                Constants.BROADCAST_ON_RECORDING_PAUSED, Constants.BROADCAST_ON_RECORDING_STOPPED,
                Constants.BROADCAST_ON_DUAL_RECORDING_STARTED, Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED}) f.addAction(s);
        ContextCompat.registerReceiver(app, new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { heard(i); }
        }, f, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void heard(Intent i) {
        String what = String.valueOf(i.getAction());
        switch (what) {
            case Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK:
                Object s = i.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE);
                rule.answers(s == RecordingState.NONE || s == null ? Says.IDLE : s == RecordingState.PAUSED ? Says.PAUSED : Says.FILMS);
                answered();
                break;
            case Constants.BROADCAST_ON_RECORDING_STARTED:
            case Constants.BROADCAST_ON_RECORDING_RESUMED:
                rule.tells(Says.FILMS);
                break;
            case Constants.BROADCAST_ON_RECORDING_PAUSED:
                rule.tells(Says.PAUSED);
                break;
            case Constants.BROADCAST_ON_RECORDING_STOPPED:
                rule.tells(Says.IDLE);
                break;
            default:                    // front and back: seen by its service, below
        }
        tell();
    }

    // ---- what the rooms ask

    /** A film is being made with a camera, or one stands paused: leave the cameras alone. */
    public boolean taken() {
        Now n = now();
        return rule.taken(n.one, n.two, n.screen && FloatingWebcamService.isRunning, SystemClock.uptimeMillis());
    }

    /** The recorder has the lamp too. */
    public boolean hasLamp() {
        Now n = now();
        return rule.hasLamp(n.one, n.two);
    }

    /** The front-and-back recorder is at work. */
    public boolean two() { return now().two; }

    /** Told on the main thread that it may have changed. */
    public void listen(@NonNull Runnable r) { listeners.add(r); }

    public void leave(@NonNull Runnable r) { listeners.remove(r); }

    private void tell() {
        for (Runnable r : listeners) r.run();
    }

    /** Has the one-camera recorder say how it is, if it is there; {@link #listen} hears the answer. */
    @MainThread
    public boolean ask() {
        if (!now().one) return false;
        try {
            rule.asked(SystemClock.uptimeMillis());
            return app.startService(new Intent(app, RecordingService.class).setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST)) != null;
        } catch (IllegalStateException | SecurityException e) {     // from behind another app Android may refuse
            FLog.w(TAG, "the recorder could not be asked: " + e.getMessage());
            return false;
        }
    }

    /** Runs it once the recorder has said how it is: at once when that is known. */
    @MainThread
    public void sure(@NonNull Runnable then) {
        if (!rule.mustAsk(now().one) || !ask()) {
            then.run();
            return;
        }
        waiting.add(then);
        main.removeCallbacks(enough);
        main.postDelayed(enough, ANSWER_MS);
    }

    private void answered() {
        main.removeCallbacks(enough);
        List<Runnable> all = new ArrayList<>(waiting);
        waiting.clear();
        for (Runnable r : all) r.run();
    }

    // ---- which recorders are there

    private static final class Now { boolean one, two, screen; }

    /**
     * The one-camera recorder counts when it is there (it says the rest itself). The front-and-back and the screen recorder
     * cannot be asked; each stands in the foreground from before it opens a camera until its film is closed, and is not in
     * the foreground when Android only started it again after ending the app.
     */
    private Now now() {
        Now n = new Now();
        try {
            for (ActivityManager.RunningServiceInfo s : ((ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE)).getRunningServices(Integer.MAX_VALUE)) {
                String name = s.service.getClassName();
                if (name.equals(RecordingService.class.getName())) n.one = true;
                if (s.foreground && name.equals(DualCameraRecordingService.class.getName())) n.two = true;
                if (s.foreground && name.equals(ScreenRecordingService.class.getName())) n.screen = true;
            }
        } catch (RuntimeException e) {
            FLog.w(TAG, "the recorders could not be listed", e);
            n.one = SharedPreferencesManager.getInstance(app).isRecordingInProgress();
        }
        if (!n.one) rule.gone();
        return n;
    }
}

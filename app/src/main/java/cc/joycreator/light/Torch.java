package cc.joycreator.light;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.preference.PreferenceManager;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The phone's light: one of it, whoever asks (the Torch page, the home-screen button, the remote, its notification). It
 * shines, strobes or sends SOS, and goes off by itself when told to, with the page shown or not. While a take has the
 * camera the recorder holds the light, and is asked instead.
 */
@MainThread
public final class Torch {

    public static final int STEADY = 0, STROBE = 1, SOS = 2;

    public interface Ear { void torchChanged(); }

    /** The lamps themselves. */
    @VisibleForTesting
    public interface Lamps {
        boolean any();
        /** Away from the main thread. */
        void light(boolean on) throws Exception;
    }

    private static final String TAG = "Torch";
    /** The same place and name the flash pattern always had. */
    private static final String KEY_HOW = "torch_tool_pattern";
    /** Android tells of a change a moment after it was made: until then it speaks of how things were. */
    private static final long ECHO_MS = 1000L;

    /** On, off, on, off... in ms, over and over. SOS is Morse: a dash is three dots, a letter's gap three, a word's seven. */
    private static final long[] STROBE_STEPS = {100, 100};
    private static final long DOT = 200;
    private static final long[] SOS_STEPS = {
            DOT, DOT, DOT, DOT, DOT, 3 * DOT,
            3 * DOT, DOT, 3 * DOT, DOT, 3 * DOT, 3 * DOT,
            DOT, DOT, DOT, DOT, DOT, 7 * DOT};

    @SuppressLint("StaticFieldLeak")      // the application's context
    private static Torch one;

    private final Context c;
    private final Handler main = new Handler(Looper.getMainLooper()), wire;
    private final List<Ear> ears = new CopyOnWriteArrayList<>();
    private final Runnable timeUp = this::off, next = this::step;
    private final PowerManager.WakeLock awake;
    private Lamps lamps;

    private boolean on, lit;
    /** Lit by somebody else: Android's own switch, or the camera screen. */
    private final Set<String> elsewhere = new LinkedHashSet<>();
    private int how, at;
    private long changedAt, offAt, afterMs;

    @NonNull
    public static Torch of(@NonNull Context c) {
        if (one == null) one = new Torch(c.getApplicationContext());
        return one;
    }

    private Torch(Context c) {
        this.c = c;
        how = c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_HOW, STEADY);
        if (how != STROBE && how != SOS) how = STEADY;
        HandlerThread t = new HandlerThread("torch");
        t.start();
        wire = new Handler(t.getLooper());
        awake = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "joycreator:torch");
        awake.setReferenceCounted(false);
        CameraManager all = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        lamps = new PhoneLamps(all);
        if (all != null) all.registerTorchCallback(new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(@NonNull String id, boolean now) { heard(id, now); }
            @Override public void onTorchModeUnavailable(@NonNull String id) { heard(id, false); }
        }, main);
    }

    // ---- asking --------------------------------------------------------------------------------------

    public boolean any() { return lamps.any(); }

    /** The light is on: ours, somebody else's, or the recorder's. */
    public boolean isOn() {
        return on || !elsewhere.isEmpty() || (filming() && state().getBoolean(Constants.PREF_TORCH_STATE, false));
    }

    /** Lit by us, so ours to keep going. */
    boolean isOurs() { return on; }

    /** Shining this very moment (SOS is dark in between). */
    public boolean isLit() { return on && how == SOS ? lit : isOn(); }

    public int how() { return how; }

    /** How long until it goes off by itself, or would once it is on; 0 = it stays on. */
    public long leftMs() { return on ? (offAt == 0 ? 0 : Math.max(1, offAt - SystemClock.elapsedRealtime())) : afterMs; }

    public void listen(@NonNull Ear e) { ears.add(e); }

    public void forget(@NonNull Ear e) { ears.remove(e); }

    // ---- doing ---------------------------------------------------------------------------------------

    public void toggle() {
        if (filming()) { askRecorder(); return; }
        if (isOn()) off(); else on();
    }

    private void on() {
        if (!lamps.any()) { sorry(); return; }
        on = true;
        offAt = afterMs == 0 ? 0 : SystemClock.elapsedRealtime() + afterMs;
        main.removeCallbacks(timeUp);
        if (afterMs > 0) main.postDelayed(timeUp, afterMs);
        begin();
        told();
    }

    public void off() {
        boolean was = on;
        still();
        light(false);
        if (was || !elsewhere.isEmpty()) {
            elsewhere.clear();
            told();
        }
    }

    public void how(int to) {
        if (to == how) return;
        how = to;
        c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(KEY_HOW, to).apply();
        if (on) begin();
        told();
    }

    /** Off by itself after this long, counted from now or from when it goes on; 0 = no. Good for one time. */
    public void offAfter(long ms) {
        main.removeCallbacks(timeUp);
        afterMs = Math.max(0, ms);
        offAt = on && afterMs > 0 ? SystemClock.elapsedRealtime() + afterMs : 0;
        if (offAt > 0) main.postDelayed(timeUp, afterMs);
        keepAwake();
        told();
    }

    // ---- inside --------------------------------------------------------------------------------------

    private void still() {
        on = false;
        afterMs = offAt = 0;
        main.removeCallbacks(timeUp);
        main.removeCallbacks(next);
        keepAwake();
    }

    private void begin() {
        main.removeCallbacks(next);
        at = 0;
        keepAwake();
        if (how == STEADY) light(true); else step();
    }

    @VisibleForTesting
    @NonNull
    public static long[] steps(int how) { return how == SOS ? SOS_STEPS : STROBE_STEPS; }

    private void step() {
        if (!on || how == STEADY) return;
        long[] s = steps(how);
        light(at % 2 == 0);
        main.postDelayed(next, s[at]);
        at = (at + 1) % s.length;
        if (how == SOS) for (Ear e : ears) e.torchChanged();      // the page blinks along; at the strobe's speed it must not
    }

    /** With the screen off the phone sleeps, and then nothing would blink and nothing would put the light out. */
    @SuppressLint("WakelockTimeout")
    private void keepAwake() {
        boolean need = on && (how != STEADY || offAt > 0);
        if (need && !awake.isHeld()) awake.acquire();
        else if (!need && awake.isHeld()) awake.release();
    }

    private void light(boolean now) {
        lit = now;
        changedAt = SystemClock.elapsedRealtime();
        Lamps by = lamps;
        wire.post(() -> {
            try {
                by.light(now);
            } catch (Exception e) {
                FLog.w(TAG, "the light would not go " + (now ? "on" : "off") + ": " + e);
                if (now) main.post(() -> refused(e));
            }
        });
    }

    /** The camera is open somewhere: ours can still light it from there. */
    private void refused(Exception e) {
        if (!on) return;
        still();
        told();
        if (e instanceof CameraAccessException && ((CameraAccessException) e).getReason() == CameraAccessException.CAMERA_IN_USE
                && ServiceUtils.isServiceRunning(c, recorder())) askRecorder();
        else sorry();
    }

    private void sorry() {
        com.fadcam.ui.dialogkit.JoyToast.makeText(c, c.getString(lamps.any() ? com.fadcam.R.string.torch_shortcut_disabled
                : com.fadcam.R.string.torch_page_none), android.widget.Toast.LENGTH_LONG).show();
    }

    private void heard(String id, boolean now) {
        if (on) {
            if (!now && how == STEADY && SystemClock.elapsedRealtime() - changedAt > ECHO_MS) {      // put out by Android's switch, or a camera
                still();
                told();
            }
            return;
        }
        if (now && SystemClock.elapsedRealtime() - changedAt < ECHO_MS) return;                      // the last of our own
        if (now ? elsewhere.add(id) : elsewhere.remove(id)) for (Ear e : ears) e.torchChanged();
        if (!now && !filming() && state().getBoolean(Constants.PREF_TORCH_STATE, false) && elsewhere.isEmpty()) note(false);
    }

    private void told() {
        note(on);
        TorchService.keep(c, this);
        for (Ear e : ears) e.torchChanged();
    }

    /** The camera screens and the remote go by these. */
    private void note(boolean now) {
        state().edit().putBoolean(Constants.PREF_TORCH_STATE, now).apply();
        c.sendBroadcast(new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED).putExtra(Constants.INTENT_EXTRA_TORCH_STATE, now)
                .setPackage(c.getPackageName()));
    }

    private SharedPreferences state() { return PreferenceManager.getDefaultSharedPreferences(c); }

    private boolean filming() { return SharedPreferencesManager.getInstance(c).isRecordingInProgress(); }

    private Class<?> recorder() {
        CameraType now = SharedPreferencesManager.getInstance(c).getCameraSelection();
        return ServiceUtils.isServiceRunning(c, DualCameraRecordingService.class) || (now != null && now.isDual())
                ? DualCameraRecordingService.class : RecordingService.class;
    }

    private void askRecorder() {
        try {
            c.startService(new Intent(c, recorder()).setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH));
        } catch (RuntimeException e) {
            FLog.w(TAG, "the recorder could not be asked for the light: " + e);
        }
    }

    /** For tests, on a phone without a light. */
    @VisibleForTesting
    public void lamps(@NonNull Lamps in) { lamps = in; }

    /** The lamp the person chose, or both ({@code WhichLamp} on the Camera page). */
    private final class PhoneLamps implements Lamps {
        private final CameraManager all;
        private final List<String> back = new ArrayList<>(), rest = new ArrayList<>();

        PhoneLamps(CameraManager all) {
            this.all = all;
            if (all == null) return;
            try {
                for (String id : all.getCameraIdList()) {
                    CameraCharacteristics of = all.getCameraCharacteristics(id);
                    if (!Boolean.TRUE.equals(of.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                    Integer faces = of.get(CameraCharacteristics.LENS_FACING);
                    (faces != null && faces == CameraCharacteristics.LENS_FACING_BACK ? back : rest).add(id);
                }
            } catch (CameraAccessException | RuntimeException e) {
                FLog.w(TAG, "the lamps could not be listed: " + e);
            }
        }

        @Override public boolean any() { return !back.isEmpty() || !rest.isEmpty(); }

        private List<String> chosen() {
            List<String> ids = new ArrayList<>(back);
            ids.addAll(rest);
            if (ids.size() < 2 || state().getBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, false)) return ids;
            String want = state().getString(Constants.PREF_SELECTED_TORCH_SOURCE, null);
            if ("front".equals(want) && !rest.isEmpty()) want = rest.get(0);        // as it was once saved
            return ids.subList(Math.max(0, ids.indexOf(want)), Math.max(0, ids.indexOf(want)) + 1);
        }

        @Override public void light(boolean on) throws Exception {
            Exception last = null;
            int lit = 0;
            List<String> ids = chosen();
            if (!on) {                                  // whichever it was, and whatever was chosen since
                ids = new ArrayList<>(back);
                ids.addAll(rest);
            }
            for (String id : ids) {
                try {
                    all.setTorchMode(id, on);
                    lit++;
                } catch (CameraAccessException | IllegalArgumentException e) {
                    last = e;
                }
            }
            if (on && lit == 0 && last != null) throw last;
        }
    }
}

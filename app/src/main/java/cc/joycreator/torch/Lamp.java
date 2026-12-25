package cc.joycreator.torch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.services.TorchService;
import com.fadcam.streaming.RemoteStreamManager;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.ServiceUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import cc.joycreator.filming.Filming;

/**
 * The phone's lamp, one for the whole app: the torch page, the home-screen button, the remote and the notification all
 * ask here. While a film is being made the recorder has the lamp, and is asked instead. What becomes of it is told the
 * way the camera rooms already listen for it ({@link Constants#BROADCAST_ON_TORCH_STATE_CHANGED}).
 */
public final class Lamp implements TorchRun.Lamps, TorchRun.Later, TorchRun.Ear {

    private static final String TAG = "Lamp", BEAT = "torch_tool_pattern";
    /** An answer this late from the phone is the last word on whether the lamp burns. */
    private static final long SETTLED_MS = 300;

    private static Lamp one;
    /** An emulator has no lamp: its tests bring one. */
    @VisibleForTesting @Nullable public static volatile TorchRun.Lamps pretend;

    private final Context app;
    private final Filming filming;
    @Nullable private final CameraManager cameras;
    private final Handler hand, main = new Handler(Looper.getMainLooper());
    private final TorchRun run = new TorchRun(this, this, this);
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    /** The lamps that took it. */
    private final List<String> burning = new ArrayList<>();
    private final List<String> dark = new ArrayList<>();

    @NonNull
    public static synchronized Lamp of(@NonNull Context c) {
        if (one == null) one = new Lamp(c.getApplicationContext());
        return one;
    }

    private Lamp(Context app) {
        this.app = app;
        filming = Filming.of(app);
        cameras = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
        HandlerThread t = new HandlerThread("lamp");
        t.start();
        hand = new Handler(t.getLooper());
        TorchBeat saved = TorchBeat.saved(own().getInt(BEAT, 0));
        hand.post(() -> run.beat(saved));
        if (cameras != null) cameras.registerTorchCallback(new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(@NonNull String id, boolean lit) { heard(id, lit); }

            @Override public void onTorchModeUnavailable(@NonNull String id) { heard(id, false); }
        }, hand);
        ContextCompat.registerReceiver(app, new BroadcastReceiver() {        // the recorder's word on its own light
            @Override public void onReceive(Context c, Intent i) {
                if (!run.on()) tell();
            }
        }, new IntentFilter(Constants.BROADCAST_ON_TORCH_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private SharedPreferences own() { return app.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE); }

    // ---- what the rooms ask

    public boolean on() {
        return run.on() || PreferenceManager.getDefaultSharedPreferences(app).getBoolean(Constants.PREF_TORCH_STATE, false) && filming();
    }

    /** The torch itself, not the recorder's light. */
    public boolean burning() { return run.on(); }

    /** Light comes out of it at this moment. */
    public boolean lit() { return run.lit(); }

    @NonNull public TorchBeat beat() { return run.beat(); }

    /** Until it goes out by itself; 0 when it will not. */
    public long left() { return run.left(); }

    /** The time that was picked for it; 0 for none. */
    public long burn() { return run.burn(); }

    @MainThread public void toggle() { toggle(() -> { }); }

    /** Told at the end whether it was the recorder's to do. */
    @MainThread public void toggle(@NonNull Runnable then) {
        filming.sure(() -> {
            if (filming()) {
                app.startService(new Intent(app, filming.two() ? DualCameraRecordingService.class : RecordingService.class)
                        .setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH));
            } else hand.post(() -> run.turn(!run.on()));
            then.run();
        });
    }

    /** Our own light out (the recorder's is the recorder's). */
    public void out() { hand.post(() -> run.turn(false)); }

    public void beat(@NonNull TorchBeat b) {
        own().edit().putInt(BEAT, b.ordinal()).apply();
        hand.post(() -> {
            run.beat(b);
            main.post(this::tell);
        });
    }

    public void offAfter(long ms) {
        hand.post(() -> {
            run.offAfter(ms);
            main.post(this::tell);
        });
    }

    /** A camera is making a film, so the lamp is the recorder's. */
    public boolean filming() {
        return filming.hasLamp() || RemoteStreamManager.getInstance().isStreamingEnabled() && ServiceUtils.isServiceRunning(app, RecordingService.class);
    }

    /** Told on the main thread of every change. */
    public void listen(@NonNull Runnable r) { listeners.add(r); }

    public void leave(@NonNull Runnable r) { listeners.remove(r); }

    // ---- the lamp itself, on its own thread

    @Override public boolean light(boolean on) {
        TorchRun.Lamps stand = pretend;
        if (stand != null) return stand.light(on);
        if (cameras == null) return false;
        List<String> which = run.on() || !on ? new ArrayList<>(burning) : chosen();
        List<String> took = new ArrayList<>();
        for (String id : which) {
            try {
                cameras.setTorchMode(id, on);
                took.add(id);
            } catch (CameraAccessException | RuntimeException e) {
                FLog.w(TAG, "lamp " + id + " would not go " + (on ? "on" : "off") + ": " + e.getMessage());
            }
        }
        if (on) {
            burning.clear();
            burning.addAll(took);
        }
        return !took.isEmpty();
    }

    /** The one picked on the Shortcuts page, or both; else the first at the back, else the first there is. */
    private List<String> chosen() {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(app);
        String picked = p.getString(Constants.PREF_SELECTED_TORCH_SOURCE, null);
        List<String> all = new ArrayList<>();
        String back = null, front = null;
        try {
            for (String id : cameras.getCameraIdList()) {
                CameraCharacteristics of = cameras.getCameraCharacteristics(id);
                if (!Boolean.TRUE.equals(of.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                all.add(id);
                Integer faces = of.get(CameraCharacteristics.LENS_FACING);
                if (faces == null) continue;
                if (faces == CameraCharacteristics.LENS_FACING_BACK && back == null) back = id;
                if (faces == CameraCharacteristics.LENS_FACING_FRONT && front == null) front = id;
            }
        } catch (CameraAccessException | RuntimeException e) {
            FLog.w(TAG, "the lamps could not be read", e);
        }
        if (p.getBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, false) || all.isEmpty()) return all;
        if ("back".equals(picked)) picked = back;            // as it was saved long ago
        if ("front".equals(picked)) picked = front;
        if (!all.contains(picked)) picked = back != null ? back : all.get(0);
        List<String> it = new ArrayList<>();
        it.add(picked);
        return it;
    }

    /** The phone tells how one of its lamps is. */
    @VisibleForTesting public void heard(@NonNull String id, boolean lit) {
        hand.post(() -> {
            if (lit) dark.remove(id); else wentDark(id);
        });
    }

    /** The phone says so; when it still holds a moment later it was not one of our own flashes. */
    private void wentDark(String id) {
        if (!dark.contains(id)) dark.add(id);
        if (!run.on() || !burning.contains(id)) return;
        hand.postDelayed(() -> {
            if (!run.on() || run.beat() != TorchBeat.STEADY || !burning.contains(id) || !dark.contains(id)) return;
            FLog.i(TAG, "somebody else put the lamp out");
            run.turn(false);
        }, SETTLED_MS);
    }

    @Override public long now() { return SystemClock.uptimeMillis(); }

    @Override public void run(long inMs, @NonNull Runnable what) { hand.postDelayed(what, inMs); }

    @Override public void forget(@NonNull Runnable what) { hand.removeCallbacks(what); }

    // ---- telling

    @Override public void changed() {
        boolean on = run.on();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(Constants.PREF_TORCH_STATE, on).apply();
        own().edit().putBoolean(Constants.PREF_TORCH_STATE, on).apply();          // the old camera room reads it there
        main.post(() -> {
            app.sendBroadcast(new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED)
                    .putExtra(Constants.INTENT_EXTRA_TORCH_STATE, on).setPackage(app.getPackageName()));
            if (on) TorchService.hold(app);
            tell();
        });
    }

    @Override public void refused() {
        main.post(() -> {
            JoyToast.error(app, R.string.torch_refused, JoyToast.LENGTH_LONG).show();
            tell();
        });
    }

    private void tell() {
        for (Runnable r : listeners) r.run();
    }
}

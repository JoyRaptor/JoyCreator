package com.fadcam.ui.capture;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Range;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.RecordingControlIntents;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.ServiceUtils;

/**
 * The Capture screen's line to the camera recorder. It sends the same intents the classic home screen sends and
 * listens to the same broadcasts (RecordingService), so the engine underneath is untouched: start / pause / resume
 * / stop, the idle preview, the surface, torch, flip, photo, focus, zoom and exposure.
 */
final class CaptureCamera {

    private static final String TAG = "CaptureCamera";

    interface Listener {
        /** Something about the recorder changed (state, times, preview, torch); read the fields again. */
        void onCameraChanged();
    }

    RecordingState state = RecordingState.NONE;
    boolean previewOnly;
    boolean torchOn;
    long startedAt, pauseStartedAt, pausedTotal;
    /** When a start was asked for (elapsed clock), so a start that never answers can be checked on. */
    long startAskedAt;

    private final Listener listener;
    private boolean registered;

    CaptureCamera(@NonNull Listener listener) {
        this.listener = listener;
    }

    boolean live() {
        return state == RecordingState.IN_PROGRESS || state == RecordingState.PAUSED
                || state == RecordingState.STARTING || state == RecordingState.WAITING_FOR_CAMERA;
    }

    boolean paused() {
        return state == RecordingState.PAUSED;
    }

    static boolean serviceRunning(@NonNull Context c) {
        return ServiceUtils.isServiceRunning(c, RecordingService.class);
    }

    // ── state ────────────────────────────────────────────────────────────

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (a == null) return;
            switch (a) {
                case Constants.BROADCAST_ON_RECORDING_STARTED:
                case Constants.BROADCAST_ON_RECORDING_RESUMED:
                    state = RecordingState.IN_PROGRESS;
                    previewOnly = false;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_RECORDING_PAUSED:
                    state = RecordingState.PAUSED;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STOPPED:
                    state = RecordingState.NONE;
                    startedAt = pauseStartedAt = pausedTotal = 0L;
                    break;
                case Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK: {
                    Object s = intent.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE);
                    state = s instanceof RecordingState ? (RecordingState) s : RecordingState.NONE;
                    previewOnly = intent.getBooleanExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, false);
                    if (live()) times(intent);
                    else startedAt = pauseStartedAt = pausedTotal = 0L;
                    break;
                }
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED:
                    previewOnly = true;
                    break;
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED:
                    previewOnly = false;
                    break;
                case Constants.BROADCAST_ON_TORCH_STATE_CHANGED:
                    torchOn = intent.getBooleanExtra(Constants.INTENT_EXTRA_TORCH_STATE, false);
                    break;
                default:
                    return;
            }
            listener.onCameraChanged();
        }
    };

    private void times(@NonNull Intent i) {
        long s = i.getLongExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, 0L);
        if (s > 0L) startedAt = s;
        pauseStartedAt = i.getLongExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, 0L);
        pausedTotal = i.getLongExtra(Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION, 0L);
    }

    void register(@NonNull Context c) {
        if (registered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Constants.BROADCAST_ON_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_RESUMED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_PAUSED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_STOPPED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK);
        f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED);
        f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED);
        f.addAction(Constants.BROADCAST_ON_TORCH_STATE_CHANGED);
        // The recorder broadcasts without a package on some paths; the classic screen registers exported too.
        ContextCompat.registerReceiver(c, receiver, f, ContextCompat.RECEIVER_EXPORTED);
        registered = true;
    }

    void unregister(@NonNull Context c) {
        if (!registered) return;
        try {
            c.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        registered = false;
    }

    /** Ask the recorder where it is; only when it runs (asking would start it otherwise). */
    void query(@NonNull Context c) {
        if (!serviceRunning(c)) {
            state = RecordingState.NONE;
            previewOnly = false;
            startedAt = pauseStartedAt = pausedTotal = 0L;
            listener.onCameraChanged();
            return;
        }
        send(c, new Intent(c, RecordingService.class).setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST));
    }

    // ── takes and preview ──────────────────────────────────────────────────

    void startPreview(@NonNull Context c, @NonNull Surface s, int w, int h) {
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        i.putExtra("SURFACE", s);
        i.putExtra("SURFACE_WIDTH", w);
        i.putExtra("SURFACE_HEIGHT", h);
        send(c, i);
    }

    void stopPreview(@NonNull Context c) {
        if (!serviceRunning(c)) return;
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY));
    }

    void start(@NonNull Context c, @Nullable Surface s) {
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_START_RECORDING);
        i.putExtra(Constants.INTENT_EXTRA_INITIAL_TORCH_STATE, torchOn);
        i.putExtra("SURFACE", s != null && s.isValid() ? s : null);
        state = RecordingState.STARTING;
        startAskedAt = android.os.SystemClock.elapsedRealtime();
        send(c, i);
    }

    void stop(@NonNull Context c) {
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
    }

    void pause(@NonNull Context c) {
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_PAUSE_RECORDING));
    }

    void resume(@NonNull Context c, @Nullable Surface s) {
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_RESUME_RECORDING);
        if (s != null && s.isValid()) i.putExtra("SURFACE", s);
        send(c, i);
    }

    /** Hand the recorder a new picture surface (or none: {@code s} null), as the classic screen does. */
    void surface(@NonNull Context c, @Nullable Surface s, int w, int h, boolean fromFullscreen) {
        if (!serviceRunning(c)) return;
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);
        if (s != null && s.isValid()) {
            i.putExtra("SURFACE", s);
            if (w > 0 && h > 0) {
                i.putExtra("SURFACE_WIDTH", w);
                i.putExtra("SURFACE_HEIGHT", h);
            }
        } else {
            i.putExtra("SURFACE", (Surface) null);
        }
        if (fromFullscreen) i.putExtra("IS_FULLSCREEN_TRANSITION", true);
        try {
            c.startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "surface: " + e.getMessage());
        }
    }

    // ── controls ───────────────────────────────────────────────────────────

    /** Torch: through the recorder while it has the camera; straight to the flash otherwise. */
    void torch(@NonNull Context c) {
        if (live() || previewOnly) {
            send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH));
            return;
        }
        CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        String id = flashCamera(cm, SharedPreferencesManager.getInstance(c).getCameraSelection());
        if (cm == null || id == null) return;
        try {
            boolean on = !torchOn;
            cm.setTorchMode(id, on);
            torchOn = on;
            android.preference.PreferenceManager.getDefaultSharedPreferences(c).edit()
                    .putBoolean(Constants.PREF_TORCH_STATE, on).apply();
        } catch (Exception e) {
            FLog.w(TAG, "torch: " + e.getMessage());
        }
        listener.onCameraChanged();
    }

    /** Flip front/back: live through the recorder when it has the camera, else the saved choice. */
    void flip(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType now = p.getCameraSelection();
        if (now == null || now.isDual()) return;
        CameraType next = now == CameraType.BACK ? CameraType.FRONT : CameraType.BACK;
        Lenses.flip(c, next, live() || previewOnly);
        listener.onCameraChanged();
    }

    /** Photo: from the recorder's own frames while it has the camera; the photo screen otherwise. */
    boolean photoFromRecorder(@NonNull Context c) {
        if (!(live() || previewOnly)) return false;
        try {
            c.startService(new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_CAPTURE_PHOTO));
        } catch (Exception e) {
            FLog.w(TAG, "photo: " + e.getMessage());
        }
        return true;
    }

    void focus(@NonNull Context c, float nx, float ny) {
        if (!serviceRunning(c)) return;
        startQuiet(c, RecordingControlIntents.tapToFocus(c, nx, ny));
    }

    void zoom(@NonNull Context c, float ratio) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType cam = p.getCameraSelection();
        if (cam != null) p.setSpecificZoomRatio(cam, ratio);
        if (serviceRunning(c)) startQuiet(c, RecordingControlIntents.setZoomRatio(c, ratio));
    }

    void exposure(@NonNull Context c, int ev) {
        SharedPreferencesManager.getInstance(c).setSavedExposureCompensation(ev);
        if (serviceRunning(c)) startQuiet(c, RecordingControlIntents.setExposureCompensation(c, ev));
    }

    /** Focus stays where it is, or follows by itself. The recorder saves it too; saved here for when it is not running. */
    void holdFocus(@NonNull Context c, boolean hold) {
        int af = hold ? android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_OFF
                : android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        SharedPreferencesManager.getInstance(c).setSavedAfMode(af);
        if (serviceRunning(c)) startQuiet(c, RecordingControlIntents.setAfMode(c, af));
    }

    /** Brightness stays where it is, or follows by itself. */
    void holdLight(@NonNull Context c, boolean hold) {
        SharedPreferencesManager.getInstance(c).setSavedAeLock(hold);
        if (serviceRunning(c)) startQuiet(c, RecordingControlIntents.toggleAeLock(c, hold));
    }

    /** The front camera's picture as in a mirror, or as others see you. */
    void mirror(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).setFrontVideoMirrorEnabled(on);
        if (!serviceRunning(c)) return;
        startQuiet(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR)
                .putExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, on));
    }

    /** How much brighter one exposure step is, in stops; a third when the camera will not say. */
    static float exposureStep(@NonNull Context c) {
        CameraCharacteristics ch = characteristics(c);
        android.util.Rational r = ch == null ? null : ch.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        return r != null && r.floatValue() > 0f ? r.floatValue() : 1f / 3f;
    }

    /** {min ev, max ev} for the chosen camera; ±6 when the camera will not say. */
    static int[] exposureRange(@NonNull Context c) {
        CameraCharacteristics ch = characteristics(c);
        if (ch != null) {
            Range<Integer> r = ch.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            if (r != null && r.getUpper() > r.getLower()) return new int[]{r.getLower(), r.getUpper()};
        }
        return new int[]{-6, 6};
    }

    /** {min zoom, max zoom} for the chosen camera; 1..5 when the camera will not say (the classic default). */
    static float[] zoomRange(@NonNull Context c) {
        CameraCharacteristics ch = characteristics(c);
        if (ch != null && Build.VERSION.SDK_INT >= 30) {
            Range<Float> r = ch.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (r != null) return new float[]{r.getLower(), r.getUpper()};
        }
        if (ch != null) {
            Float max = ch.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            if (max != null && max > 1f) return new float[]{1f, max};
        }
        return new float[]{1f, 5f};
    }

    @Nullable
    private static CameraCharacteristics characteristics(@NonNull Context c) {
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return null;
            CameraType t = SharedPreferencesManager.getInstance(c).getCameraSelection();
            int want = t == CameraType.FRONT ? CameraCharacteristics.LENS_FACING_FRONT
                    : CameraCharacteristics.LENS_FACING_BACK;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == want) return ch;
            }
        } catch (Exception e) {
            FLog.w(TAG, "characteristics: " + e.getMessage());
        }
        return null;
    }

    @Nullable
    private static String flashCamera(@Nullable CameraManager cm, @Nullable CameraType t) {
        if (cm == null) return null;
        int want = t == CameraType.FRONT ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        String any = null;
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash == null || !flash) continue;
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == want) return id;
                if (any == null) any = id;
            }
        } catch (Exception e) {
            FLog.w(TAG, "flashCamera: " + e.getMessage());
        }
        return any;
    }

    private static void send(@NonNull Context c, @NonNull Intent i) {
        try {
            ServiceStartPolicy.startRecordingAction(c, i);
        } catch (Exception e) {
            FLog.w(TAG, "send " + i.getAction() + ": " + e.getMessage());
        }
    }

    private static void startQuiet(@NonNull Context c, @NonNull Intent i) {
        try {
            c.startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "control " + i.getAction() + ": " + e.getMessage());
        }
    }
}

package com.fadcam.ui.capture;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Range;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.RecordingControlIntents;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.ServiceUtils;

/**
 * The Capture screen's line to the camera recorder. It sends the same intents the classic home screen sends and
 * listens to the same broadcasts (RecordingService), so the engine underneath is untouched: start / pause / resume
 * / stop, the idle preview, the surface, torch, flip, photo, focus, zoom and exposure.
 * With two cameras chosen a take goes to their own recorder (DualCameraRecordingService) and so do these controls while
 * it runs; between takes the camera recorder shows the big camera's picture.
 */
final class CaptureCamera {

    private static final String TAG = "CaptureCamera";

    interface Listener {
        /** Something about the recorder changed (state, times, preview, torch); read the fields again. */
        void onCameraChanged();
    }

    RecordingState state = RecordingState.NONE;
    boolean previewOnly;
    /** One light, whoever turns it on: this screen, or Joybot from the chat over it. */
    static boolean torchOn;
    /** The light was put on while nobody had the camera; opening the camera puts it out, so it is put on again then. */
    private static boolean lightAgain;
    /** The Capture screen's own one, while it shows. */
    @Nullable private static CaptureCamera onScreen;
    long startedAt, pauseStartedAt, pausedTotal;
    /** When a start was asked for (elapsed clock), so a start that never answers can be checked on. */
    long startAskedAt;

    /** Since when the recorder has been closing the last take's film (elapsed clock), 0 when it is not: till then it gives no picture. */
    private long closingSince;

    /** The take that is running, or being started, films with both cameras. */
    boolean both;

    /** The recorder lets go of the idle picture's camera a moment after it says so. */
    private static final long LET_GO_MS = 350L, LET_GO_AT_MOST_MS = 2500L;

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean registered;
    @Nullable private Context waitingToStart;

    CaptureCamera(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** The one Capture listens with, else one that knows what the recorder is doing (Joybot, with Capture closed). */
    @NonNull
    static CaptureCamera now(@NonNull Context c) {
        CaptureCamera s = onScreen;
        if (s != null) return s;
        CaptureCamera k = new CaptureCamera(() -> { });
        k.both = bothRunning(c);
        if (Running.filming(c) && (k.both || serviceRunning(c))) {
            k.state = SharedPreferencesManager.getInstance(c).sharedPreferences.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0) > 0
                    ? RecordingState.PAUSED : RecordingState.IN_PROGRESS;
        }
        return k;
    }

    static boolean hasFlash(@NonNull Context c) {
        return flashCamera((CameraManager) c.getSystemService(Context.CAMERA_SERVICE), big(c)) != null;
    }

    boolean live() {
        return state == RecordingState.IN_PROGRESS || state == RecordingState.PAUSED
                || state == RecordingState.STARTING || state == RecordingState.WAITING_FOR_CAMERA;
    }

    /** As {@link CaptureScreen#catchUp}. One that is only being started has not written itself down yet: that one is asked ({@link #query}). */
    void catchUp(@NonNull Context c) {
        if ((state == RecordingState.IN_PROGRESS || state == RecordingState.PAUSED)
                && !Running.filming(c)) ended();
    }

    boolean paused() {
        return state == RecordingState.PAUSED;
    }

    static boolean serviceRunning(@NonNull Context c) {
        return ServiceUtils.isServiceRunning(c, RecordingService.class);
    }

    private static boolean bothRunning(@NonNull Context c) {
        return ServiceUtils.isServiceRunning(c, DualCameraRecordingService.class);
    }

    /** The recorder of the take on screen runs (or is about to be asked). */
    boolean recorderRunning(@NonNull Context c) {
        return both ? waitingToStart != null || bothRunning(c) : serviceRunning(c);
    }

    /** The camera with the big picture: with two at once, the main one of the two. */
    @NonNull
    static CameraType big(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType t = p.getCameraSelection();
        if (t == null) return CameraType.BACK;
        return !t.isDual() ? t : p.isDualFrontMain() ? CameraType.FRONT : CameraType.BACK;
    }

    // ── state ────────────────────────────────────────────────────────────

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (a == null) return;
            if (both && a.equals(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK)) return;     // the other recorder's
            switch (a) {
                case Constants.BROADCAST_ON_DUAL_RECORDING_STARTED:
                    both = true;
                    keepSettings(context, true);
                    // fall through
                case Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED:
                    state = RecordingState.IN_PROGRESS;
                    previewOnly = false;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED:
                    state = RecordingState.PAUSED;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_DUAL_CAMERA_ERROR:
                    onRefused(context, intent.getStringExtra("error_reason"));
                    ended();
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED:
                    ended();
                    break;
                case Constants.BROADCAST_ON_DUAL_CAMERAS_SWAPPED:
                    keepSettings(context, false);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STARTED:
                case Constants.BROADCAST_ON_RECORDING_RESUMED:
                    state = RecordingState.IN_PROGRESS;
                    previewOnly = false;
                    closingSince = 0L;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_RECORDING_PAUSED:
                    state = RecordingState.PAUSED;
                    times(intent);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STOPPED:
                    ended();
                    // A take that never filmed closes nothing, and a film still being closed before it goes on.
                    if (intent.getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, false)) {
                        closingSince = android.os.SystemClock.elapsedRealtime();
                    }
                    break;
                case Constants.ACTION_RECORDING_COMPLETE:
                    if (closingSince == 0L || intent.hasExtra(Constants.EXTRA_RECORDING_URI_STRING)) return;      // or a photo was kept
                    closingSince = 0L;
                    break;
                case Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK: {
                    Object s = intent.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE);
                    state = s instanceof RecordingState ? (RecordingState) s : RecordingState.NONE;
                    previewOnly = intent.getBooleanExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, false);
                    if (live()) {               // also one that began while nobody listened: the film before it is closed
                        closingSince = 0L;
                        times(intent);
                    } else startedAt = pauseStartedAt = pausedTotal = 0L;
                    break;
                }
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED:
                    previewOnly = true;
                    if (lightAgain) {
                        lightAgain = torchOn = false;
                        torch(context);
                    }
                    break;
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED:
                    previewOnly = false;
                    if (waitingToStart != null) {
                        main.removeCallbacks(startBoth);
                        main.postDelayed(startBoth, LET_GO_MS);
                    }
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

    /** Asked now for its picture, the recorder would show the last one of the film for good. One that is gone has nothing to close. */
    boolean closing(@NonNull Context c) {
        if (closingSince > 0L && !serviceRunning(c)) closingSince = 0L;
        return closingSince > 0L;
    }

    /** It has been at it for so long that before, the picture would have been asked for already. */
    boolean closingFor(@NonNull Context c, long ms) {
        return closing(c) && android.os.SystemClock.elapsedRealtime() - closingSince > ms;
    }

    private void ended() {
        if (live()) torchOn = false;             // the recorder puts the light out with the camera
        state = RecordingState.NONE;
        both = false;
        waitingToStart = null;
        startedAt = pauseStartedAt = pausedTotal = 0L;
    }

    /** A phone that runs one camera at a time has just said so (the recorder told the person): film with the big one. */
    private static void onRefused(@NonNull Context c, @Nullable String why) {
        if (!c.getString(R.string.dual_not_at_once).equals(why)) return;
        choose(c, big(c));
    }

    static void choose(@NonNull Context c, @NonNull CameraType t) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        p.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, t.toString()).apply();
        p.setDualCameraModeEnabled(t.isDual());
    }

    /** Give the big one of two cameras what the screen shows: at the start of a take (torch too), and after a swap. */
    private void keepSettings(@NonNull Context c, boolean start) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (start && torchOn) {
            control(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH));
        }
        float z = p.getSpecificZoomRatio(big(c));
        if (canZoomBoth() && (!start || Math.abs(z - 1f) > 0.01f)) control(c, RecordingControlIntents.setZoomRatio(c, z));
        int ev = p.getSavedExposureCompensation();
        if (!start || ev != 0) control(c, RecordingControlIntents.setExposureCompensation(c, ev));
        if (!start || p.isAeLockedSaved()) control(c, RecordingControlIntents.toggleAeLock(c, p.isAeLockedSaved()));
        if (!start || p.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF) {
            control(c, RecordingControlIntents.setAfMode(c, p.getSavedAfMode()));
        }
    }

    /** The recorder of two zooms from Android 11 on. */
    static boolean canZoomBoth() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
    }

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
        f.addAction(Constants.ACTION_RECORDING_COMPLETE);
        f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED);
        f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED);
        f.addAction(Constants.BROADCAST_ON_TORCH_STATE_CHANGED);
        f.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED);
        f.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED);
        f.addAction(Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED);
        f.addAction(Constants.BROADCAST_ON_DUAL_CAMERA_ERROR);
        f.addAction(Constants.BROADCAST_ON_DUAL_CAMERAS_SWAPPED);
        // Our own signals only. The recorder sends some without naming a package; from this same app they still arrive.
        ContextCompat.registerReceiver(c, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        registered = true;
        onScreen = this;
    }

    void unregister(@NonNull Context c) {
        if (!registered) return;
        try {
            c.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        registered = false;
        if (onScreen == this) onScreen = null;
    }

    /** Ask the recorder where it is; only when it runs (asking would start it otherwise). */
    void query(@NonNull Context c) {
        if (waitingToStart != null) return;
        if (bothRunning(c)) {                       // it keeps its times where the camera recorder keeps them
            SharedPreferences sp = c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
            long began = SharedPreferencesManager.getInstance(c).isRecordingInProgress()
                    ? sp.getLong(Constants.PREF_RECORDING_START_TIME, 0L) : 0L;
            both = true;
            previewOnly = false;
            if (began <= 0L) {
                state = RecordingState.STARTING;
                startAskedAt = android.os.SystemClock.elapsedRealtime();
            } else {
                startedAt = began;
                pauseStartedAt = sp.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0L);
                pausedTotal = sp.getLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0L);
                state = pauseStartedAt > 0L ? RecordingState.PAUSED : RecordingState.IN_PROGRESS;
            }
            listener.onCameraChanged();
            return;
        }
        if (!serviceRunning(c)) {
            previewOnly = false;
            ended();
            listener.onCameraChanged();
            return;
        }
        send(c, new Intent(c, RecordingService.class).setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST));
    }

    // ── takes and preview ──────────────────────────────────────────────────

    void startPreview(@NonNull Context c, @NonNull Surface s, int w, int h) {
        startPreview(c, s, w, h, false, false);
    }

    /**
     * @param senses the stamp's speed, compass, noise and weather are wanted before a take too
     * @param all    all the camera sees, the film in the middle of it
     */
    void startPreview(@NonNull Context c, @NonNull Surface s, int w, int h, boolean senses, boolean all) {
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
        i.putExtra("SURFACE", s);
        i.putExtra("SURFACE_WIDTH", w);
        i.putExtra("SURFACE_HEIGHT", h);
        i.putExtra(RecordingService.EXTRA_STAMP_SENSES, senses);
        i.putExtra(RecordingService.EXTRA_SHOW_ALL, all);
        send(c, i);
    }

    void stopPreview(@NonNull Context c) {
        if (!serviceRunning(c)) return;
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY));
    }

    void start(@NonNull Context c, @Nullable Surface s) {
        CameraType chosen = SharedPreferencesManager.getInstance(c).getCameraSelection();
        both = chosen != null && chosen.isDual();
        if (both) {
            state = RecordingState.STARTING;
            startAskedAt = android.os.SystemClock.elapsedRealtime();
            startedAt = 0L;
            waitingToStart = c.getApplicationContext();
            boolean busy = serviceRunning(c);       // the idle picture has one of the two cameras: ask for it back first
            if (busy) stopPreview(c);
            main.removeCallbacks(startBoth);
            main.postDelayed(startBoth, busy ? LET_GO_AT_MOST_MS : 0L);
            return;
        }
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_START_RECORDING);
        i.putExtra(Constants.INTENT_EXTRA_INITIAL_TORCH_STATE, torchOn);
        i.putExtra("SURFACE", s != null && s.isValid() ? s : null);
        state = RecordingState.STARTING;
        startAskedAt = android.os.SystemClock.elapsedRealtime();
        send(c, i);
    }

    private final Runnable startBoth = () -> {
        Context c = waitingToStart;
        waitingToStart = null;
        if (c != null) send(c, dual(c, Constants.INTENT_ACTION_START_DUAL_RECORDING));
    };

    @NonNull
    private static Intent dual(@NonNull Context c, @NonNull String action) {
        return new Intent(c, DualCameraRecordingService.class).setAction(action);
    }

    void stop(@NonNull Context c) {
        if (both) {
            if (waitingToStart != null) {           // not asked for yet: nothing to stop
                main.removeCallbacks(startBoth);
                ended();
                listener.onCameraChanged();
            } else {
                send(c, dual(c, Constants.INTENT_ACTION_STOP_DUAL_RECORDING));
            }
            return;
        }
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
    }

    /** Ends the running take, whichever recorder has it: asked of Android, for no page may have seen it begin. */
    static void stopRunning(@NonNull Context c) {
        if (bothRunning(c)) send(c, dual(c, Constants.INTENT_ACTION_STOP_DUAL_RECORDING));
        else if (serviceRunning(c)) send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
    }

    /** Lets the running take rest, or go on, whichever recorder has it and without its picture on a page. */
    static void restRunning(@NonNull Context c, boolean rest) {
        if (bothRunning(c)) send(c, dual(c, rest ? Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING : Constants.INTENT_ACTION_RESUME_DUAL_RECORDING));
        else if (serviceRunning(c)) send(c, new Intent(c, RecordingService.class).setAction(rest ? Constants.INTENT_ACTION_PAUSE_RECORDING : Constants.INTENT_ACTION_RESUME_RECORDING));
    }

    void pause(@NonNull Context c) {
        if (both) {
            send(c, dual(c, Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING));
            return;
        }
        send(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_PAUSE_RECORDING));
    }

    void resume(@NonNull Context c, @Nullable Surface s) {
        if (both) {
            send(c, dual(c, Constants.INTENT_ACTION_RESUME_DUAL_RECORDING));
            return;
        }
        Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_RESUME_RECORDING);
        if (s != null && s.isValid()) i.putExtra("SURFACE", s);
        send(c, i);
    }

    /** Hand the recorder a new picture surface (or none: {@code s} null), as the classic screen does. */
    void surface(@NonNull Context c, @Nullable Surface s, int w, int h, boolean fromFullscreen) {
        if (!recorderRunning(c)) return;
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
        control(c, i);
    }

    // ── controls ───────────────────────────────────────────────────────────

    /** Torch: through the recorder while it has the camera; straight to the flash otherwise. */
    void torch(@NonNull Context c) {
        if (live() || previewOnly) {
            control(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH));
            if (!registered) torchOn = !torchOn;     // nobody here hears the recorder's answer
            return;
        }
        CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        String id = flashCamera(cm, big(c));
        if (cm == null || id == null) return;
        try {
            boolean on = !torchOn;
            cm.setTorchMode(id, on);
            torchOn = lightAgain = on;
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

    /** Two at once: which one has the big picture. During a take the recorder swaps them (and tells); else it is saved. */
    void swap(@NonNull Context c) {
        if (both) {
            control(c, dual(c, Constants.INTENT_ACTION_SWAP_DUAL_CAMERAS));
            return;
        }
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        p.saveDualCameraConfig(new DualCameraConfig.Builder(p.getDualCameraConfig()).primaryCamera(p.isDualFrontMain()
                ? DualCameraConfig.PrimaryCamera.BACK : DualCameraConfig.PrimaryCamera.FRONT).build());
    }

    /** The small picture's place or look was changed: a running take follows. */
    void placed(@NonNull Context c) {
        if (both) control(c, dual(c, Constants.INTENT_ACTION_UPDATE_PIP_CONFIG));
    }

    /** Photo: from the recorder's own frames while it has the camera; the photo screen otherwise. */
    boolean photoFromRecorder(@NonNull Context c) {
        if (!(live() || previewOnly)) return false;
        control(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_CAPTURE_PHOTO));
        return true;
    }

    void focus(@NonNull Context c, float nx, float ny) {
        control(c, RecordingControlIntents.tapToFocus(c, nx, ny));
    }

    void zoom(@NonNull Context c, float ratio) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        p.setSpecificZoomRatio(big(c), ratio);
        control(c, RecordingControlIntents.setZoomRatio(c, ratio));
    }

    void exposure(@NonNull Context c, int ev) {
        SharedPreferencesManager.getInstance(c).setSavedExposureCompensation(ev);
        control(c, RecordingControlIntents.setExposureCompensation(c, ev));
    }

    /** Focus stays where it is, or follows by itself. The recorder saves it too; saved here for when it is not running. */
    void holdFocus(@NonNull Context c, boolean hold) {
        int af = hold ? android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_OFF
                : android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        SharedPreferencesManager.getInstance(c).setSavedAfMode(af);
        control(c, RecordingControlIntents.setAfMode(c, af));
    }

    /** Brightness stays where it is, or follows by itself. */
    void holdLight(@NonNull Context c, boolean hold) {
        SharedPreferencesManager.getInstance(c).setSavedAeLock(hold);
        control(c, RecordingControlIntents.toggleAeLock(c, hold));
    }

    /** The front camera's picture as in a mirror, or as others see you. */
    void mirror(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).setFrontVideoMirrorEnabled(on);
        control(c, new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR)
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
            CameraType t = big(c);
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

    /** To the recorder that has the camera; nothing when neither runs (asking would start it). */
    private void control(@NonNull Context c, @NonNull Intent i) {
        if (both ? waitingToStart != null || !bothRunning(c) : !serviceRunning(c)) return;
        if (both) i.setClass(c, DualCameraRecordingService.class);
        try {
            c.startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "control " + i.getAction() + ": " + e.getMessage());
        }
    }
}

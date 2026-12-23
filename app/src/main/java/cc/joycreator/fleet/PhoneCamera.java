package cc.joycreator.fleet;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.ServiceUtils;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * This phone's own camera as one angle (REM-fleet): its live picture in a view, and takes through the one recorder
 * the Capture screen uses, by the same intents. The recorder itself is untouched. Main thread, except {@link #look}.
 */
public final class PhoneCamera {

    private static final String TAG = "PhoneCamera";
    private static final long PREVIEW_RETRY_MS = 4000L;

    public interface Listener {
        /** The take's state, or the picture, changed. */
        void onCameraChanged();

        /** The recorder has finished writing the take. */
        void onTakeWritten();
    }

    private final Context app;
    private final TextureView view;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private RecordingState state = RecordingState.NONE;
    private boolean previewOn, wanted, registered, resting;
    private long previewAskedAt = -PREVIEW_RETRY_MS;
    @Nullable private Surface surface;
    private int w, h;
    private volatile byte[] lastLook;
    private volatile long lastLookAt;
    private boolean stopAsked;

    public PhoneCamera(@NonNull Context c, @NonNull TextureView view, @NonNull Listener listener) {
        app = c.getApplicationContext();
        this.view = view;
        this.listener = listener;
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int width, int height) {
                if (surface != null) surface.release();
                surface = new Surface(st);
                w = width;
                h = height;
                if (filming() || (previewOn && !resting)) handSurface(surface);
                sync();
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int width, int height) {
                w = width;
                h = height;
                if (filming() || (previewOn && !resting)) handSurface(surface);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
                if (filming() || previewOn) handSurface(null);
                if (surface != null) surface.release();
                surface = null;
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {
            }
        });
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Constants.BROADCAST_ON_RECORDING_STARTED:
                case Constants.BROADCAST_ON_RECORDING_RESUMED:
                    state = RecordingState.IN_PROGRESS;
                    previewOn = false;
                    break;
                case Constants.BROADCAST_ON_RECORDING_PAUSED:
                    state = RecordingState.PAUSED;
                    break;
                case Constants.BROADCAST_ON_RECORDING_STOPPED:
                    state = RecordingState.NONE;
                    main.postDelayed(PhoneCamera.this::sync, 1200L);
                    break;
                case Constants.ACTION_RECORDING_FAILED:      // it says "started" first, and never "stopped"
                    state = RecordingState.NONE;
                    previewOn = false;
                    main.postDelayed(PhoneCamera.this::sync, 1200L);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK: {
                    Object s = i.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE);
                    state = s instanceof RecordingState ? (RecordingState) s : RecordingState.NONE;
                    previewOn = i.getBooleanExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, false);
                    main.postDelayed(PhoneCamera.this::sync, 1200L);
                    break;
                }
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED:
                    previewOn = true;
                    if (resting) handSurface(null);
                    break;
                case Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED:
                    previewOn = false;
                    break;
                case Constants.ACTION_RECORDING_COMPLETE:
                    listener.onTakeWritten();
                    break;
                default:
                    return;
            }
            listener.onCameraChanged();
        }
    };

    /** The screen came to the front: listen, and show the picture. */
    public void open() {
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Constants.BROADCAST_ON_RECORDING_STARTED);
            f.addAction(Constants.BROADCAST_ON_RECORDING_RESUMED);
            f.addAction(Constants.BROADCAST_ON_RECORDING_PAUSED);
            f.addAction(Constants.BROADCAST_ON_RECORDING_STOPPED);
            f.addAction(Constants.ACTION_RECORDING_FAILED);
            f.addAction(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK);
            f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED);
            f.addAction(Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED);
            f.addAction(Constants.ACTION_RECORDING_COMPLETE);
            // Same app only: the recorder lives in it, and another app must not be able to fake a take's end.
            ContextCompat.registerReceiver(app, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
            registered = true;
        }
        wanted = true;
        resting = false;
        if (serviceRunning()) {
            send(new Intent(app, RecordingService.class).setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST));
        } else {
            state = RecordingState.NONE;
            previewOn = false;
        }
        sync();
    }

    /** The screen went away: the idle picture stops and the camera is let go. A running take is not stopped here. */
    public void close() {
        wanted = false;
        main.removeCallbacksAndMessages(null);
        stopAsked = false;
        if (previewOn || previewAskedAt > 0) {
            if (!filming() && serviceRunning()) {
                send(new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY));
            }
            previewOn = false;
        }
        previewAskedAt = -PREVIEW_RETRY_MS;
        if (registered) {
            try {
                app.unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
                // already gone
            }
            registered = false;
        }
    }

    public boolean filming() {
        return state == RecordingState.IN_PROGRESS || state == RecordingState.PAUSED
                || state == RecordingState.STARTING || state == RecordingState.WAITING_FOR_CAMERA;
    }

    /** Frames are being written, not just asked for. */
    public boolean rolling() {
        return state == RecordingState.IN_PROGRESS;
    }

    public boolean allowed() {
        return ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /** Front and back at once is its own recorder; as an angle a phone films with one camera. */
    public boolean dual() {
        CameraType t = SharedPreferencesManager.getInstance(app).getCameraSelection();
        return t != null && t.isDual();
    }

    public boolean start() {
        if (filming() || !allowed() || dual()) return false;
        Intent i = new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_START_RECORDING);
        i.putExtra("SURFACE", surface != null && surface.isValid() ? surface : null);
        if (!send(i)) return false;
        state = RecordingState.STARTING;
        // The recorder can say "started" and then fail without a word: do not go on believing it.
        main.postDelayed(() -> {
            if (!stopAsked) askTruth();
        }, 8000L);
        listener.onCameraChanged();
        return true;
    }

    public void stop() {
        if (!filming()) return;
        send(new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
        if (stopAsked) return;
        stopAsked = true;
        // A recorder with no take running answers a Stop with silence. Not asked sooner: a question that lands
        // while a take is being put away would end the recorder under it.
        main.postDelayed(() -> {
            stopAsked = false;
            askTruth();
        }, 5000L);
    }

    /** Is it still filming? Only when we think so; the answer comes as a state callback. */
    private void askTruth() {
        if (!filming()) return;
        if (serviceRunning()) {
            send(new Intent(app, RecordingService.class).setAction(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST));
        } else {
            state = RecordingState.NONE;
            listener.onCameraChanged();
            sync();
        }
    }

    /** The lens was switched and the idle picture stopped with it: start it on the new one. */
    public void restartPicture() {
        previewOn = false;
        previewAskedAt = -PREVIEW_RETRY_MS;
        main.postDelayed(this::sync, 400L);
    }

    /**
     * The idle picture stands still, or moves again; a take's picture always moves. For the time a question is up: its
     * glass blurs what is behind it, afresh for every new picture (two emulators: up to 9 s a frame, and Android called
     * the app frozen).
     */
    public void rest(boolean on) {
        if (resting == on) return;
        resting = on;
        if (previewOn && !filming()) handSurface(on ? null : surface);
        if (!on) sync();
    }

    public boolean previewOn() {
        return previewOn;
    }

    /** Keep the idle picture running while the screen is up and no take has the camera. */
    private void sync() {
        if (!wanted || resting || filming() || previewOn || !allowed() || dual()) return;
        long now = SystemClock.elapsedRealtime();
        if (surface != null && surface.isValid() && now - previewAskedAt >= PREVIEW_RETRY_MS) {
            Intent i = new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY);
            i.putExtra("SURFACE", surface);
            i.putExtra("SURFACE_WIDTH", w);
            i.putExtra("SURFACE_HEIGHT", h);
            send(i);
            previewAskedAt = now;
        }
        main.postDelayed(this::sync, PREVIEW_RETRY_MS + 50L);
    }

    private void handSurface(@Nullable Surface s) {
        if (!serviceRunning()) return;
        Intent i = new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_CHANGE_SURFACE);
        i.putExtra("SURFACE", s != null && s.isValid() ? s : null);
        if (s != null) {
            i.putExtra("SURFACE_WIDTH", w);
            i.putExtra("SURFACE_HEIGHT", h);
        }
        try {
            app.startService(i);
        } catch (Exception e) {
            FLog.w(TAG, "surface: " + e.getMessage());
        }
    }

    /** The picture now, small, for another phone's tile. Off the main thread. Several askers share one picture. */
    @Nullable
    public byte[] look() {
        if (SystemClock.elapsedRealtime() - lastLookAt < 250L) return lastLook;
        CountDownLatch done = new CountDownLatch(1);
        Bitmap[] got = new Bitmap[1];
        main.post(() -> {
            try {
                if (view.isAvailable() && view.getWidth() > 0 && (previewOn || filming())) {
                    int width = Math.min(360, view.getWidth());
                    got[0] = view.getBitmap(width, Math.max(1, Math.round(width * (float) view.getHeight() / view.getWidth())));
                }
            } catch (Exception | OutOfMemoryError e) {
                FLog.w(TAG, "look: " + e);
            }
            done.countDown();
        });
        try {
            if (!done.await(2, TimeUnit.SECONDS) || got[0] == null) return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(32 * 1024);
        got[0].compress(Bitmap.CompressFormat.JPEG, 72, out);
        got[0].recycle();
        lastLook = out.toByteArray();
        lastLookAt = SystemClock.elapsedRealtime();
        return lastLook;
    }

    private boolean serviceRunning() {
        return ServiceUtils.isServiceRunning(app, RecordingService.class);
    }

    private boolean send(@NonNull Intent i) {
        try {
            ServiceStartPolicy.startRecordingAction(app, i);
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "send " + i.getAction() + ": " + e.getMessage());
            return false;
        }
    }
}

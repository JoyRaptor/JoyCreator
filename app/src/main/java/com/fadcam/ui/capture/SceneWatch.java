package com.fadcam.ui.capture;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.motion.domain.detector.FrameDiffMotionDetector;
import com.fadcam.motion.domain.detector.MotionDebugInfoProvider;
import com.fadcam.motion.domain.detector.MotionDetector;
import com.fadcam.motion.domain.detector.OpenCvMog2MotionDetector;
import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.policy.MotionPolicy;
import com.fadcam.motion.domain.state.MotionSessionState;
import com.fadcam.motion.domain.state.MotionStateMachine;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Looks at the live picture of a settings page as the recorder looks at a take that waits for movement: the same
 * measure, the same mark, the same waiting and filming on, so the page says what a take would do. While a take runs the
 * recorder has the camera, and what it says about its own looks is shown instead.
 */
final class SceneWatch {

    interface Host {
        void onScene(@NonNull Scene scene);
    }

    /** One look. */
    static final class Scene {
        /** Where movement is, {@link #ACROSS} by {@link #DOWN}, 0 to 255 each; null when it is not known where. */
        @Nullable byte[] moved;
        float score, start, stop, area, strong, change, most;
        /** The whole picture moved: somebody walks with the phone, or the light changed. */
        boolean shakes;
        @NonNull MotionSessionState state = MotionSessionState.IDLE;
        /** Seconds it films on after everything stands still. */
        int left;
        @NonNull List<DetectionResult> things = Collections.emptyList();
        /** This phone can tell people and things apart; null while that is found out. */
        @Nullable Boolean knows;
        /** The recorder's own picture, while a take runs. */
        @Nullable Bitmap frame;
    }

    static final int ACROSS = 32, DOWN = 18;
    private static final String TAG = "SceneWatch";
    private static final int W = 320, H = 180, THINGS_LONG = 512, MOST_LOOKS = 15;
    /** Names are looked for this often at most: it is the heavy part. */
    private static final long THINGS_MS = 400L;

    @Nullable private static List<DetectionResult> thingsForTest;

    /** The cloud phone's picture has nobody in it, and it may not be able to look. */
    @VisibleForTesting static void seeForTest(@Nullable List<DetectionResult> things) {
        thingsForTest = things;
    }

    private final Context c;
    private final Supplier<TextureView> picture;
    private final Host host;
    private final SharedPreferencesManager prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MotionPolicy policy = new MotionPolicy();
    @Nullable private HandlerThread thread;
    @Nullable private Handler worker;
    private boolean shown, looking;
    @Nullable private Bitmap small;
    private long lastThings;

    // the looking thread's own
    @Nullable private MotionDetector motion;
    @Nullable private EfficientDetLite1Detector names;
    private MotionStateMachine machine;
    private final int[] pixels = new int[W * H];
    private final byte[] luma = new byte[W * H];
    @Nullable private byte[] before;
    private float smooth = Float.NaN;
    private long stillSince;
    private List<DetectionResult> things = Collections.emptyList();

    SceneWatch(@NonNull Context c, @NonNull Supplier<TextureView> picture, @NonNull Host host) {
        this.c = c.getApplicationContext();
        this.picture = picture;
        this.host = host;
        prefs = SharedPreferencesManager.getInstance(c);
    }

    void show(boolean on) {
        if (shown == on) return;
        shown = on;
        prefs.setMotionDebugUiActive(on);           // the recorder then sends its picture along
        if (on) {
            ContextCompat.registerReceiver(c, recorder, new IntentFilter(Constants.BROADCAST_MOTION_LAB_DEBUG), ContextCompat.RECEIVER_NOT_EXPORTED);
            thread = new HandlerThread(TAG);
            thread.start();
            worker = new Handler(thread.getLooper());
            worker.post(this::ready);
            main.post(tick);
            return;
        }
        main.removeCallbacks(tick);
        c.unregisterReceiver(recorder);
        worker.post(this::done);
        thread.quitSafely();
        worker = null;
        looking = false;
    }

    // ── looking ─────────────────────────────────────────────────────────────

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            main.postDelayed(this, 1000L / Math.max(1, Math.min(MOST_LOOKS, prefs.getMotionAnalysisFps())));
            TextureView t = picture.get();
            if (looking || worker == null) return;
            if (t == null || t.getWidth() == 0) {
                worker.post(SceneWatch.this::forget);
                return;
            }
            if (small == null) small = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            t.getBitmap(small);
            long now = SystemClock.elapsedRealtime();
            Bitmap large = null;
            if (now - lastThings >= THINGS_MS) {
                lastThings = now;
                float k = Math.min(1f, THINGS_LONG / (float) Math.max(t.getWidth(), t.getHeight()));
                large = t.getBitmap(Math.max(1, Math.round(t.getWidth() * k)), Math.max(1, Math.round(t.getHeight() * k)));
            }
            Bitmap l = large;
            looking = true;
            worker.post(() -> {
                Scene s = look(l, now);
                main.post(() -> {
                    looking = false;
                    if (shown) host.onScene(s);
                });
            });
        }
    };

    private void ready() {
        try {
            motion = new OpenCvMog2MotionDetector();
        } catch (Throwable t) {                     // as the recorder does
            FLog.w(TAG, "no OpenCV here; plain differences", t);
            motion = new FrameDiffMotionDetector();
        }
        machine = new MotionStateMachine(policy);
        names = new EfficientDetLite1Detector(c);
    }

    private void done() {
        if (names != null) names.close();
        names = null;
        motion = null;
        forget();
    }

    /** Another picture is coming: nothing in it has moved yet. */
    private void forget() {
        before = null;
        smooth = Float.NaN;
        things = Collections.emptyList();
        if (machine != null) machine.resetToIdle();
    }

    private Scene look(@Nullable Bitmap large, long now) {
        Scene s = new Scene();
        small.getPixels(pixels, 0, W, 0, 0, W, H);
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            luma[i] = (byte) ((77 * (p >> 16 & 255) + 150 * (p >> 8 & 255) + 29 * (p & 255)) >> 8);
        }
        s.moved = moved();
        float raw = motion.detectScore(ByteBuffer.wrap(luma), W, H, W, 1);
        if (motion instanceof OpenCvMog2MotionDetector) raw = Math.min(1f, raw * 1.35f);
        smooth = Float.isNaN(smooth) ? raw : smooth + (raw - smooth) * (raw >= smooth ? 0.72f : 0.34f);
        s.score = smooth;
        MotionDebugInfoProvider d = (MotionDebugInfoProvider) motion;
        s.area = d.getLastChangedAreaRatio();
        s.strong = d.getLastStrongAreaRatio();
        s.change = d.getLastMeanDelta();
        s.most = d.getLastMaxDelta();
        s.shakes = d.isLastGlobalMotionSuppressed();
        if (thingsForTest != null) things = thingsForTest;
        else if (large != null && names != null) things = names.detect(large);
        s.things = things;
        s.knows = thingsForTest != null || names != null && names.isAvailable();

        int easy = prefs.getMotionSensitivity();
        s.start = policy.startThresholdFromSensitivity(easy);
        s.stop = policy.stopThresholdFromSensitivity(easy);
        float person = names == null ? 0f : names.bestPersonConfidence(things);
        // The recorder starts for a person it is sure of, even one who hardly moves.
        if (machine.getState() == MotionSessionState.IDLE && person >= (s.shakes ? 0.78f : 0.60f) && (!s.shakes || s.area < 0.45f)) {
            s.score = Math.max(s.score, s.start + (s.shakes ? 0.08f : 0.03f));
        }
        int on = prefs.getMotionPostRollMs();
        machine.onSignal(new MotionSettings(true, MotionTriggerMode.ANY_MOTION, easy, prefs.getMotionAnalysisFps(),
                prefs.getMotionDebounceMs(), on, 0, false), new MotionSignal(now, s.score, person > 0f));
        s.state = machine.getState();
        if (s.state != MotionSessionState.POST_ROLL) stillSince = now;
        s.left = (int) Math.max(1L, (on - (now - stillSince) + 999L) / 1000L);
        return s;
    }

    @Nullable private byte[] moved() {
        byte[] now = luma.clone();
        byte[] was = before;
        before = now;
        if (was == null) return null;
        int cw = W / ACROSS, ch = H / DOWN;
        byte[] out = new byte[ACROSS * DOWN];
        for (int y = 0; y < DOWN; y++) {
            for (int x = 0; x < ACROSS; x++) {
                int sum = 0;
                for (int j = 0; j < ch; j++) {
                    for (int i = 0; i < cw; i++) {
                        int at = (y * ch + j) * W + x * cw + i;
                        sum += Math.abs((now[at] & 255) - (was[at] & 255));
                    }
                }
                int mean = sum / (cw * ch);
                out[y * ACROSS + x] = (byte) (mean < 5 ? 0 : Math.min(255, mean * 9));     // under 5 is the camera's own noise
            }
        }
        return out;
    }

    // ── a take has the camera ───────────────────────────────────────────────

    private final BroadcastReceiver recorder = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent i) {
            if (!shown || picture.get() != null) return;
            Scene s = new Scene();
            s.score = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_SCORE, 0f);
            s.start = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_START_THRESHOLD, 0f);
            s.stop = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_STOP_THRESHOLD, 0f);
            s.area = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CHANGED_AREA, 0f);
            s.strong = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_STRONG_AREA, 0f);
            s.change = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_MEAN_DELTA, 0f);
            s.most = i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_MAX_DELTA, 0f);
            s.shakes = i.getBooleanExtra(Constants.EXTRA_MOTION_DEBUG_GLOBAL_SUPPRESSED, false);
            try {
                s.state = MotionSessionState.valueOf(String.valueOf(i.getStringExtra(Constants.EXTRA_MOTION_DEBUG_STATE)));
            } catch (IllegalArgumentException unknown) {
                s.state = MotionSessionState.IDLE;
            }
            long now = SystemClock.elapsedRealtime();
            if (s.state != MotionSessionState.POST_ROLL) stillSince = now;
            s.left = (int) Math.max(1L, (prefs.getMotionPostRollMs() - (now - stillSince) + 999L) / 1000L);
            String thing = i.getStringExtra(Constants.EXTRA_MOTION_DEBUG_CLASS_NAME);
            if (thing != null && !thing.isEmpty()) {
                s.things = Collections.singletonList(new DetectionResult(0, thing, "", i.getFloatExtra(Constants.EXTRA_MOTION_DEBUG_CLASS_CONF, 0f), 0, 0, 0, 0));
            }
            s.knows = true;
            byte[] jpeg = i.getByteArrayExtra(Constants.EXTRA_MOTION_DEBUG_FRAME_JPEG);
            if (jpeg != null && jpeg.length > 0) s.frame = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            host.onScene(s);
        }
    };
}

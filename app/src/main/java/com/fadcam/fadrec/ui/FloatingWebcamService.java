package com.fadcam.fadrec.ui;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.avatar.AvatarLibrary;
import com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource;
import com.fadcam.ui.faditor.avatar.PuppetPoseResolver;
import com.fadcam.ui.faditor.avatar.PuppetPreviewView;
import com.fadcam.ui.faditor.avatar.TrackingDriverBus;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Floating webcam overlay for FadRec screen recording.
 * Shows a draggable, resizable front/back camera preview window that stays
 * on top of other apps so it gets captured by the screen recording.
 *
 * Window interactions:
 *  - Drag anywhere on the preview to move.
 *  - Drag the bottom-right handle to resize (aspect ratio locked).
 *  - Tap once to show controls (switch camera / minimize / close).
 *  - Minimize collapses to a small bubble; tap bubble to restore.
 */
public class FloatingWebcamService extends Service {
    private static final String TAG = "FloatingWebcamService";
    private static final String CHANNEL_ID = "webcam_overlay_channel";
    private static final int NOTIFICATION_ID = 7341;

    public static final String ACTION_TOGGLE_MINIMIZE = "com.fadcam.fadrec.WEBCAM_TOGGLE_MINIMIZE";
    private static final String PREFS = "floating_webcam_prefs";

    /** True while the service is alive; lets the floating menu show overlay state. */
    public static volatile boolean isRunning = false;
    /** Shrink, grow or move the bubble from outside it (Joybot, BOT-A29). */
    public static final String ACTION_PLACE = "com.fadcam.fadrec.WEBCAM_PLACE";
    /** shrink, grow, top_left, top_right, bottom_left or bottom_right. */
    public static final String EXTRA_PLACE = "place";

    /**
     * Live instance, for the dual-stream recording feature: ScreenRecordingService
     * hands us a MediaCodec input surface to add as a SECOND camera target so the
     * raw webcam feed is encoded to its own file. Null when the overlay isn't up.
     */
    private static volatile FloatingWebcamService instance;

    /** Encoder input surface added as a second capture target (dual-stream); null = off. */
    private Surface recordingSurface;

    /** Notifies a running dual-stream recording that the overlay is closing. */
    public interface OverlayLifecycleListener {
        void onOverlayClosed();
    }
    private static volatile OverlayLifecycleListener overlayListener;

    public static void setOverlayLifecycleListener(@Nullable OverlayLifecycleListener l) {
        overlayListener = l;
    }

    // Aspect ratio of the preview window (w:h). Portrait-ish card like phone selfie cams.
    private static final float ASPECT = 3f / 4f;
    private static final int MIN_WIDTH_DP = 90;
    private static final int MAX_WIDTH_DP = 360;

    private WindowManager windowManager;
    private View overlayView;
    private View webcamCard;
    private View webcamBubble;
    private View webcamControls;
    private View resizeHandle;
    private TextureView previewView;
    private WindowManager.LayoutParams layoutParams;

    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private final Handler mainHandler = new Handler(android.os.Looper.getMainLooper());
    private boolean useFrontCamera = true;
    private boolean isMinimized = false;
    private Size previewSize;
    private int sensorOrientation = 90;
    private String[] backCameraIds = new String[0];
    private int backCameraIndex = 0;
    // Manual orientation overrides (captured by the screen recording, so they correct a
    // sideways/flipped webcam by hand — and serve as a fallback to the auto-rotation logic).
    private int userRotation = 0;        // 0 / 90 / 180 / 270
    private boolean userMirrorH = false;
    private boolean userMirrorV = false;
    private static final long HANDLE_HIDE_DELAY_MS = 1500;
    private static final long CONTROLS_HIDE_DELAY_MS = 5000;

    // ── A4 avatar mode (PLAN_AVATAR_STUDIO): the puppet REPLACES the camera
    // image in this bubble; the camera feeds ONLY the face tracker (privacy —
    // webcam pixels are never rendered). Since this whole window is captured
    // by the screen recording, the puppet lands in the recording for free —
    // the encoder pipeline stays untouched.
    @Nullable private PuppetPreviewView puppetView;
    @Nullable private TrackingDriverBus trackingBus;
    @Nullable private AvatarLibrary.Entry avatarEntry;
    private final Map<String, SpriteSheetRenderer> avatarRenderers = new HashMap<>();
    /** Resolver hysteresis state — service-held so discrete swaps debounce across frames. */
    private final PuppetPoseResolver.DiscreteState avatarDiscrete =
            new PuppetPoseResolver.DiscreteState();
    /** vsync-paced pull loop: bus snapshot → resolver → puppet (plan decoupling rule). */
    private final Runnable avatarTick = new Runnable() {
        @Override public void run() {
            PuppetPreviewView pv = puppetView;
            TrackingDriverBus bus = trackingBus;
            if (pv == null || bus == null || avatarEntry == null) return;
            Map<String, Float> p = bus.latest();
            if (p != null) {
                pv.setResolved(PuppetPoseResolver.resolve(avatarEntry.rig, p, avatarDiscrete));
                pv.setTrackedPinTargets(TrackingDriverBus.extractPinTargets(p));
            }
            pv.postOnAnimation(this);
        }
    };
    // Very slow, subtle fade-out (4× the 160ms baseline) so the handle doesn't draw the eye as it leaves.
    private final Runnable hideHandleRunnable = () -> fadeView(resizeHandle, false, 640);
    private final Runnable hideControlsRunnable = () -> fadeView(webcamControls, false, 700);

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        instance = this;
        startInForeground();

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        enumerateBackCameras();
        cameraThread = new HandlerThread("WebcamCamera");
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());

        createOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_TOGGLE_MINIMIZE.equals(intent.getAction())) {
            setMinimized(!isMinimized);
        } else if (intent != null && ACTION_PLACE.equals(intent.getAction())) {
            place(intent.getStringExtra(EXTRA_PLACE));
        }
        return START_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, getString(R.string.webcam_overlay_notification_title),
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(channel);
        }
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.webcam_overlay_notification_title))
                .setSmallIcon(R.drawable.ic_video_placeholder)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    // -------------------- Overlay window --------------------

    private void createOverlay() {
        overlayView = LayoutInflater.from(this).inflate(R.layout.floating_webcam, null);
        webcamCard = overlayView.findViewById(R.id.webcamCard);
        webcamBubble = overlayView.findViewById(R.id.webcamBubble);
        webcamControls = overlayView.findViewById(R.id.webcamControls);
        resizeHandle = overlayView.findViewById(R.id.webcamResizeHandle);
        previewView = overlayView.findViewById(R.id.webcamPreview);

        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int width = prefs.getInt("width", dp(160));
        int height = prefs.getInt("height", (int) (width / ASPECT));
        useFrontCamera = prefs.getBoolean("front", true);
        userRotation = prefs.getInt("userRotation", 0);
        userMirrorH = prefs.getBoolean("mirrorH", false);
        userMirrorV = prefs.getBoolean("mirrorV", false);

        layoutParams = new WindowManager.LayoutParams(
                width, height,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = prefs.getInt("x", dp(16));
        layoutParams.y = prefs.getInt("y", dp(80));

        windowManager.addView(overlayView, layoutParams);

        setupTouchHandling();
        setupControls();
        applyRoundness();

        // Resize handle stays out of the way (invisible-UI ethos): hidden until the window is moved,
        // with a brief reveal on launch so it's discoverable.
        resizeHandle.setVisibility(View.GONE);
        resizeHandle.post(() -> { flashResizeHandle(); scheduleHideResizeHandle(); });

        previewView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int w, int h) {
                // A4 camera single-owner: in avatar mode the tracker owns the
                // (front) camera — the Camera2 preview must never also open.
                if (avatarEntry == null) openCamera();
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, int w, int h) {
                configureTransform();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) { }
        });

        // A4: a persisted avatar selection takes effect from the first frame —
        // the Camera2 preview never opens at all in avatar mode.
        applyAvatarSelection();
    }

    private void setupTouchHandling() {
        // Drag to move (whole window); tap toggles control bar or restores from bubble.
        overlayView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float touchX, touchY;
            private long downTime;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downTime = System.currentTimeMillis();
                        initialX = layoutParams.x;
                        initialY = layoutParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        layoutParams.x = initialX + (int) (event.getRawX() - touchX);
                        layoutParams.y = initialY + (int) (event.getRawY() - touchY);
                        windowManager.updateViewLayout(overlayView, layoutParams);
                        flashResizeHandle(); // reveal the resize affordance while repositioning
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(event.getRawX() - touchX);
                        float dy = Math.abs(event.getRawY() - touchY);
                        if (System.currentTimeMillis() - downTime < 250 && dx < 10 && dy < 10) {
                            if (isMinimized) {
                                setMinimized(false);
                            } else {
                                toggleControlBar();
                            }
                        } else {
                            savePosition();
                            scheduleHideResizeHandle(); // settle, then fade the handle away
                        }
                        return true;
                }
                return false;
            }
        });

        // Drag handle to resize. Near-diagonal drags keep the current aspect
        // ratio; clearly horizontal/vertical drags resize freely so the window
        // can be made wide-and-flat or tall (up to full screen size).
        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int initialWidth, initialHeight;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialWidth = layoutParams.width;
                        initialHeight = layoutParams.height;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        float growW = dx / initialWidth;
                        float growH = dy / initialHeight;
                        int newWidth, newHeight;
                        if (Math.abs(growW - growH) < 0.15f) {
                            // Near-diagonal: snap to current aspect ratio
                            float grow = (growW + growH) / 2f;
                            newWidth = (int) (initialWidth * (1 + grow));
                            newHeight = (int) (initialHeight * (1 + grow));
                        } else {
                            newWidth = initialWidth + (int) dx;
                            newHeight = initialHeight + (int) dy;
                        }
                        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                        layoutParams.width = Math.max(dp(MIN_WIDTH_DP),
                                Math.min(dm.widthPixels, newWidth));
                        layoutParams.height = Math.max(dp(MIN_WIDTH_DP),
                                Math.min(dm.heightPixels, newHeight));
                        windowManager.updateViewLayout(overlayView, layoutParams);
                        applyRoundness();
                        flashResizeHandle();
                        return true;
                    case MotionEvent.ACTION_UP:
                        savePosition();
                        scheduleHideResizeHandle();
                        return true;
                }
                return false;
            }
        });
    }

    /** Applies corner roundness: 0% = square, 100% = circle/oval (radius = half the short side). */
    private void applyRoundness() {
        if (webcamCard instanceof androidx.cardview.widget.CardView) {
            int pct = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("roundness", 20);
            int shortSide = Math.min(layoutParams.width, layoutParams.height);
            ((androidx.cardview.widget.CardView) webcamCard)
                    .setRadius(pct / 100f * shortSide / 2f);
        }
    }

    private void setupControls() {
        android.widget.SeekBar roundness = overlayView.findViewById(R.id.webcamRoundnessSeek);
        roundness.setProgress(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("roundness", 20));
        roundness.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putInt("roundness", progress).apply();
                    applyRoundness();
                    scheduleHideControls();
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) { }
        });

        overlayView.findViewById(R.id.btnWebcamClose).setOnClickListener(v -> stopSelf());
        overlayView.findViewById(R.id.btnWebcamMinimize).setOnClickListener(v -> setMinimized(true));
        overlayView.findViewById(R.id.btnWebcamSwitch).setOnClickListener(v -> {
            useFrontCamera = !useFrontCamera;
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean("front", useFrontCamera).apply();
            closeCamera();
            openCamera();
            updateLensButton();
            scheduleHideControls();
        });
        overlayView.findViewById(R.id.btnWebcamLens).setOnClickListener(v -> {
            if (backCameraIds.length > 1) {
                backCameraIndex = (backCameraIndex + 1) % backCameraIds.length;
                closeCamera();
                openCamera();
                updateLensButton();
            }
            scheduleHideControls();
        });
        addLensRow();
        overlayView.findViewById(R.id.btnWebcamAvatar).setOnClickListener(v -> {
            cycleAvatar();
            scheduleHideControls();
        });
        // A4 "clear stage": only the puppet floats over the screen — no card, no
        // frame — for manual hand-puppeteering straight into the recording.
        overlayView.findViewById(R.id.btnWebcamAvatarBg).setOnClickListener(v -> {
            SharedPreferences p = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            p.edit().putBoolean("avatarBgClear", !p.getBoolean("avatarBgClear", false)).apply();
            applyAvatarStage();
            updateAvatarButton();
            scheduleHideControls();
        });
        updateAvatarButton();
        overlayView.findViewById(R.id.btnWebcamRotate).setOnClickListener(v -> {
            userRotation = (userRotation + 90) % 360;
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putInt("userRotation", userRotation).apply();
            configureTransform();
            scheduleHideControls();
        });
        overlayView.findViewById(R.id.btnWebcamMirrorH).setOnClickListener(v -> {
            userMirrorH = !userMirrorH;
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean("mirrorH", userMirrorH).apply();
            updateOrientationButtons();
            configureTransform();
            scheduleHideControls();
        });
        overlayView.findViewById(R.id.btnWebcamMirrorV).setOnClickListener(v -> {
            userMirrorV = !userMirrorV;
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean("mirrorV", userMirrorV).apply();
            updateOrientationButtons();
            configureTransform();
            scheduleHideControls();
        });
        updateLensButton();
        updateOrientationButtons();
        // Note: no click listener on webcamBubble — the root touch handler
        // owns drag + tap-to-restore so the bubble stays draggable.
    }

    /** The shared lens icons (owner 12-10, REM-overlay): front plus each back lens the camera can open here. */
    private void addLensRow() {
        final java.util.List<com.fadcam.ui.capture.LensRule.Lens> lenses;
        try {
            // This bubble opens camera ids itself: physical sub-cameras stay dimmed here (FR1-lens2 is the recorder's).
            lenses = com.fadcam.ui.capture.LensRule.directOnly(com.fadcam.ui.capture.LensList.read(this));
        } catch (Exception e) {
            return;
        }
        if (!com.fadcam.ui.capture.LensRule.worthShowing(lenses)) return;
        com.fadcam.ui.capture.LensRow lr = new com.fadcam.ui.capture.LensRow(this);
        lr.setLenses(lenses);
        View anchor = overlayView.findViewById(R.id.btnWebcamLens);
        android.view.ViewGroup row = (android.view.ViewGroup) anchor.getParent();
        row.addView(lr, row.indexOfChild(anchor));
        anchor.setVisibility(View.GONE);
        anchor.setTag("lens-row-replaces");
        lr.setActive(currentLensId());
        lr.setOnPick(id -> {
            com.fadcam.ui.capture.LensRule.Lens l = lenses.get(com.fadcam.ui.capture.LensRule.indexOf(lenses, id));
            useFrontCamera = l.facing == com.fadcam.ui.capture.LensRule.FACING_FRONT;
            if (!useFrontCamera) {
                for (int i = 0; i < backCameraIds.length; i++) if (backCameraIds[i].equals(id)) backCameraIndex = i;
            }
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("front", useFrontCamera).apply();
            closeCamera();
            openCamera();
            lr.setActive(id);
            scheduleHideControls();
        });
    }

    private String currentLensId() {
        try {
            CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (!useFrontCamera && backCameraIds.length > 0) return backCameraIds[backCameraIndex % backCameraIds.length];
            return findCamera(manager, useFrontCamera ? CameraCharacteristics.LENS_FACING_FRONT
                    : CameraCharacteristics.LENS_FACING_BACK);
        } catch (Exception e) {
            return null;
        }
    }

    /** Shows the lens-cycle button (with the active lens number) when the
     *  device has multiple back cameras and the back camera is active. */
    private void updateLensButton() {
        android.widget.TextView lens = overlayView.findViewById(R.id.btnWebcamLens);
        if ("lens-row-replaces".equals(lens.getTag())) {
            lens.setVisibility(View.GONE);
        } else if (!useFrontCamera && backCameraIds.length > 1) {
            lens.setVisibility(View.VISIBLE);
            lens.setText(String.valueOf(backCameraIndex + 1));
        } else {
            lens.setVisibility(View.GONE);
        }
    }

    /**
     * A4 avatar selector (JoyRaptor spec 2026-07-11: sits between the webcam cluster
     * and Rotate): tap cycles webcam → each library avatar → webcam. Selection
     * persists in prefs and switches the bubble LIVE: the puppet replaces the
     * camera image while the camera feeds only the face tracker. Cycle-not-dialog
     * because this UI is a service overlay (no activity to host a Material dialog).
     */
    private void cycleAvatar() {
        java.util.List<AvatarLibrary.Entry> entries = AvatarLibrary.list(this);
        if (entries.isEmpty()) {
            JoyToast.selectFirst(this,
                    getString(com.fadcam.R.string.webcam_no_avatars),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.content.SharedPreferences prefs =
                getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String cur = prefs.getString("avatarEntryDir", null);
        int idx = -1; // -1 = webcam (no avatar)
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).dir.getName().equals(cur)) { idx = i; break; }
        }
        int next = idx + 1;
        if (next >= entries.size()) {
            prefs.edit().remove("avatarEntryDir").apply();
            JoyToast.makeText(this, com.fadcam.R.string.webcam_avatar_off,
                    android.widget.Toast.LENGTH_SHORT).show();
        } else {
            AvatarLibrary.Entry e = entries.get(next);
            prefs.edit().putString("avatarEntryDir", e.dir.getName()).apply();
            JoyToast.makeText(this, getString(com.fadcam.R.string.webcam_avatar_name, e.rig.getName()),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
        applyAvatarSelection();
        updateAvatarButton();
    }

    /** Green tint while an avatar is selected — same state cue as the mirrors.
     *  Also reveals the clear-stage toggle only when it means something. */
    private void updateAvatarButton() {
        android.widget.TextView b = overlayView.findViewById(R.id.btnWebcamAvatar);
        if (b == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean on = prefs.getString("avatarEntryDir", null) != null;
        b.setTextColor(on ? 0xFF4CAF50 : 0xFFFFFFFF);
        android.widget.TextView bg = overlayView.findViewById(R.id.btnWebcamAvatarBg);
        if (bg != null) {
            bg.setVisibility(on ? View.VISIBLE : View.GONE);
            bg.setTextColor(on && prefs.getBoolean("avatarBgClear", false)
                    ? 0xFF4CAF50 : 0xFFFFFFFF);
        }
    }

    // ── A4 avatar mode machinery ─────────────────────────────────────────

    /** Re-read the persisted selection and swing the bubble into the right
     *  mode. Safe to call any time (service start, cycle taps, restores). */
    private void applyAvatarSelection() {
        String dirName = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("avatarEntryDir", null);
        if (dirName == null) {
            exitAvatarMode();
            return;
        }
        AvatarLibrary.Entry entry =
                AvatarLibrary.load(new File(AvatarLibrary.libraryDir(this), dirName));
        if (entry == null) {
            // Stale selection (entry deleted since) — honest fallback to webcam.
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().remove("avatarEntryDir").apply();
            JoyToast.warn(this, com.fadcam.R.string.webcam_avatar_missing,
                    android.widget.Toast.LENGTH_SHORT).show();
            exitAvatarMode();
            return;
        }
        enterAvatarMode(entry);
    }

    /** Puppet replaces the camera image; camera feeds ONLY the tracker. */
    private void enterAvatarMode(@NonNull AvatarLibrary.Entry entry) {
        // Camera single-owner: the Camera2 preview closes BEFORE the tracker's
        // CameraX front feed mounts. The webcam pixels never render again in
        // this mode (previewView GONE) — the privacy feature, not a detail.
        closeCamera();
        previewView.setVisibility(View.GONE);
        releaseAvatarResources(); // avatar→avatar switch: unbind the old entry
        avatarEntry = entry;
        if (puppetView == null) {
            puppetView = new PuppetPreviewView(this);
            puppetView.setCleanRender(true); // no studio crosshair in a recording
            puppetView.setBackgroundColor(0x00000000);
            ((android.view.ViewGroup) webcamCard).addView(puppetView, 1,
                    new android.widget.FrameLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        }
        puppetView.setVisibility(View.VISIBLE);
        puppetView.bind(entry.rig, this::avatarRendererFor);
        puppetView.setSheetLookup(id -> sheetById(entry, id));
        // Show the puppet immediately at neutral — tracking takes a beat to warm
        // up (and if the camera/model is unavailable, neutral is the honest pose).
        puppetView.setResolved(PuppetPoseResolver.resolve(
                entry.rig, new HashMap<>(), avatarDiscrete));
        applyAvatarStage();
        if (!isMinimized) startAvatarTracking();
    }

    /** Back to plain webcam (or to nothing, when minimized). */
    private void exitAvatarMode() {
        boolean wasOn = avatarEntry != null;
        releaseAvatarResources();
        if (puppetView != null) puppetView.setVisibility(View.GONE);
        applyAvatarStage(); // card back to opaque black
        if (wasOn && !isMinimized) {
            previewView.setVisibility(View.VISIBLE);
            if (previewView.isAvailable()) {
                openCamera();
            } // else onSurfaceTextureAvailable opens it when the surface returns
        }
    }

    /** Mount the face tracker (it owns the front camera entirely). */
    private void startAvatarTracking() {
        if (trackingBus != null) return;
        trackingBus = new TrackingDriverBus();
        trackingBus.start(new MediaPipeTrackingSource(this, () -> {
            TrackingDriverBus b = trackingBus;
            if (b != null) b.requestReset();
        }), 20260711L);
        if (puppetView != null) puppetView.postOnAnimation(avatarTick);
    }

    private void stopAvatarTracking() {
        if (trackingBus != null) {
            trackingBus.stop();
            trackingBus = null;
        }
        if (puppetView != null) puppetView.removeCallbacks(avatarTick);
    }

    /** Tracking off + entry unbound + sheet bitmaps recycled. Keeps the view. */
    private void releaseAvatarResources() {
        stopAvatarTracking();
        avatarEntry = null;
        for (SpriteSheetRenderer r : avatarRenderers.values()) {
            if (r != null) r.recycle();
        }
        avatarRenderers.clear();
    }

    /** Clear stage: transparent card = only the puppet's pixels float over the
     *  screen. Everything else keeps its auto-hide behavior, so recordings show
     *  just the character. */
    private void applyAvatarStage() {
        boolean clear = avatarEntry != null && getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("avatarBgClear", false);
        if (webcamCard instanceof androidx.cardview.widget.CardView) {
            ((androidx.cardview.widget.CardView) webcamCard)
                    .setCardBackgroundColor(clear ? 0x00000000 : 0xFF000000);
        }
    }

    @Nullable
    private SpriteSheet sheetById(@NonNull AvatarLibrary.Entry entry, @NonNull String sheetId) {
        for (SpriteSheet s : entry.sheets) {
            if (s.getId().equals(sheetId)) return s;
        }
        return null;
    }

    /** Lazy per-sheet renderer cache over the bundle's file:// sheets. */
    @Nullable
    private SpriteSheetRenderer avatarRendererFor(@NonNull String sheetId) {
        if (avatarRenderers.containsKey(sheetId)) return avatarRenderers.get(sheetId);
        AvatarLibrary.Entry e = avatarEntry;
        SpriteSheet sheet = e != null ? sheetById(e, sheetId) : null;
        SpriteSheetRenderer r = sheet != null ? SpriteSheetRenderer.load(this, sheet) : null;
        avatarRenderers.put(sheetId, r); // null cached too — MISSING affordance, no retry storm
        return r;
    }

    /** Tints the mirror toggles green when active so their state is obvious. */
    private void updateOrientationButtons() {
        android.widget.TextView mh = overlayView.findViewById(R.id.btnWebcamMirrorH);
        android.widget.TextView mv = overlayView.findViewById(R.id.btnWebcamMirrorV);
        if (mh != null) mh.setTextColor(userMirrorH ? 0xFF4CAF50 : 0xFFFFFFFF);
        if (mv != null) mv.setTextColor(userMirrorV ? 0xFF4CAF50 : 0xFFFFFFFF);
    }

    private void enumerateBackCameras() {
        try {
            CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
            java.util.List<String> backs = new java.util.ArrayList<>();
            for (String id : manager.getCameraIdList()) {
                Integer facing = manager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    backs.add(id);
                }
            }
            backCameraIds = backs.toArray(new String[0]);
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Failed to enumerate cameras", e);
        }
    }

    /**
     * Center-crops the camera frame into the window instead of stretching it,
     * so faces keep their real proportions regardless of window shape.
     */
    private void configureTransform() {
        if (previewSize == null || previewView == null) return;
        int vw = previewView.getWidth();
        int vh = previewView.getHeight();
        if (vw == 0 || vh == 0) return;
        boolean swap = sensorOrientation == 90 || sensorOrientation == 270;
        float frameW = swap ? previewSize.getHeight() : previewSize.getWidth();
        float frameH = swap ? previewSize.getWidth() : previewSize.getHeight();
        float scale = Math.max(vw / frameW, vh / frameH);
        android.graphics.Matrix matrix = new android.graphics.Matrix();
        matrix.setScale(frameW * scale / vw, frameH * scale / vh, vw / 2f, vh / 2f);
        // Phone held sideways: the camera buffer is sensor-oriented, so turn it with the display
        // (same rule as the Android Camera2 sample) and over-scale so the bubble stays filled.
        int rot = displayRotation();
        if (rot == android.view.Surface.ROTATION_90 || rot == android.view.Surface.ROTATION_270) {
            matrix.postRotate(90 * (rot - 2), vw / 2f, vh / 2f);
            float cover = Math.max(vw / (float) vh, vh / (float) vw);
            matrix.postScale(cover, cover, vw / 2f, vh / 2f);
        } else if (rot == android.view.Surface.ROTATION_180) {
            matrix.postRotate(180, vw / 2f, vh / 2f);
        }
        // Manual orientation overrides, applied about the window centre.
        if (userRotation != 0) {
            matrix.postRotate(userRotation, vw / 2f, vh / 2f);
            if (userRotation == 90 || userRotation == 270) {
                // A 90/270 turn leaves the (fixed-aspect) window unfilled; over-scale to cover.
                float cover = Math.max(vw / (float) vh, vh / (float) vw);
                matrix.postScale(cover, cover, vw / 2f, vh / 2f);
            }
        }
        if (userMirrorH) matrix.postScale(-1f, 1f, vw / 2f, vh / 2f);
        if (userMirrorV) matrix.postScale(1f, -1f, vw / 2f, vh / 2f);
        previewView.setTransform(matrix);
    }

    private int displayRotation() {
        try {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            return wm != null ? wm.getDefaultDisplay().getRotation() : android.view.Surface.ROTATION_0;
        } catch (Exception e) {
            return android.view.Surface.ROTATION_0;
        }
    }

    /** The phone was turned: rotate the bubble's picture to match (no forced setting needed). */
    @Override
    public void onConfigurationChanged(@androidx.annotation.NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (previewView != null) previewView.post(this::configureTransform);
    }

    private void toggleControlBar() {
        boolean show = webcamControls.getVisibility() != View.VISIBLE;
        fadeView(webcamControls, show);
        if (show) {
            // Sit above the live preview so the menu is never blocked by the camera texture.
            webcamControls.bringToFront();
            webcamControls.setElevation(dp(8));
            scheduleHideControls(); // auto-dismiss if left untouched (forgotten-on-record safety net)
        } else {
            mainHandler.removeCallbacks(hideControlsRunnable);
        }
    }

    /** Reset/start the quiet-period timer that slowly fades the controls away if untouched. */
    private void scheduleHideControls() {
        if (webcamControls.getVisibility() != View.VISIBLE) return;
        mainHandler.removeCallbacks(hideControlsRunnable);
        mainHandler.postDelayed(hideControlsRunnable, CONTROLS_HIDE_DELAY_MS);
    }

    private void fadeView(View v, boolean show) {
        fadeView(v, show, 160);
    }

    /** Cross-fade a view in/out over {@code durationMs} (no hard single-frame pop). */
    private void fadeView(View v, boolean show, long durationMs) {
        if (v == null) return;
        v.animate().cancel();
        if (show) {
            v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(durationMs).start();
        } else {
            v.animate().alpha(0f).setDuration(durationMs)
                    .withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }

    /**
     * Reveals the resize handle and schedules it to fade out after a short delay, so it only appears
     * while you're moving the window and then gets out of the way — keeping the recorded overlay clean
     * (the "invisible UI" ethos). Fade-in is gentle (~320ms); fade-out is very slow + subtle (~640ms)
     * so it doesn't draw the eye as it leaves.
     */
    private void flashResizeHandle() {
        if (resizeHandle == null || isMinimized) return;
        mainHandler.removeCallbacks(hideHandleRunnable);
        if (resizeHandle.getVisibility() != View.VISIBLE || resizeHandle.getAlpha() < 1f) {
            fadeView(resizeHandle, true, 320);
        }
    }

    /** Fade the handle out after the move/resize gesture settles. */
    private void scheduleHideResizeHandle() {
        if (resizeHandle == null) return;
        mainHandler.removeCallbacks(hideHandleRunnable);
        mainHandler.postDelayed(hideHandleRunnable, HANDLE_HIDE_DELAY_MS);
    }

    private void place(@Nullable String where) {
        if (where == null || overlayView == null) return;
        if ("shrink".equals(where) || "grow".equals(where)) {
            boolean small = "shrink".equals(where);
            if (small != isMinimized) setMinimized(small);
            return;
        }
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        int width = layoutParams.width > 0 ? layoutParams.width : overlayView.getWidth();
        int height = layoutParams.height > 0 ? layoutParams.height : overlayView.getHeight();
        BubbleCorner at = BubbleCorner.of(where, screen.widthPixels, screen.heightPixels, width, height,
                dp(12));
        if (at == null) return;
        layoutParams.x = at.x;
        layoutParams.y = at.y;
        windowManager.updateViewLayout(overlayView, layoutParams);
        savePosition();
    }

    private void setMinimized(boolean minimize) {
        isMinimized = minimize;
        mainHandler.removeCallbacks(hideHandleRunnable);
        mainHandler.removeCallbacks(hideControlsRunnable);
        if (minimize) {
            closeCamera();
            stopAvatarTracking(); // A4: release the tracker's camera too (battery + single-owner)
            webcamCard.setVisibility(View.GONE);
            // Outgoing card is instant (the window resizes too, so fading it would clip); the
            // incoming view fades in for a soft swap.
            fadeView(webcamBubble, true);
            layoutParams.width = dp(56);
            layoutParams.height = dp(56);
        } else {
            webcamBubble.setVisibility(View.GONE);
            fadeView(webcamCard, true);
            resizeHandle.setVisibility(View.GONE); // stays hidden until the window is moved again
            SharedPreferences p = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            int width = p.getInt("width", dp(160));
            layoutParams.width = width;
            layoutParams.height = p.getInt("height", (int) (width / ASPECT));
            if (avatarEntry != null) {
                startAvatarTracking(); // A4: selection survived the minimize
            } else if (previewView.isAvailable()) {
                openCamera();
            }
        }
        windowManager.updateViewLayout(overlayView, layoutParams);
        if (!minimize) {
            applyRoundness();
        }
    }

    private void savePosition() {
        SharedPreferences.Editor editor = getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("x", layoutParams.x)
                .putInt("y", layoutParams.y);
        if (!isMinimized) {
            editor.putInt("width", layoutParams.width)
                    .putInt("height", layoutParams.height);
        }
        editor.apply();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    // -------------------- Dual-stream recording bridge --------------------

    /** @return true when the overlay is up AND showing the live camera (not an avatar). */
    public static boolean isPlainWebcamActive() {
        FloatingWebcamService i = instance;
        return i != null && i.avatarEntry == null;
    }

    /** The camera's currently-chosen preview size, or null if unavailable. */
    @Nullable
    public static Size getActivePreviewSize() {
        FloatingWebcamService i = instance;
        return i != null ? i.previewSize : null;
    }

    /** The active camera's sensor orientation (degrees), or 90 as a default. */
    public static int getActiveSensorOrientation() {
        FloatingWebcamService i = instance;
        return i != null ? i.sensorOrientation : 90;
    }

    /**
     * Adds {@code encoderSurface} as a second target on the camera session so the
     * raw feed is encoded to the dual-stream file. Rebuilds the capture session
     * (a brief preview blip at recording-start is acceptable). Returns false if
     * the overlay is in avatar mode (no camera pixels) or not ready.
     */
    public static boolean attachRecordingSurface(Surface encoderSurface) {
        FloatingWebcamService i = instance;
        if (i == null || encoderSurface == null) {
            return false;
        }
        return i.attachRecordingSurfaceInternal(encoderSurface);
    }

    /** Removes the encoder target and rebuilds the plain preview session. */
    public static void detachRecordingSurface() {
        FloatingWebcamService i = instance;
        if (i != null) {
            i.detachRecordingSurfaceInternal();
        }
    }

    private boolean attachRecordingSurfaceInternal(Surface s) {
        if (avatarEntry != null) {
            FLog.w(TAG, "attachRecordingSurface: avatar mode active, no raw camera feed");
            return false;
        }
        recordingSurface = s;
        if (cameraHandler != null) {
            cameraHandler.post(this::restartCaptureSession);
        }
        return true;
    }

    private void detachRecordingSurfaceInternal() {
        recordingSurface = null;
        if (cameraHandler != null) {
            cameraHandler.post(this::restartCaptureSession);
        }
    }

    /** Rebuilds the capture session (keeps the camera open) to add/remove the encoder target. */
    private void restartCaptureSession() {
        if (cameraDevice == null || previewView == null || !previewView.isAvailable()) {
            return;
        }
        if (captureSession != null) {
            try {
                captureSession.close();
            } catch (Exception ignore) {
            }
            captureSession = null;
        }
        startPreview();
    }

    // -------------------- Camera --------------------

    private void openCamera() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            FLog.e(TAG, "Camera permission not granted; closing webcam overlay");
            stopSelf();
            return;
        }
        CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            String cameraId;
            if (!useFrontCamera && backCameraIds.length > 0) {
                cameraId = backCameraIds[backCameraIndex % backCameraIds.length];
            } else {
                cameraId = findCamera(manager,
                        useFrontCamera ? CameraCharacteristics.LENS_FACING_FRONT
                                : CameraCharacteristics.LENS_FACING_BACK);
            }
            if (cameraId == null) {
                FLog.e(TAG, "No matching camera found");
                return;
            }
            Integer orientation = manager.getCameraCharacteristics(cameraId)
                    .get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = orientation != null ? orientation : 90;
            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    cameraDevice = camera;
                    startPreview();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    camera.close();
                    cameraDevice = null;
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    FLog.e(TAG, "Camera error: " + error);
                    camera.close();
                    cameraDevice = null;
                }
            }, cameraHandler);
        } catch (CameraAccessException | SecurityException e) {
            FLog.e(TAG, "Failed to open camera", e);
        }
    }

    @Nullable
    private String findCamera(CameraManager manager, int facing) throws CameraAccessException {
        for (String id : manager.getCameraIdList()) {
            Integer lensFacing = manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING);
            if (lensFacing != null && lensFacing == facing) {
                return id;
            }
        }
        return null;
    }

    private void startPreview() {
        if (cameraDevice == null || !previewView.isAvailable()) return;
        try {
            SurfaceTexture texture = previewView.getSurfaceTexture();
            previewSize = choosePreviewSize();
            texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            mainHandler.post(this::configureTransform);
            Surface surface = new Surface(texture);

            // Dual-stream: when ScreenRecordingService has attached an encoder input
            // surface, add it as a SECOND target so the raw feed is encoded to its own
            // file (2 streams on one session — guaranteed headroom per the spec).
            Surface rec = recordingSurface;
            java.util.List<Surface> targets = new java.util.ArrayList<>();
            targets.add(surface);
            if (rec != null && rec.isValid()) {
                targets.add(rec);
            }

            CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(
                    rec != null ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(surface);
            if (rec != null && rec.isValid()) {
                builder.addTarget(rec);
            }

            cameraDevice.createCaptureSession(targets,
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            if (cameraDevice == null) return;
                            captureSession = session;
                            try {
                                session.setRepeatingRequest(builder.build(), null, cameraHandler);
                            } catch (CameraAccessException e) {
                                FLog.e(TAG, "Failed to start preview", e);
                            } catch (IllegalStateException e) {     // a newer one has closed it, and shows the picture
                                FLog.w(TAG, "This session was over before it began", e);
                            }
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            FLog.e(TAG, "Capture session configuration failed");
                        }
                    }, cameraHandler);
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Failed to create preview session", e);
        } catch (IllegalArgumentException | IllegalStateException e) {  // the film's surface is gone already; the next session comes without it
            FLog.w(TAG, "No session with what was there a moment ago", e);
        }
    }

    private Size choosePreviewSize() {
        // Modest size keeps GPU/battery cost low; the window is small on screen.
        try {
            CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
            StreamConfigurationMap map = manager.getCameraCharacteristics(cameraDevice.getId())
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map != null) {
                Size best = null;
                for (Size size : map.getOutputSizes(SurfaceTexture.class)) {
                    if (size.getWidth() <= 1280 && (best == null || size.getWidth() > best.getWidth())) {
                        best = size;
                    }
                }
                if (best != null) return best;
            }
        } catch (CameraAccessException e) {
            FLog.e(TAG, "Failed to query preview sizes", e);
        }
        return new Size(960, 720);
    }

    private void closeCamera() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isRunning = false;
        instance = null;
        recordingSurface = null;
        // Dual-stream: if a recording is teeing into us, tell it to finalize the
        // webcam file now (a shorter-but-valid pair beats a corrupt file).
        OverlayLifecycleListener l = overlayListener;
        if (l != null) {
            try {
                l.onOverlayClosed();
            } catch (Exception e) {
                FLog.w(TAG, "overlay-closed listener failed", e);
            }
        }
        mainHandler.removeCallbacks(hideHandleRunnable);
        mainHandler.removeCallbacks(hideControlsRunnable);
        releaseAvatarResources(); // A4: tracker camera + sheet bitmaps
        closeCamera();
        if (cameraThread != null) {
            cameraThread.quitSafely();
        }
        if (overlayView != null) {
            windowManager.removeView(overlayView);
        }
    }
}

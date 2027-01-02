package com.fadcam.fadrec.services;


import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.Log;
import com.fadcam.FLog;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import android.provider.DocumentsContract;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.encoding.WebcamEncoderPipeline;
import com.fadcam.visualizer.LiveVisualizer;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.opengl.WatermarkInfoProvider;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;

/** The screen recorder as it was before {@link ScreenSession}, one tick away ("The old recorder"). */
final class OldScreenWork extends android.content.ContextWrapper implements ScreenWork {

    private final ScreenRecordingService host;

    OldScreenWork(@NonNull ScreenRecordingService host) {
        super(host);
        this.host = host;
        onCreate();
    }

    @Override public void command(@NonNull Intent asked) { onStartCommand(asked); }

    @Override public void over() { onDestroy(); }

    private void stopSelf() { host.stopSelf(); }

    private void stopForeground(int how) { host.stopForeground(how); }

    private void startForeground(int id, Notification n) { host.startForeground(id, n); }

    /** Tests only: Android does not let the service say that it uses the microphone, as from version 14 on behind other apps. */
    private static volatile boolean typeRefusedForTest;

    /**
     * CAP-micrefused: before the microphone is opened, the first time and each time it is asked again. Said only afterwards, Android
     * refused it as soon as it no longer counted the app as in front, and the take was lost.
     */
    private void usesTheMicrophone() {
        if (enableAudioForSession && !finishing.get()) front(true);
    }

    /** False when Android does not let it use the microphone now: the service stays in front as it was. */
    private boolean front(boolean hears) {
        try {
            if (hears && typeRefusedForTest) throw new SecurityException("a test says so");
            androidx.core.app.ServiceCompat.startForeground(host, NOTIFICATION_ID, createNotification(), hears
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            return true;
        } catch (RuntimeException e) {
            FLog.w(TAG, hears ? "The service may not use the microphone now" : "The notification stays as it is", e);
            return false;
        }
    }

    private static final String TAG = "ScreenRecordingService";
    private static final int NOTIFICATION_ID = 2; // Different from RecordingService (ID=1)
    private static final String CHANNEL_ID = "ScreenRecordingChannel";

    // MediaProjection components
    private MediaProjectionManager mediaProjectionManager;
    private MediaProjection mediaProjection;
    private VirtualDisplay previewOnlyVirtualDisplay;
    
    // Recording pipeline (MediaCodec + FragmentedMp4)
    private volatile ScreenFilm recordingPipeline;
    private File outputFile;
    private com.fadcam.services.EmptyTake emptyTake = new com.fadcam.services.EmptyTake();   // one for each take
    private final com.fadcam.media.FilmWatch filmWatch = new com.fadcam.media.FilmWatch(new Handler(Looper.getMainLooper()));
    private final java.util.concurrent.atomic.AtomicBoolean finishing = new java.util.concurrent.atomic.AtomicBoolean();
    private boolean begunAgain;                 // this take was started again because the first got no picture
    private boolean filmedBefore;               // and the first had filmed something, which is kept
    private final com.fadcam.media.PhoneCare phoneCare = new com.fadcam.media.PhoneCare();
    @Nullable private VirtualDisplay displayToGoOnWith;
    /** The screen's capture, resting between two takes with nothing to draw on: "Stay ready to record". */
    @Nullable private VirtualDisplay restingDisplay;
    private volatile boolean projectionGone;        // Android or the person ended it: there is nothing to stay ready with
    @Nullable private MediaProjection.Callback projectionCallback;
    // SAF storage support (for custom storage location)
    private android.os.ParcelFileDescriptor safRecordingPfd;
    private android.net.Uri safRecordingUri; // Track SAF URI for notification/broadcasting

    // Segment rollover PFD management (deferred close for SAF auto-splitting)
    private android.os.ParcelFileDescriptor previousSegmentPfd;
    private android.os.ParcelFileDescriptor currentSegmentPfd;

    // Dual-stream recording: raw webcam captured to its own <screenfile>_webcam.mp4
    // (spec Phases 1-3). Guarded so overlay-close vs recording-stop can't double-stop.
    private WebcamEncoderPipeline webcamPipeline;
    private android.os.ParcelFileDescriptor webcamPfd;
    private File webcamOutputFile;
    private android.net.Uri webcamOutputUri;
    private final Object webcamLock = new Object();
    private FloatingWebcamService.OverlayLifecycleListener webcamOverlayListener;
    
    // State management
    private ScreenRecordingState recordingState = ScreenRecordingState.NONE;
    private long recordingStartTime;
    private long pauseStartTime; // Track when pause started
    private long totalPausedTime; // Accumulate total paused duration
    private boolean forceNoAudioForThisStart = false;
    private boolean enableAudioForSession = false;
    private boolean previewOnlyActive = false;
    private Surface currentPreviewSurface;
    private int currentPreviewSurfaceWidth = -1;
    private int currentPreviewSurfaceHeight = -1;
    
    // Configuration
    private SharedPreferencesManager sharedPreferencesManager;
    private PowerManager.WakeLock recordingWakeLock;
    
    // Threading
    private Handler backgroundHandler;
    private HandlerThread backgroundThread;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    
    // Display metrics
    private int screenWidth;
    private int screenHeight;
    /** A film of another shape than the screen is filled, and what does not fit is cut off; else black stands around it. */
    private boolean screenFill;
    private int screenDensity;
    
    private void onCreate() {
        FLog.d(TAG, "onCreate: ScreenRecordingService creating...");
        
        // Initialize SharedPreferencesManager
        sharedPreferencesManager = SharedPreferencesManager.getInstance(getApplicationContext());
        
        // Initialize MediaProjectionManager
        mediaProjectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mediaProjectionManager == null) {
            FLog.e(TAG, "Failed to get MediaProjectionManager");
            stopSelf();
            return;
        }
        
        // Setup background thread for recording operations
        backgroundThread = new HandlerThread("ScreenRecordingBackground");
        backgroundThread.start();
        backgroundHandler = new Handler(backgroundThread.getLooper());

        readScreenSize();

        // Create notification channel
        createNotificationChannel();

        FLog.d(TAG, "ScreenRecordingService created successfully");
    }

    /** The chosen size; read again for each take, because the service may have stayed ready since the last. */
    private void readScreenSize() {
        WindowManager windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (windowManager != null) {
            DisplayMetrics metrics = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(metrics);
            screenDensity = metrics.densityDpi;

            // Read configured resolution from SharedPreferences, fall back to device screen size
            com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(this);
            android.util.Size res = prefs.getScreenRecordingResolution();
            screenWidth = res.getWidth();
            screenHeight = res.getHeight();
            screenFill = prefs.isScreenFilmFill();
            FLog.d(TAG, String.format("Screen recording resolution: %dx%d (device: %dx%d @%ddpi)",
                    screenWidth, screenHeight, metrics.widthPixels, metrics.heightPixels, screenDensity));
        }
    }

    private void onStartCommand(Intent intent) {
        if (intent == null) {
            FLog.w(TAG, "onStartCommand: null intent, stopping service");
            stopSelf();
            return;
        }

        String action = intent.getAction();
        // FLog.d(TAG, "onStartCommand: action=" + action);

        if (action == null) {
            stopSelf();
            return;
        }

        switch (action) {
            case Constants.INTENT_ACTION_START_SCREEN_RECORDING:
                handleStartRecording(intent);
                break;
                
            case Constants.INTENT_ACTION_STOP_SCREEN_RECORDING:
                handleStopRecording();
                break;
                
            case Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING:
                handlePauseRecording();
                break;
                
            case Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING:
                handleResumeRecording();
                break;

            case Constants.INTENT_ACTION_SET_SCREEN_RECORDING_MUTE:
                handleSetMute(intent);
                break;

            case Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE:
                handleQueryRecordingState();
                break;

            case Constants.INTENT_ACTION_START_SCREEN_PREVIEW_ONLY:
                handleStartPreviewOnly(intent);
                break;

            case ScreenRecordingService.ACTION_END_READY:
                endReady();
                break;

            case Constants.INTENT_ACTION_STOP_SCREEN_PREVIEW_ONLY:
                handleStopPreviewOnly();
                break;

            case Constants.INTENT_ACTION_CHANGE_SCREEN_PREVIEW_SURFACE:
                handleChangePreviewSurface(intent);
                break;
                
            default:
                FLog.w(TAG, "Unknown action: " + action);
                break;
        }

    }

    /**
     * Sends a state callback broadcast with the current state.
     * Used by UI to reconcile stale persisted state after app updates/crashes.
     */
    private void handleQueryRecordingState() {
        FLog.d(TAG, "handleQueryRecordingState: state=" + recordingState);

        // Broadcast current state
        Intent stateIntent = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK);
        stateIntent.putExtra("recordingState", recordingState.name());
        stateIntent.putExtra(Constants.EXTRA_SCREEN_PREVIEW_ONLY_ACTIVE, previewOnlyActive);
        stateIntent.putExtra(
            Constants.EXTRA_SCREEN_PREVIEW_ENABLED,
            currentPreviewSurface != null && currentPreviewSurface.isValid()
        );
        stateIntent.putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, recordingStartTime);
        stateIntent.putExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, pauseStartTime);
        LocalBroadcastManager.getInstance(this).sendBroadcast(stateIntent);
    }

    private void handleStartPreviewOnly(Intent intent) {
        FLog.d(TAG, "handleStartPreviewOnly: Starting screen preview-only");

        updatePreviewSurfaceFromIntent(intent);

        if (currentPreviewSurface == null || !currentPreviewSurface.isValid()) {
            FLog.w(TAG, "handleStartPreviewOnly: No valid preview surface");
            return;
        }

        Notification notification = createNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            androidx.core.app.ServiceCompat.startForeground(host, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        if (restingDisplay != null) {           // Android 14+: one picture per yes; the preview brings its own
            forgetReady();
            releaseProjectionIfIdle();
        }
        if (!ensureMediaProjection(intent)) {
            return;
        }

        previewOnlyActive = true;
        refreshPreviewOnlyVirtualDisplay();
        handleQueryRecordingState();
    }

    private void handleStopPreviewOnly() {
        FLog.d(TAG, "handleStopPreviewOnly");
        previewOnlyActive = false;
        releasePreviewOnlyVirtualDisplay();
        if (recordingState == ScreenRecordingState.NONE) {
            releaseProjectionIfIdle();
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
            stopSelf();
        } else {
            handleQueryRecordingState();
        }
    }

    private void handleChangePreviewSurface(Intent intent) {
        updatePreviewSurfaceFromIntent(intent);

        boolean surfaceValid = currentPreviewSurface != null && currentPreviewSurface.isValid();
        FLog.d(TAG, "handleChangePreviewSurface: surface=" + (surfaceValid ? "valid " + currentPreviewSurfaceWidth + "x" + currentPreviewSurfaceHeight : "null/invalid"));

        if (recordingPipeline != null) {
            recordingPipeline.setPreviewSurface(
                currentPreviewSurface,
                currentPreviewSurfaceWidth,
                currentPreviewSurfaceHeight
            );
        } else if (previewOnlyActive) {
            refreshPreviewOnlyVirtualDisplay();
        }
        // NOTE: do NOT call handleQueryRecordingState() here — the recording state has not changed,
        // only the preview surface. Broadcasting state on every surface-size change (animation
        // frames) floods logcat and causes redundant SharedPrefs writes.
    }

    /**
     * Handles the start recording intent.
     * Initializes MediaProjection and starts screen recording.
     */
    private void handleStartRecording(Intent intent) {
        FLog.d(TAG, "handleStartRecording: Starting screen recording");
        
        if (recordingState != ScreenRecordingState.NONE) {
            FLog.w(TAG, "Recording already in progress, ignoring start request");
            if (recordingState == ScreenRecordingState.STOPPING) com.fadcam.media.RecorderSays.warn(this, R.string.record_refused_still_saving);
            return;
        }
        
        // Start foreground immediately to avoid crash
        recordingState = ScreenRecordingState.NONE;
        Notification notification = createNotification();
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            androidx.core.app.ServiceCompat.startForeground(host, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        
        forceNoAudioForThisStart = intent.getBooleanExtra(
            Constants.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO,
            false
        );
        updatePreviewSurfaceFromIntent(intent);
        if (!ensureMediaProjection(intent)) {
            return;
        }
        MediaProjectionHelper.setReady(false);
        if (restingDisplay != null) {
            displayToGoOnWith = restingDisplay;
            restingDisplay = null;
        }
        readScreenSize();
        previewOnlyActive = false;
        releasePreviewOnlyVirtualDisplay();
        
        // Start recording on background thread
        backgroundHandler.post(() -> {
            try {
                startScreenRecording();
            } catch (NoRoomToRecord e) {
                FLog.w(TAG, e.getMessage());
                mainHandler.post(() -> {
                    JoyToast.error(this, getString(R.string.record_no_room_to_start), Toast.LENGTH_LONG).show();
                    stopSelf();
                });
            } catch (IOException e) {
                String errorMsg = e.getMessage() != null ? e.getMessage() : "I/O error";
                FLog.e(TAG, "IOException starting screen recording: " + errorMsg, e);
                mainHandler.post(() -> {
                    JoyToast.error(this, getString(R.string.screen_rec_failed, errorMsg), Toast.LENGTH_SHORT).show();
                    stopSelf();
                });
            } catch (Exception e) {
                String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                FLog.e(TAG, "Error starting screen recording: " + errorMsg, e);
                mainHandler.post(() -> {
                    JoyToast.error(this, getString(R.string.screen_rec_failed, errorMsg), Toast.LENGTH_SHORT).show();
                    stopSelf();
                });
            }
        });
    }

    private boolean ensureMediaProjection(Intent intent) {
        if (mediaProjection != null) {
            return true;
        }

        int resultCode = intent.getIntExtra("resultCode", Activity.RESULT_CANCELED);
        if (resultCode != Activity.RESULT_OK) {
            FLog.e(TAG, "MediaProjection permission denied - resultCode: " + resultCode);
            JoyToast.error(this, getString(R.string.screen_rec_permission_required), Toast.LENGTH_SHORT).show();
            stopSelf();
            return false;
        }

        FLog.d(TAG, "Got resultCode: " + resultCode + " (RESULT_OK), creating MediaProjection");

        try {
            Intent permissionIntent = intent.getParcelableExtra("permissionData");
            if (permissionIntent == null) {
                FLog.d(TAG, "permissionData not found, using intent extras directly");
                permissionIntent = intent;
            }

            mediaProjection = mediaProjectionManager.getMediaProjection(resultCode, permissionIntent);
            if (mediaProjection == null) {
                throw new RuntimeException("MediaProjectionManager.getMediaProjection() returned null");
            }

            projectionGone = false;
            projectionCallback = new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    FLog.d(TAG, "MediaProjection stopped externally");
                    projectionGone = true;
                    forgetReady();
                    com.fadcam.fadrec.MediaProjectionHelper.clearGrant();
                    previewOnlyActive = false;
                    releasePreviewOnlyVirtualDisplay();
                    if (recordingState != ScreenRecordingState.NONE) {
                        handleStopRecording();
                    } else {
                        releaseProjectionIfIdle();
                        stopForeground(Service.STOP_FOREGROUND_REMOVE);
                        stopSelf();
                    }
                }
            };
            mediaProjection.registerCallback(projectionCallback, backgroundHandler);
            return true;
        } catch (SecurityException e) {
            FLog.e(TAG, "SecurityException creating MediaProjection - permission may have been revoked", e);
            com.fadcam.fadrec.MediaProjectionHelper.clearGrant();
            JoyToast.error(this, getString(R.string.screen_rec_permission_error, e.getMessage()), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            FLog.e(TAG, "Error creating MediaProjection: " + errorMsg, e);
            com.fadcam.fadrec.MediaProjectionHelper.clearGrant();
            JoyToast.error(this, getString(R.string.screen_rec_mediaprojection_error, errorMsg), Toast.LENGTH_SHORT).show();
        }

        stopSelf();
        return false;
    }

    private void updatePreviewSurfaceFromIntent(@Nullable Intent intent) {
        if (intent == null || !intent.hasExtra("SURFACE")) {
            return;
        }
        currentPreviewSurface = intent.getParcelableExtra("SURFACE");
        currentPreviewSurfaceWidth = intent.getIntExtra("SURFACE_WIDTH", -1);
        currentPreviewSurfaceHeight = intent.getIntExtra("SURFACE_HEIGHT", -1);
    }

    private void refreshPreviewOnlyVirtualDisplay() {
        releasePreviewOnlyVirtualDisplay();
        if (!previewOnlyActive || mediaProjection == null || currentPreviewSurface == null || !currentPreviewSurface.isValid()) {
            return;
        }
        int width = currentPreviewSurfaceWidth > 0 ? currentPreviewSurfaceWidth : screenWidth;
        int height = currentPreviewSurfaceHeight > 0 ? currentPreviewSurfaceHeight : screenHeight;
        previewOnlyVirtualDisplay = mediaProjection.createVirtualDisplay(
            "ScreenPreviewOnly",
            width,
            height,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            currentPreviewSurface,
            null,
            null
        );
    }

    private void releasePreviewOnlyVirtualDisplay() {
        if (previewOnlyVirtualDisplay != null) {
            try {
                previewOnlyVirtualDisplay.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing preview-only virtual display", e);
            }
            previewOnlyVirtualDisplay = null;
        }
    }

    private void releaseProjectionIfIdle() {
        if (recordingState != ScreenRecordingState.NONE || previewOnlyActive) {
            return;
        }
        if (mediaProjection != null) {
            try {
                // Our own ending is no withdrawal: heard as one, it threw the person's yes away after every take,
                // and Android 13 and older asked again each time.
                if (projectionCallback != null) mediaProjection.unregisterCallback(projectionCallback);
                projectionCallback = null;
                mediaProjection.stop();
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping MediaProjection", e);
            }
            mediaProjection = null;
        }
    }

    /** After a take: keeps the capture open, resting, and says so in the notification until the person turns it off. */
    private void beginReady() {
        MediaProjectionHelper.setReady(true);
        androidx.core.app.ServiceCompat.startForeground(host, NOTIFICATION_ID, readyNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        FLog.i(TAG, "Staying ready to record");
    }

    private void forgetReady() {
        MediaProjectionHelper.setReady(false);
        VirtualDisplay d = restingDisplay;
        restingDisplay = null;
        if (d != null) d.release();
    }

    /** "Turn off" in the notification, or the setting. A take that is running goes on. */
    private void endReady() {
        if (recordingState != ScreenRecordingState.NONE) return;
        forgetReady();
        releaseProjectionIfIdle();
        stopForeground(Service.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private Notification readyNotification() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), flags);
        PendingIntent off = PendingIntent.getService(this, 2,
                new Intent(this, ScreenRecordingService.class).setAction(ScreenRecordingService.ACTION_END_READY), flags);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.screen_ready_title))
                .setContentText(getString(R.string.screen_ready_text))
                .setSmallIcon(R.drawable.screen_recorder)
                .setContentIntent(open)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(R.drawable.ic_notification_stop, getString(R.string.screen_ready_off), off)
                .build();
    }

    /**
     * Starts the actual screen recording.
     * Makes the {@link ScreenFilm} and starts it.
     */
    private void startScreenRecording() throws IOException {
        finishing.set(false);
        FLog.d(TAG, "startScreenRecording: Initializing ScreenFilm");
        FLog.i(
            TAG,
            "Diagnostics: brand=" + Build.BRAND
                + " manufacturer=" + Build.MANUFACTURER
                + " model=" + Build.MODEL
                + " sdk=" + Build.VERSION.SDK_INT
        );
        
        // Validate MediaProjection
        if (mediaProjection == null) {
            throw new IOException("MediaProjection is null - permission may have been revoked or not granted");
        }
        
        // Create output file (may set safRecordingPfd for SAF mode, or return File for internal)
        outputFile = createOutputFile();
        // outputFile == null is valid for SAF mode; check both
        if (outputFile == null && safRecordingPfd == null) {
            throw new IOException("Failed to create output file - check storage permissions and available space");
        }
        
        // Get audio config
        String audioSource = sharedPreferencesManager.getScreenRecordingAudioSource();
        boolean prefersAudio = Constants.AUDIO_SOURCE_MIC.equals(audioSource)
            || Constants.AUDIO_SOURCE_INTERNAL.equals(audioSource);
        boolean needsMicPermission = Constants.AUDIO_SOURCE_MIC.equals(audioSource);
        boolean hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
        // Internal audio only requires RECORD_AUDIO permission too (for AudioRecord)
        boolean enableAudio = prefersAudio && !forceNoAudioForThisStart && hasMicPermission;
        enableAudioForSession = enableAudio;
        // Muted is for the take it was pressed in. Kept from one to the next, every later film came out silent.
        sharedPreferencesManager.setScreenRecordingMuted(false);
        if (prefersAudio && !hasMicPermission) {
            FLog.w(TAG, "Audio permission missing - forcing muted screen recording (source: " + audioSource + ")");
            if (!forceNoAudioForThisStart) com.fadcam.media.RecorderSays.warn(this, R.string.mic_not_allowed);
            sharedPreferencesManager.setScreenRecordingMuted(true);
        }
        if (forceNoAudioForThisStart) {
            FLog.d(TAG, "Force-no-audio flag set for this recording session");
        }
        
        // Calculate bitrate based on resolution
        int fps = sharedPreferencesManager.getScreenRecordingFrameRate();
        // Always the screen as it is held right now: the recording follows its turns by itself. The old page's Orientation
        // changed nothing but the very first picture, which came out small and sideways.
        String screenOrientation = com.fadcam.fadrec.RecordingGeometry.AUTO;
        boolean displayLandscape = false;
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            displayLandscape = dm.widthPixels > dm.heightPixels;
        }
        int lo = Math.min(screenWidth, screenHeight);
        int hi = Math.max(screenWidth, screenHeight);
        int[] vs = com.fadcam.fadrec.RecordingGeometry.recordingSize(
                displayLandscape ? hi : lo, displayLandscape ? lo : hi, screenOrientation);
        int videoWidth = vs[0];
        int videoHeight = vs[1];

        // Bitrate: 0 = Auto (VBR, encoder adapts); positive = fixed CBR bitrate
        int userBitrate = sharedPreferencesManager.getScreenRecordingBitrate();

        int finalBitrate;
        String bitrateMode;
        if (userBitrate <= 0) {
            // Auto mode: use calculated bitrate with VBR encoding
            finalBitrate = com.fadcam.fadrec.RecordingGeometry.autoBitrate(videoWidth, videoHeight, fps);
            bitrateMode = getString(R.string.screen_rec_bitrate_mode_auto);
        } else {
            // Manual mode: use user-selected fixed bitrate
            finalBitrate = userBitrate;
            bitrateMode = getString(R.string.screen_rec_bitrate_mode_manual);
        }

        FLog.d(TAG, String.format("Video config: %dx%d @%dfps, bitrate=%d (%s), orientation=%s, audio=%s (source=%s)",
            videoWidth, videoHeight,
            fps,
            finalBitrate,
            bitrateMode,
            screenOrientation,
            enableAudio ? "enabled" : "disabled",
            audioSource));

        // Room to record (work-loss audit F5): refuse in plain words before writing anything.
        refuseIfNoRoom(finalBitrate);

        emptyTake = new com.fadcam.services.EmptyTake();
        emptyTake.made(this, safRecordingPfd == null ? outputFile : null, safRecordingUri);

        // Build recording pipeline
        try {
            ScreenFilm.Plan plan = new ScreenFilm.Plan(this, mediaProjection)
                .picture(videoWidth, videoHeight, screenDensity, screenFill, fps, finalBitrate)
                .sound(enableAudio ? audioSource : null)
                .beforeMic(this::usesTheMicrophone)
                .display(displayToGoOnWith)
                .stamp(createWatermarkInfoProvider());

            // Use FileDescriptor for SAF mode, file path for internal storage
            if (safRecordingPfd != null) {
                FLog.d(TAG, "Using SAF FileDescriptor for output");
                plan.into(null, safRecordingPfd.getFileDescriptor());
            } else {
                FLog.d(TAG, "Using internal storage file path for output");
                plan.into(outputFile.getAbsolutePath(), null);
            }

            insideFromNowOn = null;
            // Auto-splitting: works for both internal storage and SAF
            try {
                boolean splitEnabled = sharedPreferencesManager.sharedPreferences.getBoolean(
                        SharedPreferencesManager.PREF_VIDEO_SPLITTING_ENABLED, false);
                if (splitEnabled) {
                    int splitSizeMb = sharedPreferencesManager.sharedPreferences.getInt(
                            SharedPreferencesManager.PREF_VIDEO_SPLIT_SIZE_MB, 2048);
                    long maxBytes = splitSizeMb * 1024L * 1024L;
                    String storageMode = sharedPreferencesManager.getStorageMode();
                    final boolean isSaf = SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(storageMode);

                    if (isSaf) {
                        FLog.d(TAG, "Auto-splitting enabled (SAF mode): " + splitSizeMb + " MB per segment");
                    } else {
                        FLog.d(TAG, "Auto-splitting enabled (internal): " + splitSizeMb + " MB per segment, base: "
                                + outputFile.getAbsolutePath());
                    }

                    plan.files(maxBytes, new ScreenFilm.Files() {
                        @Override
                        public void onSegmentRollover(int nextSegmentNumber) {
                            if (isSaf && insideFromNowOn == null) {
                                // SAF: create new DocumentFile entry for the segment
                                try {
                                    String customUriString = sharedPreferencesManager.getCustomStorageUri();
                                    androidx.documentfile.provider.DocumentFile pickedDir =
                                            RecordingStoragePaths.getSafCategoryDir(
                                                    OldScreenWork.this,
                                                    customUriString,
                                                    RecordingStoragePaths.Category.SCREEN,
                                                    true);

                                    if (pickedDir == null) {
                                        FLog.e(TAG, "SAF directory null during segment rollover");
                                        folderGone(nextSegmentNumber);
                                        return;
                                    }

                                    String baseFilename = RecordingStoragePaths.recordingName(
                                            OldScreenWork.this, customUriString,
                                            RecordingStoragePaths.JoyKind.SCREEN, nextSegmentNumber,
                                            "." + Constants.RECORDING_FILE_EXTENSION);

                                    androidx.documentfile.provider.DocumentFile videoFile =
                                            pickedDir.createFile("video/" + Constants.RECORDING_FILE_EXTENSION,
                                                    baseFilename);

                                    if (videoFile == null) {
                                        FLog.e(TAG, "Failed to create SAF segment file: " + baseFilename);
                                        folderGone(nextSegmentNumber);
                                        return;
                                    }

                                    android.net.Uri safUri = videoFile.getUri();
                                    android.os.ParcelFileDescriptor pfd =
                                            getContentResolver().openFileDescriptor(safUri, "rw");   // rw: a mostly-sideways segment is tagged in place

                                    if (pfd == null) {
                                        FLog.e(TAG, "Failed to open PFD for SAF segment: " + safUri);
                                        folderGone(nextSegmentNumber);
                                        return;
                                    }

                                    // Defer closing previous PFD until next rollover
                                    if (previousSegmentPfd != null) {
                                        try {
                                            previousSegmentPfd.close();
                                        } catch (Exception ignore) {
                                        }
                                    }
                                    previousSegmentPfd = currentSegmentPfd;
                                    currentSegmentPfd = pfd;

                                    recordingPipeline.setNextOutputPath(null, pfd.getFileDescriptor());
                                    FLog.d(TAG, "SAF segment " + nextSegmentNumber + " created: " + safUri);
                                    rollWebcamSegment(videoFile.getName(), null, pickedDir);
                                } catch (Exception e) {
                                    FLog.e(TAG, "Error creating SAF segment " + nextSegmentNumber, e);
                                    folderGone(nextSegmentNumber);
                                }
                            } else if (isSaf) {
                                nextInside(nextSegmentNumber);
                            } else {
                                // Internal storage: just set the file path
                                String basePath = outputFile.getAbsolutePath();
                                String segmentPath = basePath.substring(0, basePath.lastIndexOf(".mp4"))
                                        + " part " + nextSegmentNumber + ".mp4";   // readable, like the folder's parts
                                recordingPipeline.setNextOutputPath(segmentPath, null);
                                FLog.d(TAG, "Internal segment " + nextSegmentNumber + ": " + segmentPath);
                                File part = new File(segmentPath);
                                rollWebcamSegment(part.getName(), part.getParentFile(), null);
                            }
                        }
                    });
                }
            } catch (Exception e) {
                FLog.w(TAG, "Failed to configure auto-splitting, continuing without it", e);
            }

            recordingPipeline = ScreenFilm.make(plan);
            displayToGoOnWith = null;
            recordingPipeline.setAudioMuted(sharedPreferencesManager.isScreenRecordingMuted());
            armLiveVisualizerIfEnabled();
            recordingPipeline.setPreviewSurface(
                currentPreviewSurface,
                currentPreviewSurfaceWidth,
                currentPreviewSurfaceHeight
            );
            
            FLog.d(TAG, "ScreenFilm built successfully");
            
        } catch (IOException e) {
            FLog.e(
                TAG,
                "Failed to build ScreenFilm"
                    + " display=" + screenWidth + "x" + screenHeight
                    + " density=" + screenDensity
                    + " audio=" + enableAudio,
                e
            );
            // It never began: its file goes, so that nothing unplayable is left in the Library.
            if (safRecordingPfd != null) {
                try { safRecordingPfd.close(); } catch (IOException ignored) { /* it is going anyway */ }
                safRecordingPfd = null;
            }
            emptyTake.removeIfEmpty(this);
            throw new IOException("Pipeline build error: " + e.getMessage(), e);
        }
        
        // Start recording pipeline
        try {
            // ===== FIX: Set state to IN_PROGRESS BEFORE starting pipeline =====
            // CRITICAL: If queries arrive during pipeline init (which they do), they must see
            // IN_PROGRESS state, not NONE. Otherwise MediaCodec fails with CodecException.
            recordingState = ScreenRecordingState.IN_PROGRESS;
            sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.IN_PROGRESS.name());
            
            // NOW start recording pipeline with correct internal state
            final ScreenFilm mine = recordingPipeline;
            mine.setWriteFailureListener(() -> writeFailed(mine));
            recordingPipeline.startRecording();
            recordingStartTime = SystemClock.elapsedRealtime();
            roomWatch.start();
            phoneCare.start(this, this::handleStopRecording);
            final ScreenFilm watched = recordingPipeline;
            filmWatch.start(begunAgain ? com.fadcam.media.FilmWatch.AGAIN_S : com.fadcam.media.FilmWatch.FIRST_S,
                    watched::picturesWritten, () -> recordingState == ScreenRecordingState.IN_PROGRESS
                            && (watched.picturesWritten() == 0 || watched.drawsStillScreens()),
                    () -> backgroundHandler.post(() -> noFilm(watched)));

            // Dual-stream: if enabled + capable + the webcam overlay is showing a live
            // camera, start a second encoder for the raw webcam feed sharing the same clock.
            startDualStreamWebcamIfEnabled(enableAudio);
            
            // Reset pause tracking for new recording
            pauseStartTime = 0;
            totalPausedTime = 0;

            // Save recording start time to SharedPreferences for UI timer updates
            sharedPreferencesManager.sharedPreferences.edit()
                .putLong("screen_recording_start_time", recordingStartTime)
                .apply();
            
            // FLog.i(TAG, "Screen recording started successfully");
            
            // Update UI on main thread
            mainHandler.post(() -> {
                // Acquire WakeLock
                acquireWakeLock();
                
                // Start foreground service with notification
                if (!enableAudioForSession) front(false);
                else if (!front(true)) {        // what it may use already stays as it is
                    getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, createNotification());
                }
                
                // Broadcast recording started (FadRecHomeFragment will show toast)
                broadcastRecordingStarted();
                
                // Save state to preferences
                sharedPreferencesManager.setScreenRecordingInProgress(true);
                sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.IN_PROGRESS.name());
            });
            // Remote is not told: its page shows the camera only (RemoteFeed).

        } catch (IllegalStateException e) {
            FLog.e(
                TAG,
                "IllegalStateException - Pipeline in wrong state"
                    + " recordingState=" + recordingState
                    + " previewOnly=" + previewOnlyActive
                    + " audioSession=" + enableAudioForSession,
                e
            );
            cleanupPipeline();
            recordingState = ScreenRecordingState.NONE;
            sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());
            throw new IOException("Pipeline error: " + e.getMessage(), e);
        } catch (Exception e) {
            FLog.e(
                TAG,
                "Unexpected error starting pipeline"
                    + " recordingState=" + recordingState
                    + " previewOnly=" + previewOnlyActive
                    + " audioSession=" + enableAudioForSession,
                e
            );
            cleanupPipeline();
            recordingState = ScreenRecordingState.NONE;
            sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());
            throw new IOException("Failed to start pipeline: " + e.getMessage(), e);
        }
    }

    private void handleSetMute(Intent intent) {
        boolean muted = intent.getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_MUTED, false);
        sharedPreferencesManager.setScreenRecordingMuted(muted);
        if (recordingPipeline != null) {
            recordingPipeline.setAudioMuted(muted);
        }
        Intent broadcast = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_MUTE_CHANGED);
        broadcast.putExtra(Constants.EXTRA_SCREEN_RECORDING_MUTED, muted);
        LocalBroadcastManager.getInstance(this).sendBroadcast(broadcast);
        FLog.d(TAG, "Screen recording mute updated: " + muted);
    }
    
    /**
     * Creates watermark info provider for screen recordings.
     * Respects the same watermark settings as FadCam mode.
     */
    private WatermarkInfoProvider createWatermarkInfoProvider() {
        return () -> com.fadcam.fadrec.ScreenStamp.words(this, sharedPreferencesManager);
    }

    /**
     * Clean up recording pipeline
     */
    // --- Room to record (work-loss audit F5, SHELL-31) ---
    // The camera recorder already stopped in time on a nearly full phone; screen and webcam recording
    // now do the same: a start needs room for a minute plus a margin, free space is watched while
    // recording, and a failed write stops the recording with the file kept up to its last whole piece.
    private static final long AUDIO_BITS_PER_SECOND_GUESS = 192_000L;

    /** Thrown when there is clearly not enough room to start; nothing is kept of the empty file. */
    private static final class NoRoomToRecord extends IOException {
        NoRoomToRecord(String message) { super(message); }
    }

    /** Where the take goes on since its chosen folder went away; null: it did not. */
    @Nullable private volatile File insideFromNowOn;

    private void folderGone(int nextSegmentNumber) {
        com.fadcam.media.RecorderSays.warn(this, R.string.record_folder_unreachable_kept_inside);
        nextInside(nextSegmentNumber);
    }

    /** The take's next file inside the app, though it began in the chosen folder. */
    private void nextInside(int nextSegmentNumber) {
        File folder = RecordingStoragePaths.getInternalCategoryDir(this, RecordingStoragePaths.Category.SCREEN, true);
        ScreenFilm p = recordingPipeline;
        if (folder == null || p == null) return;
        File next = com.fadcam.ui.faditor.export.ExportNames.freeFile(folder, RecordingStoragePaths.recordingName(this, null,
                RecordingStoragePaths.JoyKind.SCREEN, nextSegmentNumber, "." + Constants.RECORDING_FILE_EXTENSION));
        insideFromNowOn = folder;
        p.setNextOutputPath(next.getAbsolutePath(), null);
        rollWebcamSegment(next.getName(), folder, null);
    }

    private final com.fadcam.utils.RecordingRoomWatch roomWatch = new com.fadcam.utils.RecordingRoomWatch(
            mainHandler, this::freeBytesWhereRecording, this::stopForStorage);

    /** A film that was put away may still fail: that is no reason to stop the take that films by then. */
    private void writeFailed(ScreenFilm of) { if (recordingPipeline == of) roomWatch.writeFailed(); }

    /** Free bytes on the volume of the file being recorded, or -1 when that cannot be told. */
    private long freeBytesWhereRecording() {
        File inside = insideFromNowOn;
        if (inside != null) return com.fadcam.utils.StorageProbe.freeBytes(inside);
        android.os.ParcelFileDescriptor pfd = currentSegmentPfd != null ? currentSegmentPfd : safRecordingPfd;
        if (pfd != null) return com.fadcam.utils.StorageProbe.freeBytes(pfd.getFileDescriptor());
        File f = outputFile;
        return f != null ? com.fadcam.utils.StorageProbe.freeBytes(f) : -1L;
    }

    /** Stops the recording because the storage is (nearly) full or cannot be written; the file is kept. */
    private void stopForStorage(int messageRes) {
        if (recordingState == ScreenRecordingState.NONE || recordingState == ScreenRecordingState.STOPPING) return;
        long free = freeBytesWhereRecording();
        final ScreenFilm p = recordingPipeline;
        // The file takes no more, though there is room (its card is out, or it is as big as the card allows): on in a new one.
        if (messageRes == R.string.record_stopped_write_problem && recordingState == ScreenRecordingState.IN_PROGRESS
                && p != null && p.picturesWritten() >= 60
                && !(free >= 0 && com.fadcam.utils.RecordingRoom.mustStop(free - com.fadcam.utils.RecordingRoom.STOP_MARGIN_BYTES))) {
            com.fadcam.media.RecorderSays.warn(this, R.string.record_new_file);
            backgroundHandler.post(() -> beginAgain(p, true));
            return;
        }
        FLog.w(TAG, "Stopping the screen recording: no room to go on");
        com.fadcam.media.RecorderSays.warn(this, messageRes);
        handleStopRecording();
    }

    /** Throws (after removing the just-made empty file) when there is no room for about a minute. */
    private void refuseIfNoRoom(int videoBitrate) throws NoRoomToRecord {
        long free = freeBytesWhereRecording();
        long perSecond = com.fadcam.utils.RecordingRoom.bytesPerSecond(videoBitrate, AUDIO_BITS_PER_SECOND_GUESS);
        if (com.fadcam.utils.RecordingRoom.enoughToStart(free, perSecond)) return;
        if (safRecordingPfd != null) {
            try { safRecordingPfd.close(); } catch (Exception ignore) {}
            safRecordingPfd = null;
        }
        if (safRecordingUri != null) {
            try {
                DocumentsContract.deleteDocument(getContentResolver(), safRecordingUri);
            } catch (Exception e) {
                FLog.w(TAG, "Could not remove the empty recording file", e);
            }
            safRecordingUri = null;
        }
        if (outputFile != null && outputFile.exists() && outputFile.length() == 0) {
            outputFile.delete();
        }
        outputFile = null;
        recordingState = ScreenRecordingState.NONE;
        sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());
        throw new NoRoomToRecord("Not starting: " + free + " bytes free, needs "
                + com.fadcam.utils.RecordingRoom.neededToStart(perSecond));
    }

    /** The take has run for a while and no picture reached its file: says so and starts it again, once. */
    private void noFilm(ScreenFilm watched) {
        if (recordingState != ScreenRecordingState.IN_PROGRESS || recordingPipeline != watched) return;
        boolean filmed = watched.picturesWritten() > 0;
        if (begunAgain && !filmed) {
            FLog.e(TAG, "No picture again: stopping the screen recording");
            com.fadcam.media.RecorderSays.warn(this, filmedBefore ? R.string.record_picture_gone : R.string.record_did_not_start);
            mainHandler.post(this::handleStopRecording);
            return;
        }
        FLog.w(TAG, (filmed ? "No picture reaches the file any more" : "No picture has reached the file") + ": starting the screen recording again");
        com.fadcam.media.RecorderSays.warn(this, filmed ? R.string.record_picture_stopped : R.string.record_starting_again);
        beginAgain(watched, filmed);
    }

    /** Puts this take away, with what it filmed, and goes on with another in its place. */
    private void beginAgain(ScreenFilm watched, boolean filmed) {
        if (recordingState != ScreenRecordingState.IN_PROGRESS || recordingPipeline != watched) return;
        filmedBefore = filmed;
        begunAgain = true;
        VirtualDisplay display = watched.giveUpDisplay();
        try {
            stopDualStreamWebcam();
            watched.hurry();        // nothing is filmed until this one is put away
            watched.stopRecording();
        } catch (RuntimeException e) {
            FLog.w(TAG, "The take without pictures did not stop cleanly", e);
        }
        cleanupPipeline();          // the permission to see the screen stays: the state still says recording
        emptyTake.removeIfEmpty(this);
        outputFile = null;
        safRecordingUri = null;
        displayToGoOnWith = display;
        try {
            startScreenRecording();
        } catch (Exception e) {
            FLog.e(TAG, "The screen recording could not be started again", e);
            if (displayToGoOnWith != null) displayToGoOnWith.release();
            displayToGoOnWith = null;
            com.fadcam.media.RecorderSays.warn(this, filmed ? R.string.record_picture_gone : R.string.record_did_not_start);
            recordingState = ScreenRecordingState.IN_PROGRESS;      // so that the ordinary stop tidies up and tells every screen
            mainHandler.post(this::handleStopRecording);
        }
    }

    private void cleanupPipeline() {
        roomWatch.cancel();
        filmWatch.cancel();
        releasePreviewOnlyVirtualDisplay();
        // Safety net: finalize the webcam pipeline if a failure path reached cleanup
        // without going through stopScreenRecording (no-op if already stopped).
        stopDualStreamWebcam();
        if (recordingPipeline != null) {
            try {
                recordingPipeline.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing pipeline", e);
            }
            recordingPipeline = null;
        }
        
        if (mediaProjection != null) {
            try {
                releaseProjectionIfIdle();
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping MediaProjection", e);
            }
        }
        
        // Close SAF ParcelFileDescriptor if open
        if (safRecordingPfd != null) {
            try {
                com.fadcam.media.FileLine.closeWhenWritten(safRecordingPfd);
                FLog.d(TAG, "SAF ParcelFileDescriptor closed");
            } catch (Exception e) {
                FLog.e(TAG, "Error closing SAF ParcelFileDescriptor", e);
            }
            safRecordingPfd = null;
        }

        // Close any pending segment rollover PFDs
        if (previousSegmentPfd != null) {
            com.fadcam.media.FileLine.closeWhenWritten(previousSegmentPfd);
            previousSegmentPfd = null;
        }
        if (currentSegmentPfd != null) {
            com.fadcam.media.FileLine.closeWhenWritten(currentSegmentPfd);
            currentSegmentPfd = null;
        }
    }

    // ── Dual-stream raw-webcam recording (spec Phases 1-3) ──

    /**
     * Starts the raw-webcam encoder when: the opt-in pref is on, the device can
     * sustain two hardware encoders, and {@link FloatingWebcamService} is up and
     * showing a live camera (not an avatar). Otherwise records screen-only as today.
     * Never throws — any failure downgrades to a plain screen recording.
     *
     * @param enableAudio whether the screen session records audio (the webcam file
     *                    duplicates the same audio via the PCM tee — Decision 4).
     */
    private void startDualStreamWebcamIfEnabled(boolean enableAudio) {
        try {
            boolean prefOn = sharedPreferencesManager.sharedPreferences.getBoolean(
                    DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
            if (!prefOn) {
                return;
            }
            if (!DualEncoderCapabilityChecker.supportsDualHardwareEncode()) {
                FLog.i(TAG, "Dual-stream pref on but device can't sustain two encoders — screen-only");
                return;
            }
            if (!FloatingWebcamService.isPlainWebcamActive()) {
                FLog.i(TAG, "Dual-stream: webcam overlay not showing a live camera — screen-only");
                return;
            }
            android.util.Size camSize = FloatingWebcamService.getActivePreviewSize();
            if (camSize == null || camSize.getWidth() <= 0 || camSize.getHeight() <= 0) {
                FLog.w(TAG, "Dual-stream: webcam preview size unavailable — screen-only");
                return;
            }

            // Create the sibling output (<screenfile>_webcam.mp4). Bail to screen-only on failure.
            WebcamEncoderPipeline.Builder builder = new WebcamEncoderPipeline.Builder()
                    .setSize(camSize.getWidth(), camSize.getHeight())
                    .setVideoConfig(sharedPreferencesManager.getScreenRecordingFrameRate(),
                            com.fadcam.fadrec.RecordingGeometry.autoBitrate(camSize.getWidth(), camSize.getHeight(),
                                    sharedPreferencesManager.getScreenRecordingFrameRate()))
                    .setEnableAudio(enableAudio, Constants.DEFAULT_AUDIO_SAMPLING_RATE)
                    .setOrientationHint(FloatingWebcamService.getActiveSensorOrientation())
                    .setRecordingClock(recordingPipeline.getRecordingClock());

            if (!configureWebcamOutput(builder)) {
                FLog.w(TAG, "Dual-stream: could not create webcam output file — screen-only");
                return;
            }

            WebcamEncoderPipeline pipeline = builder.build();
            Surface encoderSurface = pipeline.getInputSurface();

            if (!FloatingWebcamService.attachRecordingSurface(encoderSurface)) {
                FLog.w(TAG, "Dual-stream: webcam service refused encoder surface — screen-only");
                pipeline.release();
                closeWebcamPfd();
                return;
            }

            final ScreenFilm beside = recordingPipeline;
            pipeline.setWriteFailureListener(() -> writeFailed(beside));
            pipeline.setSoundStoppedListener(() -> {
                if (sharedPreferencesManager.isScreenRecordingMuted()) return false;
                com.fadcam.media.RecorderSays.warn(this, com.fadcam.R.string.webcam_sound_stopped);
                return true;
            });
            pipeline.setPicturesStoppedListener(() -> {
                if (recordingState == ScreenRecordingState.STOPPING) return;        // it is closed in a moment anyway
                com.fadcam.media.RecorderSays.warn(this, com.fadcam.R.string.webcam_stopped);
                backgroundHandler.post(this::stopDualStreamWebcam);
            });
            pipeline.startRecording();

            // Tee the screen mic PCM into the webcam audio encoder (Decision 4).
            if (enableAudio) {
                final WebcamEncoderPipeline tapTarget = pipeline;
                recordingPipeline.setAudioTap(tapTarget::queueAudioData);
            }

            // Finalize cleanly if the user closes the overlay mid-recording.
            webcamOverlayListener = () -> backgroundHandler.post(this::stopDualStreamWebcam);
            FloatingWebcamService.setOverlayLifecycleListener(webcamOverlayListener);

            synchronized (webcamLock) {
                webcamPipeline = pipeline;
            }
            FLog.i(TAG, "Dual-stream webcam recording started: " + camSize.getWidth()
                    + "x" + camSize.getHeight());
        } catch (Exception e) {
            FLog.e(TAG, "Dual-stream webcam start failed — continuing screen-only", e);
            stopDualStreamWebcam();
        }
    }

    /**
     * Arms the live recording visualizer (spec Phase 4) when the FadRec waveform toggle is on.
     * Reuses the EXISTING WaveformStyleRenderer via {@link LiveVisualizer}: taps the screen mic
     * PCM (already teed in {@code ScreenFilm#queueAudioData}) and draws into the same
     * GL pass as the watermark. Only cheap (tier-1) styles can ever be armed — the persisted style
     * id is resolved against the live-eligible built-ins. Any failure downgrades to no visualizer.
     */
    private void armLiveVisualizerIfEnabled() {
        try {
            boolean armed = sharedPreferencesManager.sharedPreferences.getBoolean(
                    Constants.PREF_FADREC_LIVE_VIZ, false);
            if (!armed || recordingPipeline == null) {
                return;
            }
            String styleId = sharedPreferencesManager.sharedPreferences.getString(
                    Constants.PREF_FADREC_LIVE_VIZ_STYLE, null);
            // W1-P042: a VisLab look, drawn on VisLab's own GL thread from the same recorded sound.
            String lookId = com.fadcam.vislab.studio.RecorderLook.lookIdOf(styleId);
            if (lookId != null) {
                com.fadcam.vislab.studio.RecorderLook look = new com.fadcam.vislab.studio.RecorderLook(
                        this, lookId, Constants.DEFAULT_AUDIO_SAMPLING_RATE);
                recordingPipeline.setLiveVisualizer(look, look::onPcm);
                FLog.i(TAG, "Live visualizer armed: VisLab look=" + lookId);
                return;
            }
            com.fadcam.ui.faditor.model.WaveformStyle style =
                    LiveVisualizer.resolveArmedStyle(this, styleId);
            if (style == null) {
                FLog.w(TAG, "Live visualizer armed but no eligible style found — skipping");
                return;
            }
            LiveVisualizer viz = new LiveVisualizer(style, Constants.DEFAULT_AUDIO_SAMPLING_RATE);
            recordingPipeline.setLiveVisualizer(viz, viz::onPcm);
            // Fires exactly ONCE, synchronously on the service thread, at recording start —
            // armLiveVisualizerIfEnabled() runs only after build() returns, and build() already
            // awaited the GL init latch, so setLiveVisualizer's post is delivered (not dropped) to
            // a live GL thread. This is a one-shot line under tag "ScreenRecordingService"; if a
            // logcat session attaches (or uses -t) after recording is already running, it can miss
            // this line while still catching the PERIODIC "Live visualizer draw is hot" warning
            // (tag "GLWatermarkRenderer"). Seeing that warning is itself proof the arm succeeded —
            // the hot-draw self-check only runs when the visualizer source is armed and enabled.
            FLog.i(TAG, "Live visualizer armed: style=" + style.id);
        } catch (Exception e) {
            FLog.w(TAG, "Failed to arm live visualizer — continuing without it", e);
        }
    }

    /**
     * Points the webcam pipeline builder at a sibling output file next to the
     * screen recording. Internal storage: {@code <base>_webcam.mp4}. SAF: a
     * sibling DocumentFile in the same directory. Returns false on failure.
     */
    private boolean configureWebcamOutput(WebcamEncoderPipeline.Builder builder) {
        webcamOutputFile = null;
        webcamOutputUri = null;
        try {
            if (outputFile != null) {
                String base = outputFile.getAbsolutePath();
                String webcamPath = base.substring(0, base.lastIndexOf('.')) + "_webcam.mp4";
                webcamOutputFile = new File(webcamPath);
                builder.setOutputFile(webcamPath);
                return true;
            }
            // SAF mode: create a sibling <base>_webcam.mp4 in the Screen category dir.
            String customUriString = sharedPreferencesManager.getCustomStorageUri();
            androidx.documentfile.provider.DocumentFile dir =
                    com.fadcam.utils.RecordingStoragePaths.getSafCategoryDir(
                            this, customUriString,
                            com.fadcam.utils.RecordingStoragePaths.Category.SCREEN, true);
            if (dir == null) {
                return false;
            }
            String screenName = safRecordingUri != null
                    ? new java.io.File(safRecordingUri.getPath()).getName()
                    : (RecordingStoragePaths.JoyKind.SCREEN.label + " webcam");
            boolean joy = com.fadcam.utils.RecordingStoragePaths.isJoyFolder(this, customUriString)
                    || com.fadcam.utils.RecordingStoragePaths.JoyKind.ofName(screenName) != null;
            String webcamName = com.fadcam.fadrec.encoding.WebcamSegments.siblingName(
                    screenName.lastIndexOf('.') > 0 ? screenName
                            : screenName + "." + Constants.RECORDING_FILE_EXTENSION, joy);
            androidx.documentfile.provider.DocumentFile f =
                    dir.createFile("video/" + Constants.RECORDING_FILE_EXTENSION, webcamName);
            if (f == null) {
                return false;
            }
            webcamOutputUri = f.getUri();
            webcamPfd = getContentResolver().openFileDescriptor(webcamOutputUri, "w");
            if (webcamPfd == null) {
                return false;
            }
            builder.setOutputFileDescriptor(webcamPfd.getFileDescriptor());
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "Failed to configure webcam output", e);
            return false;
        }
    }

    /**
     * The screen file just moved on to a new part: the webcam file does too (SHELL-54), named after
     * it, in the same folder ({@code folder} inside the app, or {@code tree} in a chosen folder).
     * A failure leaves the webcam file where it is: one longer part is better than none.
     */
    private void rollWebcamSegment(@androidx.annotation.Nullable String screenName,
            @androidx.annotation.Nullable File folder,
            @androidx.annotation.Nullable androidx.documentfile.provider.DocumentFile tree) {
        WebcamEncoderPipeline pipeline;
        synchronized (webcamLock) {
            pipeline = webcamPipeline;
        }
        if (pipeline == null || screenName == null) return;
        try {
            if (folder != null) {
                String name = com.fadcam.fadrec.encoding.WebcamSegments.siblingName(screenName, com.fadcam.utils.RecordingStoragePaths.JoyKind.ofName(screenName) != null);
                pipeline.rollToNext(new File(folder, name).getAbsolutePath(), null, null);
                return;
            }
            if (tree == null) return;
            boolean joy = com.fadcam.utils.RecordingStoragePaths.isJoyFolder(this,
                    sharedPreferencesManager.getCustomStorageUri()) || com.fadcam.utils.RecordingStoragePaths.JoyKind.ofName(screenName) != null;
            androidx.documentfile.provider.DocumentFile f = tree.createFile(
                    "video/" + Constants.RECORDING_FILE_EXTENSION,
                    com.fadcam.fadrec.encoding.WebcamSegments.siblingName(screenName, joy));
            if (f == null) return;
            final android.os.ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(f.getUri(), "w");
            if (pfd == null) return;
            pipeline.rollToNext(null, pfd.getFileDescriptor(), () -> {
                try {
                    pfd.close();
                } catch (IOException ignore) {
                }
            });
        } catch (Exception e) {
            FLog.e(TAG, "Could not start the next webcam part; the current one carries on", e);
        }
    }

    /** Stops + finalizes the webcam pipeline and detaches from the overlay. Idempotent. */
    private void stopDualStreamWebcam() {
        WebcamEncoderPipeline pipeline;
        synchronized (webcamLock) {
            pipeline = webcamPipeline;
            webcamPipeline = null;
        }
        if (pipeline == null) {
            // Still clear any dangling listener/pfd if the pipeline never fully started.
            FloatingWebcamService.setOverlayLifecycleListener(null);
            webcamOverlayListener = null;
            closeWebcamPfd();
            return;
        }
        try {
            if (recordingPipeline != null) {
                recordingPipeline.setAudioTap(null);
            }
        } catch (Exception ignore) {
        }
        try {
            FloatingWebcamService.detachRecordingSurface();
        } catch (Exception ignore) {
        }
        FloatingWebcamService.setOverlayLifecycleListener(null);
        webcamOverlayListener = null;
        try {
            pipeline.stopRecording();
        } catch (Exception e) {
            FLog.w(TAG, "Error stopping webcam pipeline", e);
        }
        closeWebcamPfd();
        if (!pipeline.hasPictures()) removeEmptyWebcamFile();
        FLog.i(TAG, "Dual-stream webcam recording finalized");
    }

    /** CAP-webcamdies: only for a webcam film that never got one picture; it never moved on to a second file either. */
    private void removeEmptyWebcamFile() {
        File file = webcamOutputFile;
        android.net.Uri uri = webcamOutputUri;
        webcamOutputFile = null;
        webcamOutputUri = null;
        try {
            if (file != null && file.exists() && !file.delete()) FLog.w(TAG, "The webcam's empty file stays");
            if (uri != null) {
                androidx.documentfile.provider.DocumentFile d = androidx.documentfile.provider.DocumentFile.fromSingleUri(this, uri);
                if (d != null && d.exists()) d.delete();
            }
        } catch (RuntimeException e) {
            FLog.w(TAG, "The webcam's empty file stays", e);
        }
    }

    private void closeWebcamPfd() {
        if (webcamPfd != null) {
            com.fadcam.media.FileLine.closeWhenWritten(webcamPfd);
            webcamPfd = null;
        }
    }

    /**
     * Handles stop recording request.
     */
    private void handleStopRecording() {
        FLog.d(TAG, "handleStopRecording: Stopping screen recording");
        
        if (recordingState == ScreenRecordingState.NONE) {
            FLog.w(TAG, "No recording in progress");
            return;
        }
        
        if (recordingState == ScreenRecordingState.STOPPING) return;

        recordingState = ScreenRecordingState.STOPPING;
        updateNotification();       // the last pictures may take a moment; the widget goes on showing Stop until the film is closed

        Handler h = backgroundHandler;
        if (h != null) h.post(this::stopScreenRecording);
    }

    /**
     * Stops the screen recording and releases resources.
     */
    private void stopScreenRecording() {
        // Android ending the service also ends the capture, so two threads can come here at once; both finishing one file
        // froze the app until Android killed it.
        if (!finishing.compareAndSet(false, true)) return;
        FLog.d(TAG, "stopScreenRecording: Finalizing recording");
        roomWatch.cancel();
        filmWatch.cancel();
        phoneCare.stop();
        begunAgain = false;
        final com.fadcam.services.ClosingFilm film = new com.fadcam.services.ClosingFilm(this, emptyTake);
        if (recordingStartTime > 0) emptyTake.ended(this, (pauseStartTime > 0 ? pauseStartTime : SystemClock.elapsedRealtime()) - recordingStartTime);
        
        try {
            // Finalize the raw-webcam file first so its final drain still sees a
            // live audio tap / shared clock before the screen pipeline tears down.
            stopDualStreamWebcam();

            // "Stay ready": the capture is set aside before the take is finished, which would close it
            if (recordingPipeline != null && !projectionGone && MediaProjectionHelper.stayReady(this)) {
                restingDisplay = recordingPipeline.giveUpDisplay();
            }

            // Stop recording pipeline
            if (recordingPipeline != null) {
                try {
                    recordingPipeline.stopRecording();
                    FLog.d(TAG, "Recording pipeline stopped");
                } catch (RuntimeException e) {
                    FLog.w(TAG, "Pipeline stop failed: " + e.getMessage());
                }
            }
            
            // Cleanup resources
            cleanupPipeline();
            if (emptyTake.removeIfEmpty(this)) {        // no film got in: nothing is called saved
                outputFile = null;
                safRecordingUri = null;
            }
            forceNoAudioForThisStart = false;
            enableAudioForSession = false;
            previewOnlyActive = false;

            // Persist state on background thread before any UI callbacks.
            sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());
            
            // Calculate duration
            long duration = SystemClock.elapsedRealtime() - recordingStartTime;
            FLog.i(TAG, String.format("Recording stopped. Duration: %.1f seconds", duration / 1000.0));

            // Update UI on main thread
            mainHandler.post(() -> {
                // Release WakeLock
                releaseWakeLock();
                
                // Broadcast recording stopped (sends STOPPING state)
                broadcastRecordingStopped();

                // Save state
                sharedPreferencesManager.setScreenRecordingInProgress(false);
                recordingState = ScreenRecordingState.NONE;
                sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());

                // CRITICAL: Broadcast the NONE state so AnnotationService can update
                // its in-memory recordingState from STOPPING to NONE.
                // Without this, the overlay recording button stays stuck on STOPPING
                // and never allows a new recording to start.
                handleQueryRecordingState();
                
                // Clear recording start time
                sharedPreferencesManager.sharedPreferences.edit()
                    .remove("screen_recording_start_time")
                    .apply();

                // Show completion notification and broadcast (for both internal and SAF storage)
                boolean recordingSuccessful = (outputFile != null && outputFile.exists()) || (safRecordingUri != null);

                if (recordingSuccessful) {
                    // Broadcast recording complete for RecordsFragment to refresh
                    try {
                        Intent recordingCompleteIntent = new Intent(Constants.ACTION_RECORDING_COMPLETE);
                        if (outputFile != null) {
                            recordingCompleteIntent.putExtra("videoPath", outputFile.getAbsolutePath());
                        } else if (safRecordingUri != null) {
                            recordingCompleteIntent.putExtra("videoUri", safRecordingUri.toString());
                        }
                        sendBroadcast(recordingCompleteIntent.setPackage(getPackageName()));
                        FLog.d(TAG, "Broadcasted ACTION_RECORDING_COMPLETE for list refresh");
                    } catch (Exception e) {
                        FLog.e(TAG, "Error broadcasting recording complete", e);
                    }

                    // Show completion notification with action to view recording
                    // For SAF mode, pass null (notification still opens Records tab)
                    final File saved = outputFile;
                    final String link = outputFile != null ? outputFile.getAbsolutePath() : safRecordingUri.toString();
                    film.closed(true, () -> {
                        showCompletionNotification(saved);
                        // LIB-x1/x2: the Library shows it at once, and an open screen of the app gets Watch /
                        // Show in Library.
                        com.fadcam.ui.library.LibraryArrivals.recorded(OldScreenWork.this, link, getString(R.string.library_recording_saved));
                    });
                } else {
                    film.nothing();
                }

                // Clear SAF URI
                safRecordingUri = null;
                if (restingDisplay != null && !projectionGone) {
                    beginReady();
                    return;
                }
                forgetReady();
                releaseProjectionIfIdle();

                // Stop service
                stopForeground(Service.STOP_FOREGROUND_REMOVE);
                stopSelf();
            });
            
        } catch (Exception e) {
            FLog.e(TAG, "Error stopping screen recording", e);
            film.closed(false, null);
            sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.NONE.name());
            recordingState = ScreenRecordingState.NONE;
            releaseProjectionIfIdle();
            mainHandler.post(() -> stopSelf());
        }
    }

    /**
     * Handles pause recording request.
     */
    private void handlePauseRecording() {
        FLog.d(TAG, "handlePauseRecording: Pausing screen recording");
        
        if (recordingState != ScreenRecordingState.IN_PROGRESS) {
            FLog.w(TAG, "Cannot pause: not in progress");
            return;
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                if (recordingPipeline != null) {
                    recordingPipeline.pauseRecording();
                }
                recordingState = ScreenRecordingState.PAUSED;
                sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.PAUSED.name());
                
                // Record when pause started
                pauseStartTime = SystemClock.elapsedRealtime();
                FLog.d(TAG, "Pause started at: " + pauseStartTime);
                
                // Update notification
                updateNotification();
                
                // Broadcast paused
                broadcastRecordingPaused();
                
                FLog.i(TAG, "Screen recording paused");
            } catch (Exception e) {
                FLog.e(TAG, "Error pausing recording", e);
            }
        } else {
            FLog.w(TAG, "Pause not supported on Android < N");
        }
    }

    /**
     * Handles resume recording request.
     */
    private void handleResumeRecording() {
        FLog.d(TAG, "handleResumeRecording: Resuming screen recording");
        
        if (recordingState != ScreenRecordingState.PAUSED) {
            FLog.w(TAG, "Cannot resume: not paused");
            return;
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                if (recordingPipeline != null) {
                    recordingPipeline.resumeRecording();
                }
                recordingState = ScreenRecordingState.IN_PROGRESS;
                sharedPreferencesManager.setScreenRecordingState(ScreenRecordingState.IN_PROGRESS.name());
                
                // Calculate pause duration and adjust start time
                if (pauseStartTime > 0) {
                    long pauseDuration = SystemClock.elapsedRealtime() - pauseStartTime;
                    totalPausedTime += pauseDuration;
                    
                    // Adjust the recording start time to skip the paused duration
                    recordingStartTime += pauseDuration;
                    
                    // Update SharedPreferences with adjusted start time
                    sharedPreferencesManager.sharedPreferences
                        .edit()
                        .putLong("screen_recording_start_time", recordingStartTime)
                        .apply();
                    
                    FLog.d(TAG, "Pause duration: " + pauseDuration + "ms, total paused: " + totalPausedTime + "ms");
                    FLog.d(TAG, "Adjusted start time to: " + recordingStartTime);
                    
                    pauseStartTime = 0; // Reset
                }
                
                // Update notification
                updateNotification();
                
                // Broadcast resumed
                broadcastRecordingResumed();
                
                FLog.i(TAG, "Screen recording resumed");
            } catch (Exception e) {
                FLog.e(TAG, "Error resuming recording", e);
            }
        }
    }

    /**
     * Creates output file with FadRec prefix.
     * Supports both internal storage and custom storage location (SAF).
     * For custom storage, sets safRecordingPfd instead of returning a File.
     * @return File object for internal storage, or null for SAF mode (check safRecordingPfd)
     */
    @Nullable
    private File createOutputFile() {
        try {
            // "Screen recording 2026-10-13 14.32.mp4" everywhere (FR2-b; FadRec_ names are only read now).
            String baseFilename = RecordingStoragePaths.recordingName(this, null,
                    RecordingStoragePaths.JoyKind.SCREEN, 0, "." + Constants.RECORDING_FILE_EXTENSION);
            
            String storageMode = sharedPreferencesManager.getStorageMode();
            
            // Check if custom storage mode is selected
            if (SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(storageMode)) {
                String customUriString = sharedPreferencesManager.getCustomStorageUri();
                if (customUriString == null) {
                    FLog.e(TAG, "Custom storage selected but URI is null, falling back to internal");
                    // Fall through to internal storage
                } else {
                    androidx.documentfile.provider.DocumentFile pickedDir =
                        RecordingStoragePaths.getSafCategoryDir(
                            this,
                            customUriString,
                            RecordingStoragePaths.Category.SCREEN,
                            true
                        );
                    
                    if (pickedDir == null || !pickedDir.canWrite()) {
                        FLog.e(TAG, "Cannot write to custom directory, falling back to internal");
                        JoyToast.warn(this, getString(R.string.record_folder_unreachable_kept_inside), Toast.LENGTH_LONG).show();
                        // Fall through to internal storage
                    } else {
                        // Create file in custom location using SAF
                        // (in the Joy Creator folder it gets a readable name: "Screen recording 2026-10-13 14.32.mp4")
                        String joyName = RecordingStoragePaths.recordingName(this, customUriString,
                                RecordingStoragePaths.JoyKind.SCREEN, 0, "." + Constants.RECORDING_FILE_EXTENSION);
                        androidx.documentfile.provider.DocumentFile videoFile =
                            pickedDir.createFile("video/" + Constants.RECORDING_FILE_EXTENSION, joyName);
                        
                        if (videoFile == null) {
                            FLog.e(TAG, "Failed to create SAF file");
                            JoyToast.error(this, getString(R.string.screen_rec_failed_create_custom), Toast.LENGTH_LONG).show();
                            // Fall through to internal storage
                        } else {
                            // Open ParcelFileDescriptor for the SAF file
                            safRecordingPfd = getContentResolver().openFileDescriptor(videoFile.getUri(), "rw");   // rw: see TurnedScreen
                            if (safRecordingPfd == null) {
                                FLog.e(TAG, "Failed to open ParcelFileDescriptor for SAF URI");
                                JoyToast.error(this, getString(R.string.toast_failed_open_file), Toast.LENGTH_LONG).show();
                                // Fall through to internal storage
                            } else {
                                // Store SAF URI for completion notification/broadcasting
                                safRecordingUri = videoFile.getUri();
                                FLog.d(TAG, "SAF output file created: " + safRecordingUri);
                                // Return null to indicate SAF mode (use safRecordingPfd instead)
                                return null;
                            }
                        }
                    }
                }
            }
            
            // Internal storage (default or fallback)
            File videoDir = RecordingStoragePaths.getInternalCategoryDir(
                this,
                RecordingStoragePaths.Category.SCREEN,
                true
            );
            if (videoDir == null) {
                FLog.e(TAG, "Cannot create Screen directory in recording root");
                JoyToast.error(this, getString(R.string.screen_rec_dir_error), Toast.LENGTH_LONG).show();
                return null;
            }
            
            File file = com.fadcam.ui.faditor.export.ExportNames.freeFile(videoDir, baseFilename);
            FLog.d(TAG, "Output file (internal): " + file.getAbsolutePath());
            return file;
        } catch (Exception e) {
            FLog.e(TAG, "Error creating output file", e);
            return null;
        }
    }

    /**
     * Creates notification channel for screen recording.
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.screen_recording_title),
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(getString(R.string.screen_recording_title));
            channel.setShowBadge(false);
            
            NotificationManager notificationManager = getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
                FLog.d(TAG, "Notification channel created");
            }
        }
    }

    /**
     * Creates notification for foreground service.
     */
    private Notification createNotification() {
        // Create intent to open app
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent, 
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        
        // Create stop action
        Intent stopIntent = new Intent(this, ScreenRecordingService.class);
        stopIntent.setAction(Constants.INTENT_ACTION_STOP_SCREEN_RECORDING);
        PendingIntent stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, 
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        
        // Build notification
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.screen_recording_notif_title))
            .setContentText(getNotificationText())
            .setSmallIcon(R.drawable.screen_recorder)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(R.drawable.ic_notification_stop, getString(R.string.notification_action_stop), stopPendingIntent);
        
        boolean films = recordingState == ScreenRecordingState.IN_PROGRESS && recordingStartTime > 0;
        builder.setShowWhen(films).setUsesChronometer(films);
        if (films) builder.setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - recordingStartTime));

        // Add pause/resume action if supported
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (recordingState == ScreenRecordingState.PAUSED) {
                Intent resumeIntent = new Intent(this, ScreenRecordingService.class);
                resumeIntent.setAction(Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING);
                PendingIntent resumePendingIntent = PendingIntent.getService(
                    this, 1, resumeIntent, 
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
                );
                builder.addAction(R.drawable.ic_notification_play, "Resume", resumePendingIntent);
            } else if (recordingState == ScreenRecordingState.IN_PROGRESS) {
                Intent pauseIntent = new Intent(this, ScreenRecordingService.class);
                pauseIntent.setAction(Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING);
                PendingIntent pausePendingIntent = PendingIntent.getService(
                    this, 1, pauseIntent, 
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
                );
                builder.addAction(R.drawable.ic_notification_pause, "Pause", pausePendingIntent);
            }
        }
        
        return builder.build();
    }
    
    /**
     * Shows completion notification after recording is saved.
     * Notification opens the app to Records tab when clicked.
     */
    private void showCompletionNotification(File videoFile) {
        NotificationManager notificationManager = 
            (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        
        if (notificationManager == null) {
            FLog.e(TAG, "NotificationManager is null, cannot show completion notification");
            return;
        }
        
        // Create intent to open MainActivity with Records tab selected
        Intent openAppIntent = new Intent(this, MainActivity.class);
        openAppIntent.setAction(Intent.ACTION_MAIN);
        openAppIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        openAppIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        // Add extra to navigate to Records tab (index 1: Home=0, Records=1, Remote=2, etc.)
        openAppIntent.putExtra("navigate_to_tab", 1);
        
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 
            0, 
            openAppIntent, 
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        
        // Build completion notification
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.screen_recording_saved))
            .setContentText(getString(R.string.screen_recording_tap_to_view))
            .setSmallIcon(R.drawable.screen_recorder)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)  // Dismiss when clicked
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS);
        
        // Show notification with unique ID (not the ongoing recording notification ID)
        notificationManager.notify(NOTIFICATION_ID + 1, builder.build());
        FLog.d(TAG, "Completion notification shown");
    }

    /** While it films Android counts the time in the notification's head. That clock cannot stand still, so a pause has it here. */
    private String getNotificationText() {
        if (recordingState == ScreenRecordingState.STOPPING) return getString(R.string.sound_still_saving);
        if (recordingState != ScreenRecordingState.PAUSED) return getString(R.string.notification_video_recording_progress_description);
        return getString(R.string.livestrip_recording_paused,
                android.text.format.DateUtils.formatElapsedTime((pauseStartTime - recordingStartTime) / 1000));
    }

    /**
     * Sends the notification anew: when the take begins to pause or goes on, never while it films. Sent under a finger it loses the
     * press (CAP-lostpress).
     */
    private void updateNotification() {
        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, createNotification());
        }
    }

    /**
     * Acquires WakeLock to keep device awake during recording.
     */
    private void acquireWakeLock() {
        if (recordingWakeLock == null || !recordingWakeLock.isHeld()) {
            PowerManager powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (powerManager != null) {
                recordingWakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "FadCam:ScreenRecordingWakeLock"
                );
                recordingWakeLock.acquire();      // let go of when the take ends, however long it is
                FLog.d(TAG, "WakeLock acquired");
            }
        }
    }

    /**
     * Releases WakeLock.
     */
    private void releaseWakeLock() {
        if (recordingWakeLock != null && recordingWakeLock.isHeld()) {
            recordingWakeLock.release();
            recordingWakeLock = null;
            FLog.d(TAG, "WakeLock released");
        }
    }

    // Broadcast methods (using LocalBroadcastManager for guaranteed delivery on Android 12+)
    
    private void broadcastRecordingStarted() {
        Intent intent = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED);
        intent.putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, recordingStartTime);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        handleQueryRecordingState();
    }

    private void broadcastRecordingStopped() {
        Intent intent = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        handleQueryRecordingState();
    }

    private void broadcastRecordingPaused() {
        Intent intent = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        handleQueryRecordingState();
    }

    private void broadcastRecordingResumed() {
        Intent intent = new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        handleQueryRecordingState();
    }

    private void onDestroy() {
        FLog.d(TAG, "onDestroy: Cleaning up");
        projectionGone = true;      // a take that ends now has no service left to stay ready in
        
        // Stop recording if still in progress
        ScreenFilm film = recordingPipeline;
        if (film != null) film.hurry();     // the main thread waits here
        if (recordingState != ScreenRecordingState.NONE) {
            stopScreenRecording();
        }
        
        // Release resources
        releaseWakeLock();
        releasePreviewOnlyVirtualDisplay();
        forgetReady();
        if (displayToGoOnWith != null) displayToGoOnWith.release();
        displayToGoOnWith = null;
        releaseProjectionIfIdle();

        // Quit background thread
        if (backgroundThread != null) {
            backgroundThread.quitSafely();
            try {
                backgroundThread.join();
            } catch (InterruptedException e) {
                FLog.e(TAG, "Error joining background thread", e);
            }
            backgroundThread = null;
            backgroundHandler = null;
        }
        
        FLog.d(TAG, "ScreenRecordingService destroyed");
    }
}

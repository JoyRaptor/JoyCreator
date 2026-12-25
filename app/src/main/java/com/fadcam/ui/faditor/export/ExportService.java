package com.fadcam.ui.faditor.export;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.playback.FragmentedMp4Remuxer;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground service that runs video export OUT OF PROCESS (manifest
 * {@code android:process=":export"}) so it survives not just Activity
 * destruction but a full editor-process crash/kill — and, symmetrically, an
 * exporter OOM/codec crash can never take the editor down. The exporter also
 * gets its OWN heap, which is the real fix for big-project exports dying on
 * memory pressure next to the preview player.
 *
 * <p>The Activity serializes an edit-immune project snapshot to a file and
 * passes its path in the start intent ({@link #EXTRA_PROJECT_SNAPSHOT_PATH});
 * progress/completion flow back as package-scoped global broadcasts (the
 * pre-OOP LocalBroadcastManager and bound-Binder channels are in-process-only
 * and are gone). Cancel = start intent with {@link #ACTION_CANCEL_EXPORT}.</p>
 */
public class ExportService extends Service {

    private static final String TAG = "ExportService";
    private static final String CHANNEL_ID = "faditor_export_channel";
    /** Ongoing foreground-progress notification. Its presence == an export is running
     *  ({@link #isRunning}); completion/error re-post under {@link #NOTIFICATION_ID_DONE}. */
    private static final int NOTIFICATION_ID = 3001;
    private static final int NOTIFICATION_ID_DONE = 3002;

    /** Action to start an export. */
    public static final String ACTION_START_EXPORT = "com.fadcam.EXPORT_START";
    /** Action to cancel an export. */
    public static final String ACTION_CANCEL_EXPORT = "com.fadcam.EXPORT_CANCEL";
    
    // ── Broadcast actions for UI updates ──────────────────────────────
    public static final String ACTION_EXPORT_STARTED = "com.fadcam.EXPORT_STARTED";
    public static final String ACTION_EXPORT_PROGRESS = "com.fadcam.EXPORT_PROGRESS";
    public static final String ACTION_EXPORT_COMPLETED = "com.fadcam.EXPORT_COMPLETED";
    public static final String ACTION_EXPORT_ERROR = "com.fadcam.EXPORT_ERROR";
    public static final String ACTION_EXPORT_CANCELLED = "com.fadcam.EXPORT_CANCELLED";
    /** FIX-6: the muxer finished; the finalize phase (loudness/SAF) is running. */
    public static final String ACTION_EXPORT_FINALIZING = "com.fadcam.EXPORT_FINALIZING";
    /**
     * An export was asked for while another runs: it waits and starts on its own when the
     * running one ends (JoyRaptor, 2026-09-24: pressing export mid-export should "Queue
     * export"). Carries {@link #EXTRA_QUEUE_SIZE}. Cancel stops the running export AND the queue.
     */
    public static final String ACTION_EXPORT_QUEUED = "com.fadcam.EXPORT_QUEUED";
    public static final String EXTRA_QUEUE_SIZE = "queue_size";

    public static final String EXTRA_OUTPUT_PATH = "output_path";
    public static final String EXTRA_PROGRESS = "progress";
    /** Chunked export phase label ("Part 2 of 6", "Sound", "Joining"). */
    public static final String EXTRA_PHASE = "export_phase";
    /** FIX-6: approximate composition item (see ExportListener), -1 unknown. */
    public static final String EXTRA_PROGRESS_ITEM = "progress_item";
    public static final String EXTRA_PROGRESS_ITEMS = "progress_items";
    /** FIX-6: exact staging bytes written, -1 unknown. */
    public static final String EXTRA_PROGRESS_BYTES = "progress_bytes";
    /** FIX-6: pace-measured remaining ms, -1 unknown. */
    public static final String EXTRA_PROGRESS_ETA_MS = "progress_eta_ms";
    /** Boolean on COMPLETED: the copy into the chosen folder failed; the file is in the app's exports folder. */
    public static final String EXTRA_COPY_TO_FOLDER_FAILED = "copy_to_folder_failed";
    /** STU-8i: what this export left out or drew simply, as {@link ExportNotes#write} (absent = nothing). */
    public static final String EXTRA_EXPORT_NOTES = "export_notes";
    public static final String EXTRA_ERROR_MESSAGE = "error_message";
    public static final String EXTRA_ERROR_CLASS = "error_class";
    /** Path of the serialized project snapshot the Activity wrote for this export job. */
    public static final String EXTRA_PROJECT_SNAPSHOT_PATH = "project_snapshot_path";
    public static final String EXTRA_DEBUG_LANE_COMPOSITOR = "debug_lane_compositor";
    /**
     * Honour the project's layer order. Despite the historical name it ships in release (STU-7 S4):
     * the editor sends it on every export, and the C4 capture tool sends false for its legacy runs.
     */
    public static final String EXTRA_DEBUG_PROJECT_LANE_ORDER = "debug_project_lane_order";
    public static final String EXTRA_DEBUG_LANE_SAMPLE_US = "debug_lane_sample_us";
    /** Boolean (timing runs): write to the temporary folder and copy after, the route before STU-5e. */
    public static final String EXTRA_DEBUG_COPY_AFTER = "debug_copy_after";
    /** String "rate,priority" (STU-5e timing runs): the video encoder's speed hints; "x" leaves one unset. */
    public static final String EXTRA_DEBUG_ENC_PERF = "debug_enc_perf";
    /** String "on"/"off" (STU-5e timing runs): ask the video decoders for an operating rate; absent = the default. */
    public static final String EXTRA_DEBUG_DEC_RATE = "debug_dec_rate";
    /** Optional extension-free output basename for this export job. */
    public static final String EXTRA_OUTPUT_FILE_NAME = "output_file_name";
    /** Boolean: export only the composed audio mix to an {@code .m4a} (no video track). */
    public static final String EXTRA_AUDIO_ONLY = "audio_only";
    /** With {@link #EXTRA_AUDIO_ONLY}: which file the sound is sent as ({@link SoundFile#id}). */
    public static final String EXTRA_SOUND_FILE = "sound_file";
    /** SPEC_C: boolean — export a single frame as an image instead of a video. */
    public static final String EXTRA_SINGLE_FRAME = "single_frame";
    /** SPEC_C: long — the frame's editor-timeline time in ms (with EXTRA_SINGLE_FRAME). */
    public static final String EXTRA_FRAME_TIME_MS = "frame_time_ms";
    /** SPEC_C: boolean — the frame format, true=JPG false=PNG (default). */
    public static final String EXTRA_FRAME_JPEG = "frame_jpeg";
    /**
     * RANGE EXPORT (2026-09-24): longs, editor-timeline ms. When both are present (end > start)
     * the video export covers only [start, end); see ExportManager#exportRange.
     */
    public static final String EXTRA_RANGE_START_MS = "range_start_ms";
    public static final String EXTRA_RANGE_END_MS = "range_end_ms";
    /**
     * W1-P020 stems: String, which part of the mix this audio-only job keeps (a sound lane's id,
     * or {@link StemPlan#FILM}); long, the whole-timeline length every stem is padded to.
     */
    public static final String EXTRA_STEM_KEY = "stem_key";
    public static final String EXTRA_STEM_LENGTH_MS = "stem_length_ms";

    /**
     * Cross-process "is an export running?" truth: the ongoing foreground-progress
     * notification (id {@link #NOTIFICATION_ID}) exists exactly while an export runs
     * (completion/error re-post under a different id). Works from any process — the
     * editor can't share memory with the {@code :export} process.
     */
    public static boolean isRunning(@NonNull Context context) {
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            for (android.service.notification.StatusBarNotification sbn
                    : nm.getActiveNotifications()) {
                if (sbn.getId() == NOTIFICATION_ID) return true;
            }
        } catch (Exception e) {
            FLog.w(TAG, "isRunning notification check failed", e);
        }
        return false;
    }

    // ── Instance fields ──────────────────────────────────────────────

    @Nullable
    private ExportManager exportManager;
    @Nullable
    private NotificationManager notificationManager;
    private boolean isExporting = false;
    /** The "Preparing" stretch (remux, bakes, probe) before the manager takes over. */
    private volatile boolean preparing = false;
    /**
     * Counts export starts and cancels. Work still in flight from an earlier count (the warm
     * phase) checks it and stands down, so a cancelled export can never start afterwards.
     */
    private volatile int exportGeneration = 0;

    /** An export waiting for the running one; its snapshot is already read (edit-immune). */
    private static final class QueuedExport {
        final FaditorProject project;
        final boolean audioOnly;
        @Nullable final String loudnessTargetName;
        @Nullable final Long frameTimeMs;
        final boolean frameJpeg;
        @Nullable final long[] range;
        final boolean debugLaneCompositor;
        final boolean debugProjectLaneOrder;
        @Nullable final long[] debugLaneSampleUs;
        /** The MusicScape looks its project copy brought. */
        @NonNull java.util.Map<String, String> looks = java.util.Collections.emptyMap();
        /** The project copy it was read from: its name on the {@link ExportCarryOn} list. */
        @Nullable final String snapshotPath;

        QueuedExport(@NonNull FaditorProject project, boolean audioOnly,
                     @Nullable String loudnessTargetName, @Nullable Long frameTimeMs,
                     boolean frameJpeg, @Nullable long[] range, boolean debugLaneCompositor, boolean debugProjectLaneOrder,
                     @Nullable long[] debugLaneSampleUs, @Nullable String snapshotPath) {
            this.snapshotPath = snapshotPath;
            this.project = project;
            this.audioOnly = audioOnly;
            this.loudnessTargetName = loudnessTargetName;
            this.frameTimeMs = frameTimeMs;
            this.frameJpeg = frameJpeg;
            this.range = range;
            this.debugLaneCompositor = debugLaneCompositor;
            this.debugProjectLaneOrder = debugProjectLaneOrder;
            this.debugLaneSampleUs = debugLaneSampleUs;
        }
    }

    private final java.util.ArrayDeque<QueuedExport> queue = new java.util.ArrayDeque<>();

    /**
     * Set the moment an export completes, fails or is cancelled. Progress and phase callbacks
     * can still arrive after that (a queued poll, the chunk driver's adapter); each of them
     * re-posted the "running" notification (id {@link #NOTIFICATION_ID}), and {@link #isRunning}
     * reads that notification — so a failed export (2026-09-23, sound pass ENOENT) left a zombie
     * "88%" that told the editor an export was still going and hid the failure from the user.
     */
    private volatile boolean terminal = false;
    /** C1 (bug hunt 11-15): the muxer is done and the file is being finished (loudness, copy). */
    private volatile boolean finalizing = false;
    /** E9: the project the running (or last) export belongs to, for the notice's tap. */
    @Nullable private volatile String runningProjectId;
    /** The project copy of the running (or last) export. */
    @Nullable private volatile String runningSnapshot;
    /** The film was made by a room and its project is saved nowhere: its notices lead to the room and the Library, never to Studio. */
    private volatile boolean roomFilm;

    /**
     * Keeps the CPU running while an export is in flight. A foreground service keeps the
     * PROCESS alive but does not stop the phone suspending: measured on JoyRaptor's Note 20
     * (2026-09-23), a busy process with the screen off was asleep 30-45% of the wall clock and
     * ran at half speed, back to 100% the instant the screen woke. Every long export that
     * "flew, then crawled" crawled from the moment the screen timed out (5 min on that phone).
     * Released in onDestroy, which every terminal path (done, error, cancel) reaches through
     * stopSelf; the timeout is only a backstop so a wedged export can never drain the battery.
     */
    @Nullable private android.os.PowerManager.WakeLock exportWakeLock;
    private static final long EXPORT_WAKELOCK_MAX_MS = 8L * 60L * 60L * 1000L;

    private void acquireExportWakeLock() {
        try {
            if (exportWakeLock == null) {
                android.os.PowerManager pm =
                        (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm == null) return;
                exportWakeLock = pm.newWakeLock(
                        android.os.PowerManager.PARTIAL_WAKE_LOCK, "JoyCreator:export");
                exportWakeLock.setReferenceCounted(false);
            }
            exportWakeLock.acquire(EXPORT_WAKELOCK_MAX_MS);
            FLog.d(TAG, "Export wake lock held");
        } catch (Exception e) {
            FLog.w(TAG, "Export wake lock unavailable — export will slow if the screen turns off", e);
        }
    }

    private void releaseExportWakeLock() {
        try {
            if (exportWakeLock != null && exportWakeLock.isHeld()) {
                exportWakeLock.release();
                FLog.d(TAG, "Export wake lock released");
            }
        } catch (Exception ignored) { }
    }
    /**
     * FIX-2: phase label overriding the notification text while set (e.g. the cache-warm
     * phase, which remuxes GB-scale files for minutes). Cleared when the real export starts.
     */
    @Nullable
    private String progressTextOverride = null;
    /** Single-thread executor used to warm the fMP4 remux cache off the main thread. */
    @Nullable
    private ExecutorService remuxExecutor;

    /** Package-scoped global broadcast — crosses the process boundary, never leaves the app. */
    private void sendExportBroadcast(@NonNull Intent broadcast) {
        broadcast.setPackage(getPackageName());
        sendBroadcast(broadcast);
    }

    /**
     * FIX-7: terminal-result ledger for the editor's onResume. Broadcasts are missed
     * whenever the editor is dead; the :export process is usually dead by the time the
     * user returns, so the result must outlive both in shared prefs. The editor shows
     * it once (consumed marker) and clears it.
     */
    private void recordTerminalResult(@NonNull String status, @Nullable String outputPath,
                                      @Nullable String errorMessage,
                                      @Nullable String errorClass) {
        ExportSpace.letGo(getFilesDir());   // room to write this down on a full phone
        try {
            getSharedPreferences("faditor_export", MODE_PRIVATE).edit()
                    .putString("last_export_status", status)
                    .putString("last_export_path", outputPath)
                    .putString("last_export_error", errorMessage)
                    .putString("last_export_error_class", errorClass)
                    .putLong("last_export_time", System.currentTimeMillis())
                    .putLong("last_export_consumed", 0L)
                    .apply();
        } catch (Exception e) {
            FLog.w(TAG, "recordTerminalResult failed", e);
        }
    }

    /** FIX-7: mark the ledger consumed (called by the editor after showing it live). */
    public static void markTerminalResultConsumed(@NonNull Context context, long resultTime) {
        try {
            android.content.SharedPreferences prefs =
                    context.getSharedPreferences("faditor_export", MODE_PRIVATE);
            if (prefs.getLong("last_export_time", 0L) == resultTime) {
                prefs.edit().putLong("last_export_consumed", resultTime).apply();
            }
        } catch (Exception ignored) {}
    }

    // ── STU-1n: an export whose process died ─────────────────────────

    /**
     * STU-1n: the ledger's "an export started" mark, set before any work so a death at any point
     * after it is caught. {@code projectId} is null on the request (the snapshot is unread yet) and
     * filled in when the export itself starts. Committed, not applied: the process this runs in is
     * the one that may die.
     */
    private void recordExportStarted(@Nullable String projectId) {
        try {
            getSharedPreferences("faditor_export", MODE_PRIVATE).edit()
                    .putLong("running_started_at", System.currentTimeMillis())
                    .putString("running_project_id", projectId)
                    .commit();
        } catch (Exception e) {
            FLog.w(TAG, "recordExportStarted failed", e);
        }
    }

    /**
     * STU-1n: is the export process still there to finish an export? Its process must be alive;
     * below Android 14 its ongoing notice must be up too (from 14 on a person may swipe that notice
     * away while the export carries on, so there the process alone decides). Callers allow
     * {@link ExportLiveness#GRACE_MS} of "no" before believing it.
     */
    public static boolean isAlive(@NonNull Context context) {
        boolean process = false;
        try {
            android.app.ActivityManager am =
                    (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            java.util.List<android.app.ActivityManager.RunningAppProcessInfo> procs =
                    am == null ? null : am.getRunningAppProcesses();
            if (procs == null) return true;   // cannot tell: never call an export dead on a guess
            String name = context.getPackageName() + ":export";
            for (android.app.ActivityManager.RunningAppProcessInfo p : procs) {
                if (name.equals(p.processName)) { process = true; break; }
            }
        } catch (Exception e) {
            FLog.w(TAG, "isAlive process check failed", e);
            return true;
        }
        if (!process) return false;
        return Build.VERSION.SDK_INT >= 34 || isRunning(context);
    }

    /**
     * The ledger, read fresh from disk: it is written by the {@code :export} process, and a plain
     * read in another process can serve a copy cached before the export started.
     */
    @SuppressWarnings("deprecation")
    @NonNull
    private static android.content.SharedPreferences freshLedger(@NonNull Context context) {
        return context.getSharedPreferences("faditor_export", Context.MODE_MULTI_PROCESS);
    }

    /** STU-1n: what the last export started really is (see {@link ExportLiveness#verdict}). */
    @NonNull
    public static ExportLiveness.Verdict lastExportVerdict(@NonNull Context context) {
        try {
            android.content.SharedPreferences prefs = freshLedger(context);
            return ExportLiveness.verdict(prefs.getLong("running_started_at", 0L),
                    prefs.getLong("last_export_time", 0L), isAlive(context));
        } catch (Exception e) {
            FLog.w(TAG, "lastExportVerdict failed", e);
            return ExportLiveness.Verdict.ENDED;
        }
    }

    /** STU-1n: the project of the export that died, or null when none died (or it is unknown). */
    @Nullable
    public static String diedExportProjectId(@NonNull Context context) {
        if (lastExportVerdict(context) != ExportLiveness.Verdict.DIED) return null;
        try {
            return freshLedger(context).getString("running_project_id", null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * STU-1n: the death has been told to the person; write it into the ledger as the export's end
     * (already seen), so no other screen tells it again.
     */
    public static void recordDiedExportSeen(@NonNull Context context) {
        ExportCarryOn.forget(context);   // the window offers Retry: it must not also start by itself
        try {
            long now = System.currentTimeMillis();
            freshLedger(context).edit()
                    .putString("last_export_status", "died")
                    .putString("last_export_path", null)
                    .putString("last_export_error", null)
                    .putString("last_export_error_class", ExportFailureCause.PROCESS_DIED_CLASS)
                    .putLong("last_export_time", now)
                    .putLong("last_export_consumed", now)
                    .commit();
        } catch (Exception e) {
            FLog.w(TAG, "recordDiedExportSeen failed", e);
        }
    }

    // ── Service lifecycle ────────────────────────────────────────────

    @Override
    public void onCreate() {
        super.onCreate();
        FLog.d(TAG, "Service created");
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createNotificationChannel();
    }

    /** STU-8j: the start request being handled was delivered again by Android (see onStartCommand). */
    private boolean startRedelivered = false;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {   // Android ended this process with an export under way, and starts it again
            if (!carryOn()) stopSelf();
            return isExporting ? START_STICKY : START_NOT_STICKY;
        }

        String action = intent.getAction();

        if (ACTION_CANCEL_EXPORT.equals(action)) {
            cancelExport();
            return START_NOT_STICKY;
        }

        if (ACTION_START_EXPORT.equals(action)) {
            // Android kills an app whose startForegroundService() is not followed by
            // startForeground() within seconds, whatever happens next (an unreadable snapshot, a
            // refusal for space). So the notification goes up first, on every start request.
            if (!isExporting) ensureForeground();
            if (!isExporting) recordExportStarted(null);   // STU-1n: a death from here on is caught
            ExportSpace.hold(getFilesDir());
            ExportCarryOn.add(this, intent);
            String loudName = intent.getStringExtra("extra_loudness_target");
            if (loudName == null) {
                loudName = getSharedPreferences("faditor_export", MODE_PRIVATE).getString("pending_loudness_target", "OFF");
            }
            boolean singleFrame = intent.getBooleanExtra(EXTRA_SINGLE_FRAME, false);
            long rangeStart = intent.getLongExtra(EXTRA_RANGE_START_MS, -1L);
            long rangeEnd = intent.getLongExtra(EXTRA_RANGE_END_MS, -1L);
            long[] range = rangeStart >= 0 && rangeEnd > rangeStart
                    ? new long[]{rangeStart, rangeEnd} : null;
            ExportManager.copyAfterForTiming = intent.getBooleanExtra(EXTRA_DEBUG_COPY_AFTER, false);
            ExportManager.encPerfForTiming = intent.getStringExtra(EXTRA_DEBUG_ENC_PERF);
            String decRate = intent.getStringExtra(EXTRA_DEBUG_DEC_RATE);
            ExportManager.decRateForTiming = decRate == null ? null : "on".equals(decRate);
            // STU-8j: Android handing the same start request again (the process died) is told apart
            // from a first start when the project file turns out to be gone.
            startRedelivered = (flags & (START_FLAG_REDELIVERY | START_FLAG_RETRY)) != 0;
            startExportInternal(intent.getStringExtra(EXTRA_PROJECT_SNAPSHOT_PATH),
                    intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false), loudName,
                    singleFrame ? intent.getLongExtra(EXTRA_FRAME_TIME_MS, -1L) : null,
                    intent.getBooleanExtra(EXTRA_FRAME_JPEG, false), range,
                    intent.getStringExtra(EXTRA_OUTPUT_FILE_NAME),
                    intent.getBooleanExtra(EXTRA_DEBUG_LANE_COMPOSITOR, false),
                    intent.getBooleanExtra(EXTRA_DEBUG_PROJECT_LANE_ORDER, false),
                    intent.getLongArrayExtra(EXTRA_DEBUG_LANE_SAMPLE_US),
                    intent.getStringExtra(EXTRA_STEM_KEY),
                    intent.getLongExtra(EXTRA_STEM_LENGTH_MS, 0L), intent.getStringExtra(EXTRA_SOUND_FILE));
            return isExporting ? START_STICKY : START_NOT_STICKY;
        }

        return isExporting ? START_STICKY : START_NOT_STICKY;
    }

    /**
     * 12-23: an export died with its process (it went without a word: the notice vanished, and the person found out when
     * they next opened that project). The ones on {@link ExportCarryOn}'s list start again; when Android refuses that, or
     * it keeps happening, a notice says it stopped and its tap opens the project, which offers Retry.
     */
    private boolean carryOn() {
        if (!ExportCarryOn.any(this) || isExporting) return isExporting;
        java.util.List<Intent> jobs = ExportCarryOn.take(this);
        if (!jobs.isEmpty()) {
            try {
                startForeground(NOTIFICATION_ID, buildProgressNotification(0, true));
                FLog.i(TAG, "The export process died; carrying on with " + jobs.size() + " export(s)");
                for (Intent job : jobs) onStartCommand(job, START_FLAG_REDELIVERY, 0);
                return isExporting;
            } catch (RuntimeException e) {
                FLog.w(TAG, "Could not carry the export on", e);
            }
        }
        runningProjectId = freshLedger(this).getString("running_project_id", null);
        showErrorNotification(getString(R.string.faditor_export_stopped));
        ExportCarryOn.forget(this);
        return false;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        // No binding: the service runs in its own process and all state flows via
        // package-scoped broadcasts + the foreground notification (see class doc).
        return null;
    }

    /**
     * C3 (bug hunt 11-15, Android 15): a dataSync service may run six hours a day; when Android
     * says time is up it must stop at once, or the app is closed. Stop the way Cancel does
     * (the queue goes too) and tell the person in plain words.
     */
    @Override
    public void onTimeout(int startId, int fgsType) {
        FLog.w(TAG, "System time limit reached: stopping the export");
        queue.clear();
        ExportCarryOn.forget(this);
        terminal = true;
        finalizing = false;
        exportGeneration++;
        boolean wasRunning = isExporting || preparing;
        if (exportManager != null && exportManager.isExporting()) exportManager.cancel();
        isExporting = false;
        preparing = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (notificationManager != null) notificationManager.cancel(NOTIFICATION_ID);
        if (wasRunning) {
            String msg = getString(R.string.faditor_export_time_limit);
            recordTerminalResult("error", null, msg, null);
            showErrorNotification(msg);
            Intent broadcast = new Intent(ACTION_EXPORT_ERROR);
            broadcast.putExtra(EXTRA_ERROR_MESSAGE, msg);
            sendExportBroadcast(broadcast);
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (exportManager != null && exportManager.isExporting()) {
            exportManager.cancel();
        }
        if (remuxExecutor != null) {
            remuxExecutor.shutdownNow();
            remuxExecutor = null;
        }
        ExportManager.dropGroupSubmixes(this);
        releaseExportWakeLock();
        FLog.d(TAG, "Service destroyed");
    }

    // ── Export execution ─────────────────────────────────────────────

    private void startExportInternal(@Nullable String snapshotPath, boolean audioOnly) {
        startExportInternal(snapshotPath, audioOnly, null, null, false, null, null, false, false, null, null, 0L, null);
    }

    private void startExportInternal(@Nullable String snapshotPath, boolean audioOnly, @Nullable String loudnessTargetName) {
        startExportInternal(snapshotPath, audioOnly, loudnessTargetName, null, false, null, null, false, false, null, null, 0L, null);
    }

    private void startExportInternal(@Nullable String snapshotPath, boolean audioOnly,
                                     @Nullable String loudnessTargetName,
                                     @Nullable Long frameTimeMs, boolean frameJpeg,
                                     @Nullable long[] range,
                                     @Nullable String outputFileName, boolean debugLaneCompositor, boolean debugProjectLaneOrder,
                                     @Nullable long[] debugLaneSampleUs,
                                     @Nullable String stemKey, long stemLengthMs, @Nullable String soundFile) {
        // EDIT-SAFETY + OOP handoff in one move: the Activity serialized the project to a
        // file at export-tap time (an edit-immune deep snapshot — the same round-trip every
        // app-restart export already survives) and passed the path here. Reading it is the
        // ONLY way project data enters this process — there is no live reference to mutate.
        FaditorProject project = null;
        // STU-8j: what happened to the snapshot is kept, so a failure can say which case it was.
        File snapshotFile = null;
        boolean snapshotThere = false;
        java.util.Map<String, String> looks = java.util.Collections.emptyMap();
        String readErrClass = null, readErrMessage = null;
        if (snapshotPath != null) {
            snapshotFile = new File(snapshotPath);
            snapshotThere = snapshotFile.isFile();
        }
        if (snapshotThere) {
            try {
                byte[] bytes = new byte[(int) snapshotFile.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(snapshotFile)) {
                    int off = 0, n;
                    while (off < bytes.length && (n = in.read(bytes, off, bytes.length - off)) > 0) {
                        off += n;
                    }
                }
                com.fadcam.ui.faditor.project.ProjectStorage storage =
                        new com.fadcam.ui.faditor.project.ProjectStorage(this);
                String copy = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                project = storage.fromJson(copy);
                looks = com.fadcam.vislab.studio.LooksCarried.from(copy);
            } catch (Exception e) {
                FLog.e(TAG, "Failed to read export snapshot " + snapshotPath, e);
                readErrClass = e.getClass().getName();
                readErrMessage = e.getMessage();
            }
        }
        final SnapshotFailurePolicy.Decision snapshotVerdict = SnapshotFailurePolicy.decide(
                snapshotPath == null, snapshotThere, readErrClass, readErrMessage,
                snapshotThere && readErrClass == null && project == null, startRedelivered);
        // The file stays until this export ends (ExportCarryOn.ended), so a dead process can go on with it.
        // A failed read keeps it (evidence, and the editor's own sweep removes snapshots a day old).

        if (project == null) {
            FLog.e(TAG, "Export snapshot unusable (path=" + snapshotPath + ", case="
                    + snapshotVerdict.caseId + "): " + snapshotVerdict.detail + " — cannot export");
            ExportCarryOn.drop(this, snapshotPath);
            // The notice says it plainly; the failure carries the case and the real error class.
            String msg = getString(SnapshotFailurePolicy.CAUSE_INTERRUPTED.equals(snapshotVerdict.causeId)
                    ? R.string.faditor_export_snapshot_interrupted
                    : R.string.faditor_export_snapshot_unreadable);
            Intent broadcast = new Intent(ACTION_EXPORT_ERROR);
            broadcast.putExtra(EXTRA_ERROR_MESSAGE, snapshotVerdict.detail);
            broadcast.putExtra(EXTRA_ERROR_CLASS, snapshotVerdict.errorClass);
            sendExportBroadcast(broadcast);
            // Never stop the service under an export that is still running (onDestroy
            // cancels it): only a bad SECOND request arrives while one runs.
            if (!isExporting && queue.isEmpty()) {
                recordTerminalResult("error", null, snapshotVerdict.detail, snapshotVerdict.errorClass);
                stopForeground(STOP_FOREGROUND_REMOVE);
                if (notificationManager != null) notificationManager.cancel(NOTIFICATION_ID);
                showErrorNotification(msg);
                stopSelf();
            }
            return;
        }
        // ProjectStorage intentionally does not persist this one-shot export option. Apply it
        // after reading each snapshot and before queueing so every queued project retains its
        // own requested name through ExportManager.generateOutputPath().
        if (outputFileName != null && !outputFileName.trim().isEmpty()) {
            project.getExportSettings().setOutputFileName(outputFileName);
        }
        // W1-P020: a stem job keeps one part of the mix. Clean Audio reshapes the whole file, so a
        // stem leaves it off (the editor sends no loudness target for the same reason): the stems
        // must add back up to the mix.
        if (stemKey != null && audioOnly) {
            project.getExportSettings().setStem(stemKey, stemLengthMs);
            project.getExportSettings().setCleanAudio(false);
        }
        if (soundFile != null && audioOnly) {   // as it is heard in the editor, in two channels, plus the loudness asked for
            project.getExportSettings().setSoundFile(soundFile);
            project.getExportSettings().setSurround51(false);
            project.getExportSettings().setCleanAudio(false);
        }
        FLog.d(TAG, "Export snapshot loaded from " + snapshotPath
                + " — concurrent edits cannot affect this export");

        var request = new QueuedExport(project, audioOnly, loudnessTargetName, frameTimeMs,
                frameJpeg, range, debugLaneCompositor, debugProjectLaneOrder, debugLaneSampleUs, snapshotPath);
        request.looks = looks;
        if (isExporting) {
            // Was: "already in progress" and the request (its snapshot already deleted above)
            // silently vanished. Now it waits its turn.
            queue.add(request);
            FLog.i(TAG, "Export queued behind the running one (" + queue.size() + " waiting)");
            Intent queued = new Intent(ACTION_EXPORT_QUEUED);
            queued.putExtra(EXTRA_QUEUE_SIZE, queue.size());
            sendExportBroadcast(queued);
            return;
        }
        startExportForProject(request);
    }

    /** Start {@code project} now (nothing else is running). */
    private void startExportForProject(@NonNull QueuedExport request) {
        FaditorProject project = request.project;
        com.fadcam.vislab.room.VisLabSession.get(this).carry(request.looks);
        boolean audioOnly = request.audioOnly;
        String loudnessTargetName = request.loudnessTargetName;
        Long frameTimeMs = request.frameTimeMs;
        boolean frameJpeg = request.frameJpeg;
        long[] range = request.range;
        isExporting = true;
        final int gen = ++exportGeneration;

        terminal = false;
        finalizing = false;
        roomFilm = project.getId().startsWith(com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.ROOM_FILM);
        runningProjectId = roomFilm ? null : project.getId();
        runningSnapshot = request.snapshotPath;
        recordExportStarted(runningProjectId);   // STU-1n (a queued one too: it starts now)
        // Show initial foreground notification. C2: guarded. A queued export starts while the
        // service is still foreground (see leaveForegroundUnlessQueued), so this only updates
        // the notice; if Android refuses anyway, say so in plain words instead of crashing.
        try {
            startForeground(NOTIFICATION_ID, buildProgressNotification(0, true));
        } catch (RuntimeException e) {
            FLog.w(TAG, "Could not go foreground for this export", e);
            failExportBeforeStart(getString(R.string.faditor_export_needs_app_open),
                    e.getClass().getName());
            return;
        }

        // E15: refuse in plain words when the phone clearly cannot hold the export, before any
        // work (a long export used to run for an hour and then die on a full phone).
        exportManager = new ExportManager(this, SharedPreferencesManager.getInstance(this));
        String noRoom = noRoomMessage(project, audioOnly, frameTimeMs, range);
        if (noRoom != null) {
            failExportBeforeStart(noRoom, ExportFailureCause.NO_ROOM_CLASS);
            return;
        }
        acquireExportWakeLock();

        exportManager.setLaneRoute(request.debugLaneCompositor, request.debugProjectLaneOrder,
                request.debugLaneSampleUs);
        // C4: apply pending loudness target from dialog (via intent or prefs)
        String targetName = loudnessTargetName;
        if (targetName == null) {
            targetName = getSharedPreferences("faditor_export", MODE_PRIVATE).getString("pending_loudness_target", "OFF");
        }
        if (targetName != null) {
            try {
                ExportManager.LoudnessTarget t = ExportManager.LoudnessTarget.valueOf(targetName);
                exportManager.setPendingLoudnessTarget(t);
                FLog.d(TAG, "C4 loudness target: " + t + " (" + t.lufs + " LUFS)");
            } catch (Exception e) {
                FLog.w(TAG, "Unknown loudness target: " + targetName);
            }
        }
        exportManager.setExportListener(new ExportManager.ExportListener() {
            @Override
            public void onExportStarted(@NonNull String outputPath) {
                FLog.d(TAG, "Export started → " + outputPath);
                Intent broadcast = new Intent(ACTION_EXPORT_STARTED);
                broadcast.putExtra(EXTRA_OUTPUT_PATH, outputPath);
                sendExportBroadcast(broadcast);
            }

            @Override
            public void onExportProgress(float progress) {
                if (terminal) return;
                // Old coarse path (kept for interface compat): the poller always calls
                // the detailed variant below, which carries this same broadcast.
                onExportProgressDetailed(progress, -1, -1, -1L, -1L);
            }

            @Override
            public void onExportProgressDetailed(float progress, int itemIndex,
                                                 int itemCount, long bytesWritten,
                                                 long etaRemainingMs) {
                if (terminal) return;
                int percent = (int) (progress * 100);
                lastNotifiedPercent = percent;
                lastNotifiedProgress = progress;
                updateNotificationDetailed(percent, progress, etaRemainingMs);
                Intent broadcast = new Intent(ACTION_EXPORT_PROGRESS);
                broadcast.putExtra(EXTRA_PROGRESS, progress);
                if (currentPhase != null) broadcast.putExtra(EXTRA_PHASE, currentPhase);
                broadcast.putExtra(EXTRA_PROGRESS_ITEM, itemIndex);
                broadcast.putExtra(EXTRA_PROGRESS_ITEMS, itemCount);
                broadcast.putExtra(EXTRA_PROGRESS_BYTES, bytesWritten);
                broadcast.putExtra(EXTRA_PROGRESS_ETA_MS, etaRemainingMs);
                sendExportBroadcast(broadcast);
            }

            @Override
            public void onChunkPhase(@NonNull String phase) {
                if (terminal) return;
                if (phase.equals(currentPhase)) return;   // the next progress reading says it all
                currentPhase = phase;
                // Refresh the notification line with the phase; the next progress poll
                // overwrites with full detail anyway.
                oneShotText = getString(R.string.faditor_exporting_percent,
                        lastNotifiedPercent);
                notificationManager.notify(NOTIFICATION_ID,
                        buildProgressNotification(lastNotifiedPercent, false));
                oneShotText = null;
                Intent broadcast = new Intent(ACTION_EXPORT_PROGRESS);
                broadcast.putExtra(EXTRA_PROGRESS, lastNotifiedProgress);
                broadcast.putExtra(EXTRA_PHASE, phase);
                sendExportBroadcast(broadcast);
            }

            @Override
            public void onExportFinalizing() {
                if (terminal) return;
                finalizing = true;
                // FIX-6: the muxer is done; loudness/SAF still run. The notification must
                // say so instead of sitting at a stuck percent or vanishing.
                progressTextOverride = getString(R.string.faditor_export_finalizing);
                notificationManager.notify(NOTIFICATION_ID,
                        buildProgressNotification(100, false));
                sendExportBroadcast(new Intent(ACTION_EXPORT_FINALIZING));
            }

            @Override
            public void onFinishingStep(@NonNull String stepId, int pass, int passes) {
                if (terminal) return;
                String line = finishingLine(stepId, pass, passes);
                if (line == null) return;
                // STU-8k: a finishing step has its own plain line, on the notice and on the progress
                // broadcast that already exists (the other listeners read only the fraction: it stays
                // at the last value, 100 percent once the encoder is done). The editor knows the
                // step by its item count (FinishingSteps.ITEMS_MARK).
                progressTextOverride = line;
                notificationManager.notify(NOTIFICATION_ID, buildProgressNotification(100, true));
                Intent broadcast = new Intent(ACTION_EXPORT_PROGRESS);
                broadcast.putExtra(EXTRA_PROGRESS,
                        FinishingSteps.JOIN.equals(stepId) ? lastNotifiedProgress : 1f);
                broadcast.putExtra(EXTRA_PHASE, line);
                broadcast.putExtra(EXTRA_PROGRESS_ITEM, pass);
                broadcast.putExtra(EXTRA_PROGRESS_ITEMS, FinishingSteps.ITEMS_MARK);
                sendExportBroadcast(broadcast);
            }

            @Override
            public void onExportCompleted(@NonNull String outputPath,
                                          @NonNull androidx.media3.transformer.ExportResult result) {
                terminal = true;
                finalizing = false;
                FLog.d(TAG, "Export completed: " + outputPath);
                isExporting = false;
                // E7: the copy into the person's chosen folder failed; the file is safe in the
                // app's own exports folder and the person is told so, in plain words.
                final boolean copyFailed = exportManager != null
                        && exportManager.copyToFolderFailed();
                // STU-8i: what the export left out or drew simply; empty = nothing to say.
                final String exportNotes = ExportNotes.current().write();
                recordTerminalResult("completed", outputPath, null, null);
                // HERO-1: the lobby hero plays a few moments of this project's newest export (zero rendering)
                com.fadcam.ui.lobby.hero.HeroStudio.rememberExport(ExportService.this, runningProjectId, outputPath);
                try {
                    getSharedPreferences("faditor_export", MODE_PRIVATE).edit()
                            .putBoolean("last_export_copy_failed", copyFailed)
                            .putString("last_export_notes", exportNotes).apply();
                } catch (Exception ignored) { }
                // Remove the ongoing 3001 (it doubles as the isRunning() truth) and re-post
                // the completion under its own id.
                leaveForegroundUnlessQueued();
                showCompletionNotification(audioOnly, outputPath, copyFailed);
                com.fadcam.ui.lobby.JoybotFirsts.reached(ExportService.this, com.fadcam.ui.lobby.JoybotFirsts.FIRST_EXPORT);   // BOT5-d: once ever
                Intent broadcast = new Intent(ACTION_EXPORT_COMPLETED);
                broadcast.putExtra(EXTRA_OUTPUT_PATH, outputPath);
                broadcast.putExtra(EXTRA_AUDIO_ONLY, audioOnly);
                broadcast.putExtra(EXTRA_COPY_TO_FOLDER_FAILED, copyFailed);
                if (!exportNotes.isEmpty()) broadcast.putExtra(EXTRA_EXPORT_NOTES, exportNotes);
                sendExportBroadcast(broadcast);
                // STU-8k: "done" is told BEFORE the cache prune (it can take a while on a full
                // cache, and the person was left at 100 percent). FIX-1: post-export prune (30
                // days, 8 GB cap). The file just written is minutes fresh so the age rule can
                // never take it; failures skip this so their helpers survive a retry. Anything it
                // throws must not turn a finished export into a failure, nor stop the next one.
                try {
                    new FragmentedMp4Remuxer(ExportService.this)
                            .pruneStaleRemuxedFiles(30, 8L * 1024 * 1024 * 1024);
                    new PreTrimCache(ExportService.this)
                            .prunePreTrims(14, 6L * 1024 * 1024 * 1024);
                } catch (Throwable e) {
                    FLog.w(TAG, "Post-export cache prune failed", e);
                }
                finishOrRunNext();
            }

            @Override
            public void onExportError(@NonNull Exception error) {
                terminal = true;
                finalizing = false;
                FLog.e(TAG, "Export failed", error);
                isExporting = false;
                ExportSpace.NoRoom full = ExportSpace.NoRoom.in(error);
                String message = full != null ? noRoomWords(full) : error.getMessage();
                String errorClass = full != null ? ExportFailureCause.NO_ROOM_CLASS : error.getClass().getName();
                recordTerminalResult("error", null, message, errorClass);
                leaveForegroundUnlessQueued();
                // The window's words, not the engine's ("Part 3 of 12: Muxer error" was the notice).
                showErrorNotification(full != null || (message != null && message.contains("Your project is safe"))
                        ? message : ExportFailureCause.classify(errorClass, message).userMessage);
                Intent broadcast = new Intent(ACTION_EXPORT_ERROR);
                broadcast.putExtra(EXTRA_ERROR_MESSAGE, message);
                broadcast.putExtra(EXTRA_ERROR_CLASS, errorClass);
                sendExportBroadcast(broadcast);
                finishOrRunNext();
            }
        });

        // Durable trace opens BEFORE warming so the remux/probe lines survive logcat
        // rotation on multi-hour exports (2026-09-22: a 2h run's PROBE lines were gone).
        ExportNotes.current().clear();   // STU-8i: this export's notes start empty
        try {
            exportManager.openTrace(audioOnly ? "audio" : (frameTimeMs != null ? "frame" : "video"));
        } catch (Exception ignored) {}

        // ── Warm caches off the main thread BEFORE exporting ──
        // (1) fMP4 remux cache: raw FadCam recordings (file:// fragmented MP4s) are not seekable to
        //     a non-zero start, so ExportManager's ClippingConfiguration fails on a TRIMMED clip
        //     with "Illegal clipping: not seekable to start". Remuxing (faststart) produces a
        //     seekable copy that ExportManager points at via resolveSeekableSourceUri().
        // (2) L2 reversed-segment cache: a PING_PONG clip's reverse leg must play the SAME baked
        //     reversed file the preview used, or export would silently fall back to forward-tail
        //     while preview showed true reverse. Bake any missing reverse segment here (off-main)
        //     so export never disagrees with a preview that showed true reverse.
        // Both are skipped entirely for the common case (no fMP4, no ping-pong) → export immediately.
        final FaditorProject exportProject = project;
        final List<File> needsRemux = collectSourcesNeedingRemux(this, exportProject);
        final List<Clip> needsReverse = collectClipsNeedingReverse(exportProject);
        // 2026-09-22 pre-trim: every non-image file:// window from a BIG source gets its
        // own small flat file, so no item boundary ever seeks deep into a GB file on a hot
        // phone. Lookup-only downstream; a missing/failed trim silently falls back.
        // Collected BEFORE the early return: the 12:17 run proved a cached remux skips
        // the whole warm phase, which silently skipped the probe AND the pre-trims too.
        final List<Clip> needsPreTrim = collectWindowsNeedingPreTrim(exportProject);
        // VisLab looks on visualizers: the person's own looks read and each one's sound copied
        // (PcmSidecar) first, or the first seconds would draw deaf (VISLAB_SPEC section 7).
        final boolean needsVisLab = !audioOnly && com.fadcam.vislab.studio.StudioVisExport
                .needsWarm(this, exportProject.getTimeline());
        if (!audioOnly && frameTimeMs == null && !needsVisLab
                && needsRemux.isEmpty() && needsReverse.isEmpty() && needsPreTrim.isEmpty()) {
            // Common case: nothing to warm — behave exactly as before. (Video exports
            // always warm: the decode probe is cheap insurance even with zero bakes.)
            dispatchExport(exportProject, audioOnly, frameTimeMs, frameJpeg, range);
            return;
        }

        FLog.i(TAG, "Warming caches before export: " + needsRemux.size()
                + " fMP4 remux(es), " + needsReverse.size() + " reverse bake(s), "
                + needsPreTrim.size() + " pre-trim(s)");
        progressTextOverride = getString(R.string.faditor_export_preparing);
        notificationManager.notify(NOTIFICATION_ID, buildProgressNotification(0, true));
        final FragmentedMp4Remuxer remuxer = new FragmentedMp4Remuxer(this);
        final ReversedSegmentCache reversedCache = new ReversedSegmentCache(this);
        final PreTrimCache preTrimmer = new PreTrimCache(this);
        if (remuxExecutor == null) {
            remuxExecutor = Executors.newSingleThreadExecutor();
        }
        preparing = true;
        remuxExecutor.execute(() -> {
            try {
            // FIX-2 (2026-09-21): verify AFTER warming — a remux that fails (or whose
            // output vanishes, cf. the 11:32 ENOENT) must fail FAST here with a retryable
            // message, never 28 minutes into the export. One synchronous retry; the
            // thread is already background.
            final List<String> unpreparable = new ArrayList<>();
            for (File f : needsRemux) {
                if (gen != exportGeneration) return;   // cancelled while preparing (E8)
                try {
                    File out = remuxer.remuxSync(f);
                    if (out == null || !remuxer.hasRemuxedVersion(f)) {
                        FLog.w(TAG, "Remux missing for " + f.getName() + " — retrying once");
                        out = remuxer.remuxSync(f);
                    }
                    if (out == null || !remuxer.hasRemuxedVersion(f)) {
                        FLog.e(TAG, "Remux unrecoverable for " + f.getName());
                        unpreparable.add(f.getName());
                    }
                } catch (Exception e) {
                    FLog.w(TAG, "Remux threw for " + f.getName(), e);
                    unpreparable.add(f.getName());
                }
            }
            // Reverse bakes AFTER remuxing, so a raw-fMP4 ping-pong source reverses from its
            // now-cached seekable copy (accurate fast-seek), mirroring the preview input choice.
            for (Clip c : needsReverse) {
                if (gen != exportGeneration) return;
                try {
                    File input = resolveReverseInputFile(c, remuxer);
                    File out = reversedCache.bakeSync(c.getSourceUri(), input,
                            c.getInPointMs(), c.getOutPointMs());
                    if (out == null) {
                        FLog.w(TAG, "Reverse bake unavailable for a ping-pong clip — export will "
                                + "forward-tail that leg (matches an un-baked preview)");
                    }
                } catch (Exception e) {
                    FLog.w(TAG, "Reverse bake threw for a ping-pong clip", e);
                }
                // AUD-1c: a cleaned ping-pong clip's backward legs play its clean copy reversed
                try {
                    com.fadcam.ui.faditor.audio.CleanSoundReversed.makeSync(c);
                } catch (Exception e) {
                    FLog.w(TAG, "Reversed clean copy threw for a ping-pong clip", e);
                }
            }
            // 2026-09-22 pre-trim bakes AFTER remuxing (bakes cut FROM the flat remux
            // when one applies — fast indexed seek for ffmpeg's own -ss). Failures are
            // non-fatal by design: the export falls back to the resolved URI.
            // Single-frame exports skip bakes AND probe: one frame needs neither.
            final boolean fullProbe = frameTimeMs == null;
            for (Clip c : needsPreTrim) {
                if (!fullProbe) break;
                if (gen != exportGeneration) return;
                try {
                    File input = resolvePreTrimInputFile(c, remuxer);
                    if (input == null) continue;
                    File out = preTrimmer.bakeSync(input, c.getInPointMs(), c.getOutPointMs());
                    if (out == null) {
                        FLog.w(TAG, "Pre-trim unavailable for a clip window — export will "
                                + "seek the source file for that item (today's behavior)");
                    }
                } catch (Exception e) {
                    FLog.w(TAG, "Pre-trim threw for a clip window", e);
                }
            }
            if (needsVisLab) {
                try {
                    com.fadcam.vislab.studio.StudioVisExport.warm(ExportService.this,
                            exportProject.getTimeline());
                } catch (RuntimeException e) {
                    FLog.w(TAG, "VisLab warm-up threw (its looks may start deaf)", e);
                }
            }
            // FIX-3: cold-baseline decode probe on the same background thread, AFTER
            // the remuxes it reads are in place. Minutes here save a 74-minute stall.
            ExportManager.WindowProbeFailure probeFailure = null;
            try {
                if (fullProbe && exportManager != null) {
                    probeFailure = exportManager.probeClipWindows(exportProject);
                }
            } catch (Exception e) {
                FLog.w(TAG, "Probe threw (proceeding to export anyway)", e);
            }
            final ExportManager.WindowProbeFailure probeFailed = probeFailure;
            // Hand back to the main thread to start the export (ExportManager
            // runs its Transformer on the main thread, as today) — or fail fast when
            // a source could not be prepared (FIX-2: never a 28-minute delayed ENOENT).
            final List<String> failed = new ArrayList<>(unpreparable);
            new Handler(Looper.getMainLooper()).post(() -> {
                // Cancelled while preparing (E8): the export must not start behind the
                // person's back, and the service is already on its way out.
                if (gen != exportGeneration) return;
                preparing = false;
                progressTextOverride = null;
                if (probeFailed != null) {
                    isExporting = false;
                    String srcName = probeFailed.uri.substring(
                            probeFailed.uri.lastIndexOf('/') + 1);
                    long srcSec = probeFailed.inMs / 1000;
                    String msg = "clip " + (probeFailed.clipIndex + 1) + " could not be read"
                            + " at " + (srcSec / 60) + ":" + String.format("%02d", srcSec % 60)
                            + " in " + srcName + " (" + probeFailed.reason + ")."
                            + " Let the phone cool down, keep it plugged in and retry —"
                            + " or trim around that spot. Your project is safe";
                    FLog.e(TAG, "Export pre-flight probe failed: " + msg
                            + " codec=" + probeFailed.codecName
                            + " costMs=" + probeFailed.costMs);
                    failExportBeforeStart(msg, ExportManager.WindowProbeFailure.class.getName());
                    return;
                }
                if (!failed.isEmpty()) {
                    isExporting = false;
                    String msg = "helper file for " + failed.get(0)
                            + " could not be prepared — free up space and retry,"
                            + " your project is safe";
                    FLog.e(TAG, "Export preparation failed: " + msg);
                    failExportBeforeStart(msg, java.io.IOException.class.getName());
                    return;
                }
                if (exportManager != null) {
                    dispatchExport(exportProject, audioOnly, frameTimeMs, frameJpeg, range);
                }
            });
            } catch (Throwable t) {
                // E9: an out-of-memory or a missing native library here used to end this thread
                // silently and leave the person at "Preparing" for good (only Exception was
                // caught elsewhere in this body). Always end in a plain-words error.
                FLog.e(TAG, "Export preparation crashed", t);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (gen != exportGeneration) return;
                    failExportBeforeStart(getString(R.string.faditor_export_prepare_failed),
                            java.io.IOException.class.getName());
                });
            }
        });
    }

    /** STU-8k: the plain line for a finishing step (see {@link FinishingSteps}), or null if unknown. */
    @Nullable
    private String finishingLine(@NonNull String stepId, int pass, int passes) {
        switch (stepId) {
            case FinishingSteps.JOIN:
                return getString(R.string.faditor_export_step_join);
            case FinishingSteps.LOUDNESS:
                return getString(R.string.faditor_export_step_loudness, pass, passes);
            case FinishingSteps.CLEAN:
                return getString(R.string.faditor_export_step_clean, pass, passes);
            case FinishingSteps.SAVE:
                return getString(R.string.faditor_export_step_save);
            default:
                return null;
        }
    }

    /**
     * The export ends before it began (no room, preparation crashed): the same plain-words
     * ending as any failure, then the next queued export or a clean stop. Main thread.
     */
    private void failExportBeforeStart(@NonNull String message, @NonNull String errorClass) {
        isExporting = false;
        preparing = false;
        terminal = true;
        progressTextOverride = null;
        FLog.e(TAG, "Export did not start: " + message);
        recordTerminalResult("error", null, message, errorClass);
        leaveForegroundUnlessQueued();
        showErrorNotification(message);
        Intent broadcast = new Intent(ACTION_EXPORT_ERROR);
        broadcast.putExtra(EXTRA_ERROR_MESSAGE, message);
        broadcast.putExtra(EXTRA_ERROR_CLASS, errorClass);
        sendExportBroadcast(broadcast);
        finishOrRunNext();
    }

    /**
     * C2 (bug hunt 11-15): an export ended. Leave the foreground only when nothing waits: the
     * next queued export starts at once, and on Android 12+ a service that has left the
     * foreground cannot come back while the phone is locked (startForeground is refused), so
     * named-region batches died after the first file. Staying foreground keeps the ongoing
     * notice up; the next export's own progress replaces it.
     */
    private void leaveForegroundUnlessQueued() {
        if (!queue.isEmpty()) return;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (notificationManager != null) notificationManager.cancel(NOTIFICATION_ID);
    }

    /** Android's rule for a foreground service: show the notification now. Main thread. */
    private void ensureForeground() {
        try {
            startForeground(NOTIFICATION_ID, buildProgressNotification(0, true));
        } catch (RuntimeException e) {
            FLog.w(TAG, "Could not go foreground", e);
        }
    }

    /**
     * E15: a plain-words refusal when the phone clearly lacks room for this export, else null.
     * Looks at the app's own storage (where the parts, the temporary file and the exports land).
     */
    @Nullable
    private String noRoomMessage(@NonNull FaditorProject project, boolean audioOnly,
                                 @Nullable Long frameTimeMs, @Nullable long[] range) {
        try {
            long durationMs = range != null ? range[1] - range[0]
                    : project.getTimeline().getTotalDurationMs();
            if (exportManager == null || (frameTimeMs == null
                    && ExportManager.madeInParts(project, audioOnly, range != null))) return null;
            long needed = exportManager.estimateBytes(project, durationMs, audioOnly, frameTimeMs != null);
            long free = freeBytesIn(getFilesDir());
            File ext = getExternalFilesDir(null);
            if (ext != null) {
                long extFree = freeBytesIn(ext);
                if (extFree >= 0 && (free < 0 || extFree < free)) free = extFree;
            }
            if (!ExportSpace.shortOfSpace(needed, free)) return null;
            FLog.w(TAG, "Not enough room: needs about " + needed + " bytes, " + free + " free");
            return getString(R.string.faditor_export_no_room,
                    android.text.format.Formatter.formatShortFileSize(this,
                            ExportSpace.missingBytes(needed, free)));
        } catch (Exception e) {
            FLog.w(TAG, "Space check skipped", e);
            return null;
        }
    }

    /** An export that ran out of room (or had too little for the rest of it): how much to free, and what is kept. */
    @NonNull
    private String noRoomWords(@NonNull ExportSpace.NoRoom e) {
        String missing = android.text.format.Formatter.formatShortFileSize(this, Math.max(100L << 20,
                ExportSpace.missingBytes(e.neededBytes, freeBytesIn(getFilesDir()))));
        return getString(e.kept ? R.string.faditor_export_ran_out_kept : R.string.faditor_export_ran_out, missing);
    }

    private static long freeBytesIn(@Nullable File dir) {
        try {
            if (dir == null) return -1L;
            return new android.os.StatFs(dir.getAbsolutePath()).getAvailableBytes();
        } catch (Exception e) {
            return -1L;
        }
    }

    /**
     * SPEC_C: the ONE dispatch point for all three export kinds. A frame job carries a
     * time; a null time keeps the audio-only / video branches exactly as before.
     */
    private void dispatchExport(@NonNull FaditorProject project, boolean audioOnly,
                                @Nullable Long frameTimeMs, boolean frameJpeg,
                                @Nullable long[] range) {
        if (range != null && frameTimeMs == null) {
            if (audioOnly) {
                exportManager.exportAudioOnlyRange(project, range[0], range[1]);
            } else {
                exportManager.exportRange(project, range[0], range[1]);
            }
        } else if (frameTimeMs != null) {
            exportManager.exportSingleFrame(project, frameTimeMs, frameJpeg,
                    exportManager.getExportListener());
        } else if (audioOnly) {
            exportManager.exportAudioOnly(project);
        } else {
            exportManager.export(project);
        }
    }

    /**
     * Collect PING_PONG loop clips whose baked-reversed segment is missing (and bakeable). Empty
     * for the common case. Each returned clip needs an off-main reverse bake before export so the
     * reverse leg matches preview.
     */
    @NonNull
    private List<Clip> collectClipsNeedingReverse(@NonNull FaditorProject project) {
        List<Clip> result = new ArrayList<>();
        if (project.getTimeline() == null) return result;
        ReversedSegmentCache cache = new ReversedSegmentCache(this);
        for (Clip clip : project.getTimeline().getClips()) {
            if (clip.isImageClip()) continue;
            if (clip.getLoopMode() != Clip.LOOP_MODE_PING_PONG || !clip.hasLoopExtension()) continue;
            long in = clip.getInPointMs();
            long out = clip.getOutPointMs();
            if (!ReversedSegmentCache.canBake(in, out)) continue; // guard: too long → forward-tail
            if (!cache.isCached(clip.getSourceUri(), in, out)) result.add(clip);
        }
        return result;
    }

    /**
     * 2026-09-22: windows worth pre-trimming — non-image {@code file://} clips from BIG
     * sources (small files seek fine; the 100 MB gate keeps ordinary projects trim-free)
     * whose baked window is missing. Lookup hits are skipped here AND downstream.
     */
    @NonNull
    private List<Clip> collectWindowsNeedingPreTrim(@NonNull FaditorProject project) {
        List<Clip> result = new ArrayList<>();
        if (project.getTimeline() == null) return result;
        FragmentedMp4Remuxer remuxer = new FragmentedMp4Remuxer(this);
        PreTrimCache cache = new PreTrimCache(this);
        for (Clip clip : project.getTimeline().getClips()) {
            if (clip.isImageClip()) continue;
            Uri uri = clip.getSourceUri();
            if (uri == null || !"file".equals(uri.getScheme()) || uri.getPath() == null) continue;
            long in = clip.getInPointMs();
            long out = clip.getOutPointMs();
            if (out <= in) continue;
            try {
                File input = resolvePreTrimInputFile(clip, remuxer);
                if (input == null || input.length() < 100L * 1024 * 1024) continue;
                if (!cache.hasPreTrim(input, in, out)) result.add(clip);
            } catch (Exception e) {
                FLog.w(TAG, "collectWindowsNeedingPreTrim: skip " + uri, e);
            }
        }
        return result;
    }

    /**
     * The on-disk file to cut a pre-trim from — the remuxed copy when one is in force
     * (flat index → fast seek), else the raw file. Mirrors resolveReverseInputFile's
     * choice so the bake reads what the export would read. Null if unresolvable.
     */
    @Nullable
    private File resolvePreTrimInputFile(@NonNull Clip clip,
                                         @NonNull FragmentedMp4Remuxer remuxer) {
        Uri uri = clip.getSourceUri();
        File raw = com.fadcam.utils.SafPaths.fileOf(uri);
        if (raw == null || !raw.exists()) return null;
        try {
            if (remuxer.needsRemux(raw) && remuxer.hasRemuxedVersion(raw)) {
                File remuxed = remuxer.getRemuxedFile(raw);
                if (remuxed != null && remuxed.exists()) return remuxed;
            }
        } catch (Exception e) {
            FLog.w(TAG, "resolvePreTrimInputFile: falling back to raw for " + uri, e);
        }
        return raw;
    }

    /**
     * The on-disk file to feed the reverse bake for {@code clip} — a remuxed/faststart copy when
     * the source is a fragmented MP4 (accurate fast-seek), otherwise the raw file. Null if no local
     * file resolves (e.g. a content:// source that isn't a plain file path).
     */
    @Nullable
    private File resolveReverseInputFile(@NonNull Clip clip, @NonNull FragmentedMp4Remuxer remuxer) {
        Uri uri = clip.getSourceUri();
        File raw = com.fadcam.utils.SafPaths.fileOf(uri);
        if (raw == null || !raw.exists()) return null;
        try {
            if (remuxer.needsRemux(raw) && remuxer.hasRemuxedVersion(raw)) {
                File remuxed = remuxer.getRemuxedFile(raw);
                if (remuxed != null && remuxed.exists()) return remuxed;
            }
        } catch (Exception e) {
            FLog.w(TAG, "resolveReverseInputFile: falling back to raw for " + uri, e);
        }
        return raw;
    }

    /**
     * Collect the unique {@code file://} video sources in the project that are
     * fragmented MP4s needing a remux and don't already have a cached remuxed
     * copy. Image clips are skipped. Returns an empty list for the common case
     * (normal/imported projects), in which export proceeds with no background work.
     */
    @NonNull
    static List<File> collectSourcesNeedingRemux(@NonNull Context context,
                                                 @NonNull FaditorProject project) {
        List<File> result = new ArrayList<>();
        if (project.getTimeline() == null) return result;
        FragmentedMp4Remuxer remuxer = new FragmentedMp4Remuxer(context);
        Set<String> seen = new LinkedHashSet<>();
        // PiP clips too: their picture and their audio open the source at the clip's in-point,
        // and a raw fragmented recording cannot seek there ("Illegal clipping: not seekable to
        // start" - Note 9, ZA_CONTROL, a PiP sliced from a recording, 2026-09-24).
        List<Clip> clips = new ArrayList<>(project.getTimeline().getClips());
        clips.addAll(project.getTimeline().getOverlayClips());
        for (Clip clip : clips) {
            if (clip.isImageClip()) continue;
            Uri uri = clip.getSourceUri();
            // A file in a picked folder (the Joy Creator folder) is a file too: same remux.
            File src = com.fadcam.utils.SafPaths.fileOf(uri);
            if (src == null) {
                continue;
            }
            if (!seen.add(src.getPath())) continue; // dedupe
            try {
                File f = src;
                if (remuxer.needsRemux(f) && !remuxer.hasRemuxedVersion(f)) {
                    result.add(f);
                }
            } catch (Exception e) {
                FLog.w(TAG, "collectSourcesNeedingRemux: skip " + uri, e);
            }
        }
        // Audio clips too: a recording's detached sound is the same raw fragmented file, and
        // an audio clip starting mid-file cannot seek there either.
        for (com.fadcam.ui.faditor.model.AudioClip ac : project.getTimeline().getAudioClips()) {
            Uri uri = ac.getSourceUri();
            File src = com.fadcam.utils.SafPaths.fileOf(uri);
            if (src == null) continue;
            if (!seen.add(src.getPath())) continue;
            try {
                File f = src;
                if (remuxer.needsRemux(f) && !remuxer.hasRemuxedVersion(f)) result.add(f);
            } catch (Exception e) {
                FLog.w(TAG, "collectSourcesNeedingRemux: skip " + uri, e);
            }
        }
        return result;
    }

    /**
     * The running export has ended (done or failed): start the next queued one, or stop.
     * Posted, so the finished export's callbacks unwind before the next one takes the fields.
     */
    private void finishOrRunNext() {
        ExportCarryOn.ended(this, runningSnapshot);
        final QueuedExport next = queue.poll();
        if (next == null) {
            stopSelf();
            return;
        }
        FLog.i(TAG, "Starting the next queued export (" + queue.size() + " still waiting)");
        new Handler(Looper.getMainLooper()).post(() -> {
            if (isExporting) {   // something else started meanwhile: keep it waiting
                queue.addFirst(next);
                return;
            }
            startExportForProject(next);
        });
    }

    /**
     * Cancel the running export, and everything queued behind it — cancel means "give me my
     * phone back", not "skip to the next one".
     */
    public void cancelExport() {
        if (!queue.isEmpty()) {
            FLog.i(TAG, "Cancel also drops " + queue.size() + " queued export(s)");
            queue.clear();
        }
        if (finalizing && !terminal) {
            // C1 (bug hunt 11-15): during "Finalizing" the video is already made and is being
            // finished (loudness pass, copy into the chosen folder). Nothing here can stop that,
            // and dropping the foreground and wake lock (as this used to) let Android close the
            // app mid-copy, leaving a cut-off video under the finished name. So the file is
            // finished; the queue behind it is dropped; the notice says why it kept going.
            FLog.i(TAG, "Cancel during Finalizing: finishing the file instead of cutting it off");
            progressTextOverride = getString(R.string.faditor_export_finishing_cannot_stop);
            if (notificationManager != null) {
                notificationManager.notify(NOTIFICATION_ID, buildProgressNotification(100, false));
            }
            return;
        }
        ExportCarryOn.forget(this);
        terminal = true;
        exportGeneration++;   // anything still preparing stands down (E8)
        // STU-1n: a cancel is an ending too, so the ledger never mistakes it for a dead export.
        // The editor's announcer shows only "error" and "completed", so this one stays silent.
        recordTerminalResult("cancelled", null, null, null);
        if (exportManager != null && exportManager.isExporting()) {
            exportManager.cancel();
            isExporting = false;
            FLog.d(TAG, "Export cancelled via service");
            sendExportBroadcast(new Intent(ACTION_EXPORT_CANCELLED));
        } else if (preparing) {
            // E8: Cancel during "Preparing" reached no manager and told nobody; the export then
            // started anyway once the preparation ended.
            preparing = false;
            isExporting = false;
            FLog.d(TAG, "Export cancelled while preparing");
            sendExportBroadcast(new Intent(ACTION_EXPORT_CANCELLED));
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
                if (notificationManager != null) notificationManager.cancel(NOTIFICATION_ID);
        stopSelf();
    }

    // ── Notification helpers ─────────────────────────────────────────

    /** FIX-7: terminal (done/failed) notices. The old channel is IMPORTANCE_LOW and
     *  its importance is frozen on devices that already created it, so failures posted
     *  there are easy to miss (the 28-minute silent run). A fresh channel id starts at
     *  DEFAULT — visible but not intrusive. */
    private static final String ALERTS_CHANNEL_ID = "faditor_export_alerts";

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.faditor_export_notif_channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.faditor_export_notif_channel_desc));
            channel.setShowBadge(false);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
                NotificationChannel alerts = new NotificationChannel(
                        ALERTS_CHANNEL_ID,
                        getString(R.string.faditor_export_notif_channel),
                        NotificationManager.IMPORTANCE_DEFAULT);
                alerts.setDescription(getString(R.string.faditor_export_notif_channel_desc));
                alerts.setShowBadge(true);
                notificationManager.createNotificationChannel(alerts);
            }
        }
    }

    /**
     * E9 (bug hunt 11-15): the notice's tap opens the editor ON the exported project. It carried
     * no project, so after leaving the editor a tap opened a screen that closed at once with
     * "No video selected". When the editor is already open it simply comes to the front.
     */
    @NonNull
    private PendingIntent openEditorPendingIntent(boolean finished) {
        if (roomFilm) {
            Intent to = finished
                    ? new Intent(this, com.fadcam.MainActivity.class).putExtra("open_overlay", "library")
                    : new Intent(this, com.fadcam.vislab.room.VisLabActivity.class);
            to.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            return PendingIntent.getActivity(this, 0, to, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        Intent openIntent = new Intent(this, FaditorEditorActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (runningProjectId != null) {
            openIntent.putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, runningProjectId);
        }
        return PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildProgressNotification(int percent, boolean indeterminate) {
        // Cancel action
        Intent cancelIntent = new Intent(this, ExportService.class);
        cancelIntent.setAction(ACTION_CANCEL_EXPORT);
        PendingIntent cancelPi = PendingIntent.getService(this, 0, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Tap to open editor
        PendingIntent openPi = openEditorPendingIntent(false);

        String title = getString(R.string.faditor_export_notif_title);
        String text;
        if (oneShotText != null) {
            text = oneShotText;
        } else if (progressTextOverride != null) {
            text = progressTextOverride;
        } else {
            text = indeterminate
                    ? getString(R.string.faditor_exporting)
                    : getString(R.string.faditor_exporting_percent, percent);
        }

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(100, percent, indeterminate)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openPi)
                .addAction(0, getString(R.string.faditor_cancel), cancelPi)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private void updateNotification(int percent) {
        Notification notification = buildProgressNotification(percent, false);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    /** Chunked-export phase label + last notified progress (for phase refreshes). */
    @Nullable
    private String currentPhase = null;
    private int lastNotifiedPercent = 0;
    private float lastNotifiedProgress = 0f;

    private final ExportTimeLeft timeLeft = new ExportTimeLeft();

    /** FIX-6: one-shot full notification line, composed by updateNotificationDetailed. */
    @Nullable
    private String oneShotText = null;

    private void updateNotificationDetailed(int percent, float progress, long etaRemainingMs) {
        // The percentage and, once it is a real estimate, the time left: the export screen's words.
        StringBuilder line = new StringBuilder(getString(R.string.faditor_exporting_percent, percent));
        long left = timeLeft.update(progress, etaRemainingMs, android.os.SystemClock.elapsedRealtime());
        if (left >= 0) line.append(" • ").append(ExportTimeLeft.words(getResources(), left));
        oneShotText = line.toString();
        notificationManager.notify(NOTIFICATION_ID, buildProgressNotification(percent, false));
        oneShotText = null;
    }

    private void showCompletionNotification(boolean audioOnly, @Nullable String outputPath,
                                            boolean copyFailed) {
        // Tap to open editor
        PendingIntent openPi = openEditorPendingIntent(true);

        // FIX-7: terminal notices go to the DEFAULT-importance alerts channel (the old
        // channel is frozen at LOW on this device) and name the finished file.
        String doneText = getString(audioOnly
                ? R.string.faditor_export_complete_summary_audio
                : R.string.faditor_export_complete_summary);
        if (outputPath != null) {
            String name = new File(outputPath).getName();
            doneText = name + " • " + doneText;
        }
        String doneTitle = getString(R.string.faditor_export_complete_title);
        if (copyFailed) {
            doneTitle = getString(R.string.faditor_export_copy_failed_title);
            doneText = getString(R.string.faditor_export_copy_failed_summary,
                    outputPath != null ? new File(outputPath).getName() : "");
        }
        Notification notification = new NotificationCompat.Builder(this, ALERTS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(doneTitle)
                .setContentText(doneText)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(doneText))
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build();

        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID_DONE, notification);
        }
    }

    private void showErrorNotification(@Nullable String errorMsg) {
        Notification notification = new NotificationCompat.Builder(this, ALERTS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(getString(R.string.faditor_export_notif_error_title))
                .setContentText(errorMsg != null ? errorMsg
                        : getString(R.string.faditor_export_error, "something went wrong. Try again"))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(errorMsg != null
                        ? errorMsg
                        : getString(R.string.faditor_export_error, "something went wrong. Try again")))
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(openEditorPendingIntent(false))   // it had no tap: the editor's window has Retry (a room film: its room)
                .build();

        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID_DONE, notification);
        }
    }
}

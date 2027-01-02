package com.fadcam.ui.livestrip;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.export.ExportService;

/**
 * The one persistent strip (SHELL-20): a small pill at the top of the main shell's screens (Home,
 * Library, Records, Settings; the separate room activities do not carry it yet) that shows a running
 * recording or export (and any job a later feature reports to {@link #JOBS}), so leaving the
 * editor does not hide what is still going.
 *
 * <p>Attach once from {@code MainActivity.onCreate}; detach from {@code onDestroy}. The decisions
 * (which job leads, how long "done" stays, failures stay until tapped) live in {@link LiveJobs},
 * which is host-tested. This class only listens, draws and ticks the clock. A running export or
 * the like lets the room underneath have the touches; a finished or failed pill is tapped away; a
 * recording has its Stop here, for the owner could not find how to stop one (1-1), and its words
 * open Capture on it.</p>
 */
public final class LiveStrip {

    /** Process-wide, so a recreated activity still knows what is running. */
    public static final LiveJobs JOBS = new LiveJobs();

    private final Context context;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** The pill, and in it the words and, while something is recorded, its Stop: each as tall as a finger, the pill drawn lower. */
    private final android.widget.LinearLayout row;
    private final TextView pill, stop;
    private final FrameLayout holder;
    private final LiveJobs.Listener listener = () -> ui.post(this::render);
    private boolean receiving;

    /** STU-1n: an export whose process died sends nothing; the tick notices it is gone instead. */
    private final com.fadcam.ui.faditor.export.ExportLiveness exportLiveness =
            new com.fadcam.ui.faditor.export.ExportLiveness();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            watchExport();
            render();
            if (row.getVisibility() == View.VISIBLE) ui.postDelayed(this, 1000L);
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || i.getAction() == null) return;
            long now = SystemClock.elapsedRealtime();
            String a = i.getAction();
            switch (a) {
                case ExportService.ACTION_EXPORT_STARTED:
                    diedExportProjectId = null;
                    JOBS.start(LiveJobs.Kind.EXPORT, now);
                    break;
                case ExportService.ACTION_EXPORT_PROGRESS:
                    JOBS.start(LiveJobs.Kind.EXPORT, now);
                    JOBS.progress(LiveJobs.Kind.EXPORT, LiveJobs.percentOf(i.getFloatExtra(ExportService.EXTRA_PROGRESS, -1f)));
                    break;
                case ExportService.ACTION_EXPORT_COMPLETED:
                    JOBS.finish(LiveJobs.Kind.EXPORT, now);
                    break;
                case ExportService.ACTION_EXPORT_ERROR:
                    diedExportProjectId = null;
                    JOBS.fail(LiveJobs.Kind.EXPORT, now);
                    break;
                case ExportService.ACTION_EXPORT_CANCELLED:
                    JOBS.dismiss(LiveJobs.Kind.EXPORT);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STARTED:
                case Constants.BROADCAST_ON_RECORDING_RESUMED:
                case Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED:
                case Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED:
                    JOBS.start(LiveJobs.Kind.RECORDING, now);
                    break;
                case Constants.BROADCAST_ON_RECORDING_PAUSED:
                case Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED:
                    JOBS.pause(LiveJobs.Kind.RECORDING);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STOPPED:
                    JOBS.stopped(LiveJobs.Kind.RECORDING, i.getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true), now);
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_STARTED:
                    bothKept = null;
                    JOBS.start(LiveJobs.Kind.RECORDING, now);
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED:
                    JOBS.start(LiveJobs.Kind.RECORDING, now);
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED:
                    JOBS.pause(LiveJobs.Kind.RECORDING);
                    break;
                case Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED:
                    JOBS.stopped(LiveJobs.Kind.RECORDING, !Boolean.FALSE.equals(bothKept), now);
                    break;
                case Constants.BROADCAST_ON_DUAL_CAMERA_ERROR:
                    JOBS.stopped(LiveJobs.Kind.RECORDING, Boolean.TRUE.equals(bothKept), now);
                    break;
                case Constants.ACTION_RECORDING_COMPLETE:
                    bothKept = i.getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true);
                    if (!i.getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true)) JOBS.notKept(LiveJobs.Kind.RECORDING);
                    break;
                case Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED:
                    JOBS.finish(LiveJobs.Kind.RECORDING, now);
                    break;
                case Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK:
                    onCameraState(i, now);
                    break;
                default:
                    break;
            }
        }
    };

    /** With two cameras the film is closed before the take is called over: was it kept? Null: not told yet. */
    @Nullable private Boolean bothKept;

    /** A late joiner (the app reopened mid-take) learns the state from the service's reply. */
    private void onCameraState(Intent i, long now) {
        Object s = i.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE);
        if (s == RecordingState.IN_PROGRESS) JOBS.start(LiveJobs.Kind.RECORDING, now);
        else if (s == RecordingState.PAUSED) {
            JOBS.start(LiveJobs.Kind.RECORDING, now);
            JOBS.pause(LiveJobs.Kind.RECORDING);
        } else if (s == RecordingState.NONE && !com.fadcam.SharedPreferencesManager.getInstance(context).isScreenRecordingInProgress()) {
            JOBS.stopped(LiveJobs.Kind.RECORDING, false, now);      // nothing films; only who closed a film calls it saved
        }
    }

    private LiveStrip(@NonNull Context context, @NonNull FrameLayout holder, @NonNull android.widget.LinearLayout row,
                      @NonNull java.util.function.BooleanSupplier clockInFront) {
        this.clockInFront = clockInFront;
        this.row = row;
        this.context = context;
        this.holder = holder;
        this.pill = (TextView) row.getChildAt(0);
        this.stop = (TextView) row.getChildAt(1);
    }

    /** The pill's height and the space above and below it, dp. */
    private static final int TALL = 28, SPACE = 8;

    /**
     * Put the strip over {@code activity}'s content and start listening. {@code clockInFront}: whether what is in front
     * shows the running take's time itself; this strip leaves that one job to it.
     */
    @NonNull
    public static LiveStrip attach(@NonNull android.app.Activity activity, @NonNull java.util.function.BooleanSupplier clockInFront) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        float d = activity.getResources().getDisplayMetrics().density;

        int out = Math.round(SPACE * d);                   // how far a touch reaches past what is drawn
        TextView pill = new TextView(activity);
        pill.setId(com.fadcam.R.id.live_pill_words);
        pill.setTextColor(Studio.INK);
        pill.setTextSize(12f);
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView stop = new TextView(activity);
        stop.setId(com.fadcam.R.id.live_pill_stop);
        stop.setText(R.string.livestrip_stop);
        stop.setTextColor(Studio.INK);
        stop.setTextSize(12f);
        stop.setGravity(Gravity.CENTER);
        stop.setSingleLine(true);
        GradientDrawable square = new GradientDrawable();
        square.setColor(Studio.INK);
        square.setSize(Math.round(7 * d), Math.round(7 * d));
        stop.setCompoundDrawablesRelativeWithIntrinsicBounds(square, null, null, null);
        stop.setCompoundDrawablePadding(Math.round(5 * d));
        GradientDrawable red = new GradientDrawable();
        red.setColor(Studio.LIVE);
        red.setCornerRadius(11 * d);
        int in = out + Math.round(3 * d);
        boolean rtl = activity.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        stop.setBackground(new android.graphics.drawable.InsetDrawable(red, rtl ? in : 0, in, rtl ? 0 : in, in));
        stop.setPaddingRelative(Math.round(9 * d), 0, in + Math.round(10 * d), 0);
        stop.setContentDescription(activity.getString(R.string.livestrip_hover_stop));
        TooltipCompat.setTooltipText(stop, activity.getString(R.string.livestrip_hover_stop));

        android.widget.LinearLayout row = new android.widget.LinearLayout(activity);
        row.setId(com.fadcam.R.id.live_pill);
        row.setVisibility(View.GONE);
        row.setElevation(24 * d);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(14 * d);
        bg.setColor(Studio.PANEL);
        bg.setStroke((int) Math.max(1, d), Studio.LINE);
        row.setBackground(new android.graphics.drawable.InsetDrawable(bg, out));
        row.setPadding(0, 0, 0, 0);                        // the background brings its own, and the touch would stop there
        row.addView(pill, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        row.addView(stop, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // A full-width, touch-transparent holder keeps the pill centred and lets every tap
        // outside the pill itself fall through to the room underneath.
        FrameLayout holder = new FrameLayout(activity);
        holder.setClipChildren(false);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(TALL * d) + 2 * out, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        holder.addView(row, plp);
        content.addView(holder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        ViewCompat.setOnApplyWindowInsetsListener(holder, (v, insets) -> {
            int top = topOf(insets);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) row.getLayoutParams();
            if (lp.topMargin != top) { lp.topMargin = top; row.setLayoutParams(lp); }
            return insets;
        });

        LiveStrip s = new LiveStrip(activity, holder, row, clockInFront);
        pill.setOnClickListener(v -> s.onPillTapped());
        stop.setOnClickListener(v -> s.stopRecording(SystemClock.elapsedRealtime()));
        s.start();
        holder.getViewTreeObserver().addOnGlobalLayoutListener(s.looked);
        return s;
    }

    private static int topOf(@NonNull WindowInsetsCompat insets) {
        return insets.getInsets(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()).top;
    }

    /**
     * How far down the rooms must begin, px from the top of the window, so that nothing of theirs lies under the pill: a
     * room's title and Capture's tabs did. 0 while there is no pill. The window's insets are asked for again when it changes.
     */
    public int roomsBegin(@NonNull WindowInsetsCompat insets) {
        if (row.getVisibility() != View.VISIBLE) return 0;
        return topOf(insets) + Math.round((SPACE + TALL + SPACE) * context.getResources().getDisplayMetrics().density);
    }

    private void start() {
        JOBS.addListener(listener);
        IntentFilter f = new IntentFilter();
        for (String a : new String[] {
                ExportService.ACTION_EXPORT_STARTED, ExportService.ACTION_EXPORT_PROGRESS,
                ExportService.ACTION_EXPORT_COMPLETED, ExportService.ACTION_EXPORT_ERROR,
                ExportService.ACTION_EXPORT_CANCELLED,
                Constants.BROADCAST_ON_RECORDING_STARTED, Constants.BROADCAST_ON_RECORDING_RESUMED,
                Constants.BROADCAST_ON_RECORDING_PAUSED, Constants.BROADCAST_ON_RECORDING_STOPPED,
                Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK, Constants.ACTION_RECORDING_COMPLETE,
                Constants.BROADCAST_ON_DUAL_RECORDING_STARTED, Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED,
                Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED, Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED,
                Constants.BROADCAST_ON_DUAL_CAMERA_ERROR,
                Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED, Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED,
                Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED, Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED}) {
            f.addAction(a);
        }
        // FadRec's screen recorder sends its start/pause/stop locally only, never app-wide.
        IntentFilter local = new IntentFilter();
        for (String a : new String[] {
                Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED, Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED,
                Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED, Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED}) {
            local.addAction(a);
        }
        try {
            ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
            LocalBroadcastManager.getInstance(context).registerReceiver(receiver, local);
            receiving = true;
        } catch (Exception ignored) {
            // No strip is better than a crash at launch.
        }
        com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(context);
        if (r != null && !JOBS.isLive(LiveJobs.Kind.RECORDING)) {      // begun before this window was there: from the floating button, say
            JOBS.start(LiveJobs.Kind.RECORDING, SystemClock.elapsedRealtime() - r.ms);
            if (r.paused) JOBS.pause(LiveJobs.Kind.RECORDING);
        }
        render();
    }

    /** Stop listening and take the strip off the screen. */
    public void detach() {
        JOBS.removeListener(listener);
        ui.removeCallbacksAndMessages(null);
        if (receiving) {
            try { context.unregisterReceiver(receiver); } catch (Exception ignored) { }
            LocalBroadcastManager.getInstance(context).unregisterReceiver(receiver);
            receiving = false;
        }
        if (holder.getViewTreeObserver().isAlive()) holder.getViewTreeObserver().removeOnGlobalLayoutListener(looked);
        if (holder.getParent() instanceof ViewGroup) ((ViewGroup) holder.getParent()).removeView(holder);
    }

    /**
     * The project whose export died without a word (STU-1n), while its failed pill shows; null
     * otherwise. Process-wide like {@link #JOBS}, so a recreated activity's strip still knows.
     */
    @Nullable private static volatile String diedExportProjectId;

    /**
     * An export was asked for: shown, and so watched, from here on. One that Android ends while its process is still loading
     * never says that it started, and nothing was shown of it.
     */
    public static void exportAsked() {
        diedExportProjectId = null;
        JOBS.start(LiveJobs.Kind.EXPORT, SystemClock.elapsedRealtime());
    }

    /**
     * STU-1n: while an export shows as running, ask each tick whether its process is still there.
     * Gone for {@link com.fadcam.ui.faditor.export.ExportLiveness#GRACE_MS} with no ending in the
     * service's ledger means it died: the pill turns to "did not finish" and its tap opens the
     * project, whose editor offers Retry.
     */
    private void watchExport() {
        if (!JOBS.isLive(LiveJobs.Kind.EXPORT)) {
            exportLiveness.reset();
            if (diedExportProjectId != null
                    && ExportService.lastExportVerdict(context) != com.fadcam.ui.faditor.export.ExportLiveness.Verdict.DIED) {
                diedExportProjectId = null;   // Studio has told it, with Retry: not twice
                JOBS.dismiss(LiveJobs.Kind.EXPORT);
            }
            return;
        }
        boolean alive = ExportService.isAlive(context);
        if (!exportLiveness.goneFor(alive, SystemClock.elapsedRealtime())) return;
        exportLiveness.reset();
        com.fadcam.ui.faditor.export.ExportLiveness.Verdict v = ExportService.lastExportVerdict(context);
        if (v == com.fadcam.ui.faditor.export.ExportLiveness.Verdict.DIED) {
            diedExportProjectId = ExportService.diedExportProjectId(context);
            JOBS.fail(LiveJobs.Kind.EXPORT, SystemClock.elapsedRealtime());
        } else if (v == com.fadcam.ui.faditor.export.ExportLiveness.Verdict.ENDED) {
            // It ended and this strip missed the broadcast: stop saying it is running.
            JOBS.dismiss(LiveJobs.Kind.EXPORT);
        }
    }

    /** The voice recorder tells it here: it sends nothing round. */
    public static void voice(boolean on, boolean paused) {
        long now = SystemClock.elapsedRealtime();
        if (on) {
            JOBS.start(LiveJobs.Kind.RECORDING, now);
            if (paused) JOBS.pause(LiveJobs.Kind.RECORDING);
        } else if (spoken) {
            JOBS.finish(LiveJobs.Kind.RECORDING, now);
        }
        spoken = on;
    }
    private static boolean spoken;

    /** Stop was pressed here; the recorder is given this long to answer before it can be pressed again. */
    private static final long ANSWERS_MS = 15_000L;
    private long stopAsked;

    private boolean stopping(long now) { return stopAsked > 0 && now - stopAsked < ANSWERS_MS; }

    private void stopRecording(long now) {
        com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(context);
        if (r == null) {                                   // it broke off, and nobody said so
            JOBS.dismiss(LiveJobs.Kind.RECORDING);
            return;
        }
        stopAsked = now;
        r.stop(context);
        render();
    }

    private void onPillTapped() {
        LiveJobs.Job j = JOBS.lead(SystemClock.elapsedRealtime());
        if (records(j)) {
            com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(context);
            if (r != null && context instanceof com.fadcam.MainActivity) r.open((com.fadcam.MainActivity) context);
            return;
        }
        if (j != null && (j.state == LiveJobs.State.DONE || j.state == LiveJobs.State.FAILED)) {
            String died = j.kind == LiveJobs.Kind.EXPORT && j.state == LiveJobs.State.FAILED
                    ? diedExportProjectId : null;
            diedExportProjectId = null;
            JOBS.dismiss(j.kind);
            if (died != null) openEditorOn(died);
        }
    }

    /** STU-1n: the editor on the project, the same way the export notice's tap opens it (E9). */
    private void openEditorOn(@NonNull String projectId) {
        try {
            Intent open = new Intent(context, com.fadcam.ui.faditor.FaditorEditorActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, projectId);
            if (!(context instanceof android.app.Activity)) open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(open);
        } catch (Exception ignored) {
            // The pill is gone either way; the editor's own check offers Retry when it next opens.
        }
    }

    private final java.util.function.BooleanSupplier clockInFront;
    private boolean takeShownBelow;
    /** The lobby's own panel says that something is recorded, stops it and then shows it: not twice. */
    private java.util.function.BooleanSupplier panelInFront = () -> false;

    public void panelInFront(@NonNull java.util.function.BooleanSupplier s) { panelInFront = s; }

    private boolean toldBelow() { return panelInFront.getAsBoolean() || clockInFront.getAsBoolean(); }
    /** Another room, or a page over this one: then its clock may have come or gone. */
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener looked = this::look;

    private void look() {
        if (takeShownBelow != toldBelow()) render();
    }

    /** A take is this old before the pill comes: Capture's own clock needs a moment, and the room must not jump for that. */
    private static final long FIRST_MS = 1500L;
    private final Runnable later = this::render;

    private void show(boolean on) {
        if ((row.getVisibility() == View.VISIBLE) == on) return;
        row.setVisibility(on ? View.VISIBLE : View.GONE);
        ViewCompat.requestApplyInsets(holder.getRootView());
    }

    private static boolean records(@Nullable LiveJobs.Job j) {
        return j != null && j.kind == LiveJobs.Kind.RECORDING && (j.state == LiveJobs.State.RUNNING || j.state == LiveJobs.State.PAUSED);
    }

    private void render() {
        long now = SystemClock.elapsedRealtime();
        LiveJobs.Job j = JOBS.lead(now);
        takeShownBelow = toldBelow();
        if (j != null && j.kind == LiveJobs.Kind.RECORDING && panelInFront.getAsBoolean()) j = null;
        ui.removeCallbacks(later);
        if (j == null && stopping(now) && JOBS.isSaving(LiveJobs.Kind.RECORDING) && row.getVisibility() == View.VISIBLE) {
            ui.postDelayed(later, 1000L);                  // "Stopping…" stays until it is saved: the room would jump up and down again
            return;
        }
        if (!records(j)) stopAsked = 0;
        else {
            long young = FIRST_MS - (now - j.sinceMs);
            if (takeShownBelow) j = null;
            else if (young > 0 && row.getVisibility() != View.VISIBLE) {
                ui.postDelayed(later, young);
                j = null;
            }
        }
        if (j == null) {
            show(false);
            pill.setClickable(false);
            return;
        }
        String text = text(j, now);
        int more = JOBS.runningCount() - ((j.state == LiveJobs.State.RUNNING || j.state == LiveJobs.State.PAUSED) ? 1 : 0);
        if (more > 0) text += "  " + context.getString(R.string.livestrip_more, more);
        boolean stops = records(j), busy = stops && stopping(now);
        float d = context.getResources().getDisplayMetrics().density;
        if (busy) text = context.getString(R.string.livestrip_stopping);
        boolean stoppable = stops && !busy;
        pill.setText(text);
        stop.setVisibility(stoppable ? View.VISIBLE : View.GONE);
        int out = Math.round(SPACE * d), side = out + Math.round(14 * d);
        pill.setPaddingRelative(side, 0, stoppable ? Math.round(10 * d) : side, 0);

        boolean finished = j.state == LiveJobs.State.DONE || j.state == LiveJobs.State.FAILED;
        int accent = j.state == LiveJobs.State.FAILED ? Studio.DANGER
                : j.state == LiveJobs.State.DONE ? Studio.GO
                : j.kind == LiveJobs.Kind.RECORDING ? Studio.LIVE : Studio.ARMED;
        GradientDrawable bg = (GradientDrawable) ((android.graphics.drawable.InsetDrawable) row.getBackground()).getDrawable();
        bg.setStroke((int) Math.max(1, context.getResources().getDisplayMetrics().density), accent);
        // A finished pill takes touches, and the words of a recording, which open it; any other lets the room underneath have them.
        pill.setClickable(finished || stoppable);
        pill.setContentDescription(stoppable ? text + ". " + context.getString(R.string.livestrip_hover_open) : text);
        // A hover label makes a view take every touch, so only a pill that can be tapped has one.
        TooltipCompat.setTooltipText(pill, finished ? context.getString(R.string.livestrip_hover_done)
                : stoppable ? context.getString(R.string.livestrip_hover_open) : null);
        if (row.getVisibility() != View.VISIBLE) {
            show(true);
            ui.removeCallbacks(tick);
            ui.postDelayed(tick, 1000L);
        }
    }

    @NonNull
    private String text(@NonNull LiveJobs.Job j, long now) {
        switch (j.kind) {
            case RECORDING:
                if (j.state == LiveJobs.State.DONE) return context.getString(R.string.livestrip_done_recording);
                com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(context);
                if (r != null && r.waits) return context.getString(R.string.livestrip_waits);
                if (r != null && !r.paused && r.ms > 0) return context.getString(R.string.livestrip_recording, LiveJobs.elapsed(r.ms));      // its own clock: without the pauses
                return context.getString(j.state == LiveJobs.State.PAUSED
                        ? R.string.livestrip_recording_paused : R.string.livestrip_recording,
                        LiveJobs.elapsed(now - j.sinceMs));
            case EXPORT:
                if (j.state == LiveJobs.State.DONE) return context.getString(R.string.livestrip_done_export);
                if (j.state == LiveJobs.State.FAILED) return context.getString(diedExportProjectId != null
                        ? R.string.livestrip_died_export : R.string.livestrip_failed_export);
                return j.percent < 0 ? context.getString(R.string.livestrip_export)
                        : context.getString(R.string.livestrip_export_pct, j.percent);
            case TRANSCRIBE:
                if (j.state == LiveJobs.State.DONE) return context.getString(R.string.livestrip_done_other);
                if (j.state == LiveJobs.State.FAILED) return context.getString(R.string.livestrip_failed_other);
                return context.getString(R.string.livestrip_transcribe);
            default:
                if (j.state == LiveJobs.State.DONE) return context.getString(R.string.livestrip_done_other);
                if (j.state == LiveJobs.State.FAILED) return context.getString(R.string.livestrip_failed_other);
                return context.getString(R.string.livestrip_ai);
        }
    }
}

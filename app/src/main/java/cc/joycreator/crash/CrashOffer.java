package cc.joycreator.crash;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.export.ExportService;

import java.util.Arrays;
import java.util.List;

/**
 * On the launch after a crash or freeze, the first screen asks "Send this crash report?" (CRASH-1). Opt-in every
 * time: Send opens Android's share sheet with the plain-text report (the user picks email, a chat, anything);
 * Not now deletes it. "See what's in it" shows the exact text first. No server, no analytics, no tracking: nothing
 * leaves the phone unless the user sends it.
 *
 * <p>One crash is asked about once (12-23): the report leaves the phone's files the moment the card is up, so an app
 * closed without an answer does not ask again. Any answer ends it; Back and a tap beside the card mean Not now. The card
 * belongs to the screen in front, comes back when that screen is made again (a turned phone), and waits while something
 * records or exports.</p>
 *
 * <p>Only in the app's main process, and never while an instrumented test drives the app (a test's own crash
 * must not cover the next test's screen), unless a test asks for it ({@link #allowUnderTest}).</p>
 */
public final class CrashOffer implements Application.ActivityLifecycleCallbacks {

    private static final long SETTLE_MS = 1200, BUSY_MS = 5000;

    /** The app's own services that are recording while they are in the foreground. */
    private static final List<String> RECORDERS = Arrays.asList(
            com.fadcam.services.RecordingService.class.getName(),
            com.fadcam.dualcam.service.DualCameraRecordingService.class.getName(),
            com.fadcam.fadrec.services.ScreenRecordingService.class.getName(),
            com.fadcam.ui.capture.voice.VoiceRecordService.class.getName());

    /** A test that checks the offer itself turns it on. */
    @VisibleForTesting public static volatile boolean allowUnderTest;

    // ── Main thread only ──
    /** The report being asked about, from the card's first showing to the answer. */
    @Nullable private static String asking;
    /** The card (or the report's own text) on the screen, and the screen it stands on. */
    @Nullable private static Dialog card;
    @Nullable private static Activity host;
    /** The screen the person is on. */
    @Nullable private static Activity front;

    private CrashOffer() { }

    public static void install(@NonNull Application app) {
        if (!mainProcess(app)) return;
        app.registerActivityLifecycleCallbacks(new CrashOffer());
        new Thread(() -> CrashCatcher.lookForFreeze(app), "crash-offer-exits").start();
    }

    /** Test seam: as if the app had just started. */
    @VisibleForTesting
    public static void resetForTest() {
        new Handler(Looper.getMainLooper()).post(() -> {
            putAway();
            asking = null;
        });
    }

    @Override
    public void onActivityResumed(@NonNull Activity a) {
        front = a;
        if (card != null && host != a && host != null && host.isFinishing()) putAway();   // its screen is leaving
        askSoon(a, SETTLE_MS);   // after the screen has settled
    }

    @Override
    public void onActivityPaused(@NonNull Activity a) {
        if (front == a) front = null;
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity a) {
        if (host != a) return;
        putAway();   // not an answer (a turned phone, a screen that closed itself): the screen in front asks on
        if (front != null) askSoon(front, SETTLE_MS);
    }

    @Nullable
    private static String waiting(@NonNull Context c) { return asking != null ? asking : CrashCatcher.pending(c); }

    private static void askSoon(@NonNull Activity a, long ms) {
        if (a instanceof com.fadcam.SplashActivity || card != null) return;
        if (underInstrumentation() && !allowUnderTest) return;
        if (waiting(a) != null) a.getWindow().getDecorView().postDelayed(() -> ask(a), ms);
    }

    private static void ask(@NonNull Activity a) {
        // Another screen came to the front meanwhile: that one asks when it has settled.
        if (a != front || a.isFinishing() || a.isDestroyed() || card != null) return;
        final String report = waiting(a);
        if (report == null) return;
        if (busy(a)) {
            askSoon(a, BUSY_MS);
            return;
        }
        boolean froze = CrashReport.FREEZE.equals(CrashReport.kindOf(report));
        host = a;
        card = StudioDialog.builder(a)
                .setTitle(R.string.crash_offer_title)
                .setMessage(froze ? R.string.crash_offer_froze : R.string.crash_offer_crashed)
                .setPositiveButton(R.string.crash_offer_send, (d, w) -> send(a, report))
                .setNegativeButton(R.string.crash_offer_not_now, (d, w) -> over())
                .setNeutralButton(R.string.crash_offer_see, (d, w) -> show(a, report))
                .setOnCancelListener(d -> over())
                .show();
        asking = report;
        CrashCatcher.clear(a);
    }

    /** The exact text, before deciding. */
    private static void show(@NonNull Activity a, @NonNull String report) {
        float d = a.getResources().getDisplayMetrics().density;
        TextView t = new TextView(a);
        t.setText(report);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTextColor(ContextCompat.getColor(a, R.color.s_ink));
        t.setTextIsSelectable(true);
        int pad = Math.round(16 * d);
        t.setPadding(pad, pad / 2, pad, pad / 2);
        ScrollView s = new ScrollView(a);
        s.addView(t);
        s.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, Math.round(320 * d)));
        host = a;
        card = StudioDialog.builder(a)
                .setTitle(R.string.crash_offer_report_title)
                .setView(s)
                .setPositiveButton(R.string.crash_offer_send, (dd, w) -> send(a, report))
                .setNegativeButton(R.string.crash_offer_not_now, (dd, w) -> over())
                .setOnCancelListener(dd -> over())
                .show();
    }

    /** Android's share sheet with the plain text. */
    private static void send(@NonNull Activity a, @NonNull String report) {
        over();
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, a.getString(R.string.crash_offer_subject, CrashCatcher.appLine()))
                .putExtra(Intent.EXTRA_TEXT, report);
        try {
            a.startActivity(Intent.createChooser(send, a.getString(R.string.crash_offer_chooser)));
        } catch (ActivityNotFoundException e) {
            JoyToast.warn(a, R.string.crash_offer_no_app, Toast.LENGTH_LONG).show();
        }
    }

    /** Answered, whichever way: this crash is never asked about again. */
    private static void over() {
        asking = null;
        card = null;
        host = null;
    }

    private static void putAway() {
        Dialog d = card;
        card = null;
        host = null;
        if (d == null) return;
        try {
            d.dismiss();
        } catch (RuntimeException ignored) {
            // its window went with its screen
        }
    }

    /**
     * Something is being recorded or exported: an export (another process: its notice says so), a microphone in use, or one
     * of the app's own recorders.
     */
    private static boolean busy(@NonNull Context c) {
        if (ExportService.isRunning(c)) return true;
        try {
            AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (audio != null && !audio.getActiveRecordingConfigurations().isEmpty()) return true;
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            for (ActivityManager.RunningServiceInfo s : am.getRunningServices(100)) {   // Android lists only the app's own
                if (s.foreground && RECORDERS.contains(s.service.getClassName())) return true;
            }
        } catch (RuntimeException ignored) {
            // cannot tell: the card is only a question
        }
        return false;
    }

    private static boolean mainProcess(@NonNull Context c) {
        String name = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) name = Application.getProcessName();
        return name == null || name.equals(c.getPackageName());
    }

    /** True when an instrumented test drives the app (its runner replaces the plain Instrumentation). */
    private static boolean underInstrumentation() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            Object ins = at.getMethod("getInstrumentation").invoke(thread);
            return ins != null && ins.getClass() != android.app.Instrumentation.class;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
    @Override public void onActivityStarted(@NonNull Activity a) { }
    @Override public void onActivityStopped(@NonNull Activity a) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
}

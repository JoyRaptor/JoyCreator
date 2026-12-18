package cc.joycreator.crash;

import android.app.Activity;
import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;

/**
 * On the launch after a crash or freeze, the first screen asks "Send this crash report?" (CRASH-1). Opt-in every
 * time: Send opens Android's share sheet with the plain-text report (the user picks email, a chat, anything);
 * Not now deletes it. "See what's in it" shows the exact text first. No server, no analytics, no tracking: nothing
 * leaves the phone unless the user sends it.
 *
 * <p>Only in the app's main process, and never while an instrumented test drives the app (a test's own crash
 * must not cover the next test's screen), unless a test asks for it ({@link #allowUnderTest}).</p>
 */
public final class CrashOffer implements Application.ActivityLifecycleCallbacks {

    /** A test that checks the offer itself turns it on. */
    @VisibleForTesting public static volatile boolean allowUnderTest;
    private static boolean offeredThisProcess;

    private CrashOffer() { }

    public static void install(@NonNull Application app) {
        if (!mainProcess(app)) return;
        app.registerActivityLifecycleCallbacks(new CrashOffer());
        new Thread(() -> CrashCatcher.lookForFreeze(app), "crash-offer-exits").start();
    }

    /** Test seam: as if the app had just started. */
    @VisibleForTesting
    public static void resetForTest() { offeredThisProcess = false; }

    @Override
    public void onActivityResumed(@NonNull Activity a) {
        if (offeredThisProcess || a instanceof com.fadcam.SplashActivity) return;
        if (underInstrumentation() && !allowUnderTest) return;
        final String report = CrashCatcher.pending(a);
        if (report == null) return;
        offeredThisProcess = true;
        a.getWindow().getDecorView().postDelayed(() -> ask(a, report), 1200);   // after the screen has settled
    }

    static void ask(@NonNull Activity a, @NonNull String report) {
        if (a.isFinishing() || a.isDestroyed()) { offeredThisProcess = false; return; }
        boolean froze = CrashReport.FREEZE.equals(CrashReport.kindOf(report));
        StudioDialog.builder(a)
                .setTitle(R.string.crash_offer_title)
                .setMessage(froze ? R.string.crash_offer_froze : R.string.crash_offer_crashed)
                .setPositiveButton(R.string.crash_offer_send, (d, w) -> send(a, report))
                .setNegativeButton(R.string.crash_offer_not_now, (d, w) -> CrashCatcher.clear(a))
                .setNeutralButton(R.string.crash_offer_see, (d, w) -> show(a, report))
                .setCancelable(false)
                .show();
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
        StudioDialog.builder(a)
                .setTitle(R.string.crash_offer_report_title)
                .setView(s)
                .setPositiveButton(R.string.crash_offer_send, (dd, w) -> send(a, report))
                .setNegativeButton(R.string.crash_offer_not_now, (dd, w) -> CrashCatcher.clear(a))
                .setCancelable(false)
                .show();
    }

    /** Android's share sheet with the plain text; the report is gone from the phone once handed over. */
    static void send(@NonNull Activity a, @NonNull String report) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, a.getString(R.string.crash_offer_subject, CrashCatcher.appLine()))
                .putExtra(Intent.EXTRA_TEXT, report);
        try {
            a.startActivity(Intent.createChooser(send, a.getString(R.string.crash_offer_chooser)));
            CrashCatcher.clear(a);
        } catch (ActivityNotFoundException e) {
            // nothing on the phone can take text: keep it for next time
            offeredThisProcess = false;
        }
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
    @Override public void onActivityPaused(@NonNull Activity a) { }
    @Override public void onActivityStopped(@NonNull Activity a) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
    @Override public void onActivityDestroyed(@NonNull Activity a) { }
}
